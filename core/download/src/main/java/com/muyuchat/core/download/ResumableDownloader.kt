package com.muyuchat.core.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToLong
import kotlin.math.pow

class ResumableDownloader(
    private val client: OkHttpClient = defaultClient(),
    private val maxRetries: Int = 8,
    private val retryDelayMs: Long = 1_200L,
    private val storageBudget: DownloadStorageBudget = DownloadStorageBudget(),
    private val monotonicNanos: () -> Long = System::nanoTime
) {
    suspend fun download(
        remote: RemoteModelFile,
        tempFile: File,
        finalFile: File,
        onProgress: (DownloadTaskSnapshot) -> Unit = {}
    ): DownloadTaskSnapshot = withDownloadPathsLocked(
        listOf(tempFile.canonicalPath, finalFile.canonicalPath).distinct().sorted()
    ) {
        require(tempFile.canonicalFile != finalFile.canonicalFile) { "Temporary and final download paths must differ." }
        withContext(Dispatchers.IO) {
        tempFile.parentFile?.mkdirs()
        finalFile.parentFile?.mkdirs()

        var attempt = 0
        var lastError: Throwable? = null
        while (attempt <= maxRetries) {
            currentCoroutineContext().ensureActive()
            try {
                return@withContext downloadAttempt(remote, tempFile, finalFile, onProgress)
            } catch (error: Throwable) {
                currentCoroutineContext().ensureActive()
                if (error is CancellationException) throw error
                lastError = error
                val willRetry = attempt < maxRetries && !error.isDownloadStorageFailure()
                val progressMessage = retryMessage(
                    error = error,
                    tempFile = tempFile,
                    attempt = attempt + 1,
                    totalAttempts = maxRetries + 1,
                    willRetry = willRetry
                )
                onProgress(
                    snapshot(
                        remote = remote,
                        tempFile = tempFile,
                        finalFile = finalFile,
                        expectedLength = remote.sizeBytes ?: 0L,
                        downloaded = tempFile.length().coerceAtLeast(0L),
                        status = DownloadStatus.FAILED,
                        errorMessage = progressMessage
                    )
                )
                if (!willRetry) break
                delay((retryDelayMs * (attempt + 1)).coerceAtMost(12_000L))
                attempt += 1
            }
        }

        throw IOException(
            "Download incomplete. The partial file (${formatBytes(tempFile.length())}) was saved. Tap Download again to resume. ${friendlyError(lastError)}",
            lastError
        )
        }
    }

    private suspend fun <T> withDownloadPathsLocked(
        paths: List<String>, index: Int = 0, block: suspend () -> T
    ): T = if (index == paths.size) block() else {
        targetLocks.computeIfAbsent(paths[index]) { Mutex() }.withLock {
            withDownloadPathsLocked(paths, index + 1, block)
        }
    }

    private suspend fun downloadAttempt(
        remote: RemoteModelFile,
        tempFile: File,
        finalFile: File,
        onProgress: (DownloadTaskSnapshot) -> Unit
    ): DownloadTaskSnapshot = coroutineScope {
        var downloaded = tempFile.takeIf { it.exists() }?.length() ?: 0L
        val previous = readPartialReceipt(tempFile)
        val sourceMatches = previous?.getProperty("sourceIdentity") == remote.sourceIdentity()
        val immutableSha = remote.sha256?.takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }
        val ifRange = if (sourceMatches) previous?.getProperty("validator")?.takeIf { it.isNotBlank() } else null
        // Without an immutable digest or server validator, resumption could join two revisions.
        if (downloaded > 0L && ((!sourceMatches && previous != null) || (ifRange == null && immutableSha == null))) {
            resetPartial(tempFile)
            downloaded = 0L
        }
        val request = request(remote.downloadUrl, downloaded, ifRange)
        var lastProgressAt = monotonicNanos()
        val rateEstimator = DownloadRateEstimator()

        val downloadContext = currentCoroutineContext()
        val call = client.newCall(request)
        // Cancellation must close a blocked socket, including while no bytes arrive.
        val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try { call.execute().use { response ->
            val responseValidator = responseValidator(response)
            val contentRange = response.header("Content-Range")
            val contentRangeTotal = contentRange?.contentRangeTotal()
            val knownLength = remote.sizeBytes ?: contentRangeTotal ?: 0L

            if (response.code == 416) {
                val objectMatches = immutableSha != null ||
                    (ifRange != null && ifRange == responseValidator)
                if (objectMatches && knownLength > 0L && downloaded == knownLength) {
                    return@coroutineScope finalizeDownload(remote, tempFile, finalFile, knownLength, onProgress)
                }
                resetPartial(tempFile)
                throw IOException("The server no longer accepts this resume point. Downloading the full file again.")
            }
            require(response.code == 200 || response.code == 206) {
                "Model download failed. HTTP "+response.code
            }
            require(response.header("Content-Encoding")?.let { it.equals("identity", ignoreCase = true) } != false) {
                "The server returned compressed data, so the original model file cannot be verified."
            }

            val append = downloaded > 0L && response.code == 206
            if (response.code == 206) {
                val range = contentRange?.let(RANGE_RESPONSE::matchEntire)
                val start = range?.groupValues?.get(1)?.toLongOrNull()
                val end = range?.groupValues?.get(2)?.toLongOrNull()
                val total = range?.groupValues?.get(3)?.toLongOrNull()
                val segmentLength = response.body?.contentLength()?.takeIf { it >= 0L }
                val previousTotal = previous?.getProperty("totalBytes")?.toLongOrNull()?.takeIf { it > 0L }
                val invalidRange = start == null || end == null || total == null ||
                    start != downloaded || end < start || end >= total ||
                    (segmentLength != null && segmentLength != end - start + 1L) ||
                    (remote.sizeBytes?.takeIf { it > 0L }?.let { it != total } == true) ||
                    (append && previousTotal != null && previousTotal != total)
                val changedObject = append && ifRange != null && responseValidator != ifRange
                if (invalidRange || changedObject) {
                    resetPartial(tempFile)
                    throw IOException(if (changedObject) "The file version changed. Downloading the full file again."
                        else "The server returned the wrong byte range. Downloading the full file again.")
                }
            }
            if (!append) {
                resetPartial(tempFile)
                downloaded = 0L
            }
            val expectedLength = remote.sizeBytes
                ?: contentRangeTotal
                ?: response.body?.contentLength()?.takeIf { it >= 0L }?.let { it + downloaded }
                ?: 0L

            writePartialReceipt(tempFile, remote, responseValidator, expectedLength)
            onProgress(snapshot(remote, tempFile, finalFile, expectedLength, downloaded, DownloadStatus.RUNNING))

            val body = requireNotNull(response.body) { "The download response was empty." }
            storageBudget.requireAvailable(tempFile, (expectedLength - downloaded).coerceAtLeast(0L))
            RandomAccessFile(tempFile, "rw").use { output ->
                output.seek(downloaded)
                if (!append) output.setLength(0L)
                body.byteStream().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var lastProgressBytes = downloaded
                    var spaceCheckAt = downloaded
                    while (true) {
                        downloadContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        currentThreadInterruptedCheck()
                        if (downloaded >= spaceCheckAt) {
                            storageBudget.requireAvailable(tempFile, if (expectedLength > 0L) minOf(PROGRESS_STEP_BYTES, expectedLength - downloaded) else PROGRESS_STEP_BYTES)
                            spaceCheckAt = downloaded + PROGRESS_STEP_BYTES
                        }
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastProgressBytes >= PROGRESS_STEP_BYTES) {
                            val now = monotonicNanos()
                            val speed = rateEstimator.update(
                                downloaded - lastProgressBytes,
                                ((now - lastProgressAt) / 1_000_000L).coerceAtLeast(0L)
                            )
                            lastProgressBytes = downloaded
                            lastProgressAt = now
                            onProgress(
                                snapshot(
                                    remote = remote,
                                    tempFile = tempFile,
                                    finalFile = finalFile,
                                    expectedLength = expectedLength,
                                    downloaded = downloaded,
                                    status = DownloadStatus.RUNNING,
                                    speedBytesPerSecond = speed
                                )
                            )
                        }
                    }
                }
            }

            return@coroutineScope finalizeDownload(remote, tempFile, finalFile, expectedLength, onProgress)
        } } finally { cancellation.cancel() }
    }

    private suspend fun finalizeDownload(
        remote: RemoteModelFile,
        tempFile: File,
        finalFile: File,
        expectedLength: Long,
        onProgress: (DownloadTaskSnapshot) -> Unit
    ): DownloadTaskSnapshot {
        if (!tempFile.isFile || tempFile.length() <= 0L) {
            error("The download returned an empty file. Check the repository file URL and retry.")
        }
        if (expectedLength > 0L) {
            val actualLength = tempFile.length()
            if (actualLength != expectedLength) {
                if (actualLength > expectedLength) tempFile.delete()
                error("Download size mismatch: $actualLength / $expectedLength. ${if (actualLength > expectedLength) "The invalid partial file was removed. Download again." else "The partial file was saved. The next download will resume."}")
            }
        }
        if (!remote.sha256.isNullOrBlank()) {
            val actual = sha256(tempFile)
            if (!actual.equals(remote.sha256, ignoreCase = true)) {
                tempFile.delete()
                error("SHA-256 verification failed. The corrupt partial file was removed. Download again. Actual SHA-256: $actual")
            }
        }

        currentCoroutineContext().ensureActive()
        // The previous usable model must survive a failed replacement.
        java.nio.file.Files.move(tempFile.toPath(), finalFile.toPath(),
            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        partialReceiptFile(tempFile).delete()
        val done = snapshot(remote, tempFile, finalFile, finalFile.length(), finalFile.length(), DownloadStatus.DONE)
        onProgress(done)
        return done
    }

    private fun request(url: String, downloaded: Long, ifRange: String?): Request {
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/octet-stream,*/*")
            .header("Accept-Encoding", "identity")
        if (downloaded > 0L) {
            builder.header("Range", "bytes=$downloaded-")
            ifRange?.let { builder.header("If-Range", it) }
        }
        return builder.build()
    }

    private fun partialReceiptFile(temp: File) = File(temp.parentFile, temp.name + ".resume.properties")

    private fun readPartialReceipt(temp: File): Properties? = runCatching {
        val receipt = partialReceiptFile(temp)
        if (!receipt.isFile || receipt.length() > 64 * 1024) return null
        Properties().apply { receipt.inputStream().use { load(it) } }
    }.getOrNull()

    private fun writePartialReceipt(temp: File, remote: RemoteModelFile, validator: String?, totalBytes: Long) {
        val receipt = partialReceiptFile(temp)
        val pending = File(receipt.parentFile, receipt.name + ".writing")
        val properties = Properties().apply {
            setProperty("sourceIdentity", remote.sourceIdentity())
            validator?.let { setProperty("validator", it) }
            if (totalBytes > 0L) setProperty("totalBytes", totalBytes.toString())
        }
        pending.outputStream().use { properties.store(it, "MCA download object identity") }
        java.nio.file.Files.move(pending.toPath(), receipt.toPath(),
            java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    private fun resetPartial(temp: File) {
        if (temp.exists() && !temp.delete()) throw IOException("Could not clear the invalid resume point: "+temp.name)
        partialReceiptFile(temp).delete()
    }

    private fun responseValidator(response: okhttp3.Response): String? {
        val etag = response.header("ETag")?.trim()
        if (etag != null && etag.startsWith('"') && etag.endsWith('"') && !etag.startsWith("W/")) return etag
        // An HTTP date can be a strong validator only when it is sufficiently
        // older than the origin response Date. Otherwise retry from byte zero.
        val modified = response.header("Last-Modified")?.trim() ?: return null
        val date = response.header("Date")?.trim() ?: return null
        val sufficientlyOld = runCatching {
            val parser = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
            val modifiedAt = java.time.ZonedDateTime.parse(modified, parser).toInstant()
            val responseAt = java.time.ZonedDateTime.parse(date, parser).toInstant()
            java.time.Duration.between(modifiedAt, responseAt).seconds >= 60L
        }.getOrDefault(false)
        return modified.takeIf { sufficientlyOld }
    }

    private fun snapshot(
        remote: RemoteModelFile,
        tempFile: File,
        finalFile: File,
        expectedLength: Long,
        downloaded: Long,
        status: DownloadStatus,
        speedBytesPerSecond: Long = 0L,
        errorMessage: String? = null
    ): DownloadTaskSnapshot = DownloadTaskSnapshot(
        repoId = remote.repoId,
        revision = remote.revision,
        fileName = remote.name,
        url = remote.downloadUrl,
        expectedLength = expectedLength,
        downloadedBytes = downloaded,
        speedBytesPerSecond = speedBytesPerSecond,
        remainingSeconds = estimateDownloadRemainingSeconds(expectedLength, downloaded, speedBytesPerSecond),
        errorMessage = errorMessage,
        tempFile = tempFile,
        finalFile = finalFile,
        status = status
    )

    private fun retryMessage(
        error: Throwable,
        tempFile: File,
        attempt: Int,
        totalAttempts: Int,
        willRetry: Boolean
    ): String {
        val prefix = if (willRetry) {
            "The download connection dropped. Retrying ($attempt/$totalAttempts)."
        } else {
            "Download paused after repeated interruptions."
        }
        val resume = "The partial file (${formatBytes(tempFile.length())}) was saved. Tap Download again to try resuming."
        return "$prefix $resume ${friendlyError(error)}"
    }

    private fun friendlyError(error: Throwable?): String {
        val raw = error?.message.orEmpty()
        val lower = raw.lowercase()
        return when {
            raw.isBlank() -> "If the connection is unstable, switch Wi-Fi networks or keep the screen on and try again."
            "software caused connection abort" in lower ||
                "unexpected end of stream" in lower ||
                "socket closed" in lower ||
                "connection reset" in lower ->
                "The system or server dropped the connection. You can usually resume the download."
            "timeout" in lower || "timed out" in lower ->
                "The connection timed out. Switch to a more stable Wi-Fi network and resume."
            "http 403" in lower ->
                "The server denied access. Check the model permissions, your ModelScope sign-in, or your access token."
            "http 404" in lower ->
                "The file URL no longer exists or the repository revision changed. Refresh the model list and retry."
            "http 5" in lower ->
                "ModelScope is temporarily unavailable. Try again later."
            "sha-256" in lower ->
                "Verification failed. The corrupt partial file will be removed. Download again."
            "size mismatch" in lower || "大小不匹配" in raw ->
                "The file length differs from the expected size. MCA saves partial files and tries to resume."
            "no space" in lower || "enospc" in lower || "storage is low" in lower || "空间" in raw ->
                "Storage is low. Free up space to continue."
            else -> "Last error: $raw"
        }
    }

    private fun formatBytes(bytes: Long): String {
        val gb = bytes / 1024.0 / 1024.0 / 1024.0
        val mb = bytes / 1024.0 / 1024.0
        return if (gb >= 1.0) "%.2f GB".format(gb) else "%.1f MB".format(mb)
    }

    private suspend fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun String.contentRangeTotal(): Long? =
        substringAfterLast('/', missingDelimiterValue = "")
            .takeIf { it.isNotBlank() && it != "*" }
            ?.toLongOrNull()

    private fun currentThreadInterruptedCheck() {
        if (Thread.currentThread().isInterrupted) throw IOException("The download thread was interrupted.")
    }

    companion object {
        private val targetLocks = ConcurrentHashMap<String, Mutex>()
        private val RANGE_RESPONSE = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+|\\*)")
        private const val USER_AGENT = "MCA/0.1 ModelScopeDownloader"
        private const val PROGRESS_STEP_BYTES = 1L * 1024L * 1024L

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .retryOnConnectionFailure(true)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * Smooths per-chunk transfer rates before they reach the progress UI.  A 1 MB
 * chunk is small enough that a single delayed socket read can otherwise make
 * the displayed rate jump by several times between adjacent callbacks.
 */
internal class DownloadRateEstimator(
    private val smoothingFactor: Double = DEFAULT_SMOOTHING_FACTOR
) {
    private var smoothedBytesPerSecond = 0L
    private var pendingBytes = 0L

    init {
        require(smoothingFactor in 0.0..1.0) { "smoothingFactor must be between 0 and 1" }
    }

    fun update(bytes: Long, elapsedMs: Long): Long {
        if (bytes < 0L || elapsedMs < 0L) return smoothedBytesPerSecond
        pendingBytes = (pendingBytes.toDouble() + bytes.toDouble()).coerceAtMost(Long.MAX_VALUE.toDouble()).toLong()
        // Several reads may complete inside one clock millisecond. Keep their bytes
        // for the next measurable interval instead of silently discarding them.
        if (elapsedMs == 0L || pendingBytes == 0L) return smoothedBytesPerSecond
        val instantaneous = (pendingBytes.toDouble() * 1_000.0 / elapsedMs.toDouble())
            .roundToLong().coerceAtLeast(1L)
        pendingBytes = 0L
        // Weight by elapsed time rather than number of 1 MiB callbacks. A fast
        // connection must not amplify a single short/chunk-boundary rate spike.
        val weight = 1.0 - (1.0 - smoothingFactor).pow(elapsedMs / 1_000.0)
        smoothedBytesPerSecond = if (smoothedBytesPerSecond <= 0L) instantaneous else {
            (smoothedBytesPerSecond * (1.0 - weight) + instantaneous * weight)
                .roundToLong().coerceAtLeast(1L)
        }
        return smoothedBytesPerSecond
    }

    companion object {
        private const val DEFAULT_SMOOTHING_FACTOR = 0.25
    }
}

/** Unknown lengths, no throughput, and terminal downloads do not have a download ETA. */
fun estimateDownloadRemainingSeconds(totalBytes: Long, downloadedBytes: Long, speedBytesPerSecond: Long): Long? {
    if (totalBytes <= 0L || downloadedBytes < 0L || speedBytesPerSecond <= 0L || downloadedBytes >= totalBytes) return null
    val remaining = totalBytes - downloadedBytes
    // Ceiling division without (remaining + speed - 1), which overflows for large lengths.
    return remaining / speedBytesPerSecond + if (remaining % speedBytesPerSecond == 0L) 0L else 1L
}
