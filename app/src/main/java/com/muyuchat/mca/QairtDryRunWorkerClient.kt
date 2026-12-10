package com.muyuchat.mca

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout

/** Main-process client for the disposable QAIRT certification process. */
internal class QairtDryRunWorkerClient(context: Context) {
    private val appContext = context.applicationContext

    suspend fun certify(
        modelId: String,
        nCtx: Int,
        nThreads: Int,
        onProgress: (QairtDryRunWorkerProtocol.Progress) -> Unit = {}
    ): QairtDryRunWorkerProtocol.Result {
        val requestId = UUID.randomUUID().toString()
        val connected = CompletableDeferred<IQairtDryRunWorker>()
        val completed = CompletableDeferred<QairtDryRunWorkerProtocol.Result>()
        var bound = false
        var remote: IQairtDryRunWorker? = null
        var binder: IBinder? = null
        var deathRecipient: IBinder.DeathRecipient? = null

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                val worker = IQairtDryRunWorker.Stub.asInterface(service)
                val recipient = IBinder.DeathRecipient {
                    if (!completed.isCompleted) {
                        completed.completeExceptionally(
                            QairtDryRunWorkerException("The QAIRT separation process has been withdrawn; this security launch has not been completed.")
                        )
                    }
                }
                try {
                    service.linkToDeath(recipient, 0)
                } catch (_: RemoteException) {
                    completed.completeExceptionally(
                        QairtDryRunWorkerException("QAIRT separation process exits when connected.")
                    )
                    return
                }
                remote = worker
                binder = service
                deathRecipient = recipient
                connected.complete(worker)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                if (!completed.isCompleted) {
                    completed.completeExceptionally(QairtDryRunWorkerException("QAIRT segregation service has been disconnected."))
                }
            }

            override fun onBindingDied(name: ComponentName) {
                if (!completed.isCompleted) {
                    completed.completeExceptionally(QairtDryRunWorkerException("QAIRT Segregation Service Tie is no longer valid."))
                }
            }

            override fun onNullBinding(name: ComponentName) {
                if (!completed.isCompleted) {
                    completed.completeExceptionally(QairtDryRunWorkerException("QAIRT Segregation Service is not available for binding."))
                }
            }
        }

        val callback = object : IQairtDryRunWorkerCallback.Stub() {
            override fun onProgress(payloadJson: String) {
                runCatching { QairtDryRunWorkerProtocol.parseProgress(payloadJson) }
                    .onSuccess { progress ->
                        if (progress.requestId == requestId && !completed.isCompleted) {
                            runCatching { onProgress(progress) }
                        }
                    }
                    .onFailure { error ->
                        completed.completeExceptionally(
                            QairtDryRunWorkerException("The QAIRT isolation service returned invalid progress.", error)
                        )
                    }
            }

            override fun onComplete(payloadJson: String) {
                val result = runCatching { QairtDryRunWorkerProtocol.parseComplete(payloadJson) }
                    .getOrElse { error ->
                        completed.completeExceptionally(
                            QairtDryRunWorkerException("The QAIRT isolation service returned the invalid result.", error)
                        )
                        return
                    }
                if (result.requestId == requestId) {
                    completed.complete(result)
                } else {
                    completed.completeExceptionally(
                        QairtDryRunWorkerException("The QAIRT isolation service returned a mismatch request.")
                    )
                }
            }

            override fun onError(payloadJson: String) {
                val error = runCatching { QairtDryRunWorkerProtocol.parseError(payloadJson) }
                    .getOrElse { parseError ->
                        completed.completeExceptionally(
                            QairtDryRunWorkerException("The QAIRT isolation service returned an invalid error.", parseError)
                        )
                        return
                    }
                if (error.requestId.isBlank() || error.requestId == requestId) {
                    completed.completeExceptionally(QairtDryRunWorkerRemoteException(error.code, error.message))
                }
            }
        }

        try {
            bound = appContext.bindService(
                Intent(appContext, QairtDryRunWorkerService::class.java),
                connection,
                qairtDryRunBindingFlags()
            )
            check(bound) { "Could not connect to the isolated QAIRT startup check." }
            val service = withTimeout(CONNECTION_TIMEOUT_MS) { connected.await() }
            val accepted = try {
                service.start(
                    QairtDryRunWorkerProtocol.start(requestId, modelId, nCtx, nThreads),
                    callback
                )
            } catch (error: RemoteException) {
                throw QairtDryRunWorkerException("QAIRT isolation service call failed.", error)
            }
            check(accepted) { "QAIRT Segregation Security Launch Service is busy, please try again later." }
            return withTimeout(RUN_TIMEOUT_MS) { completed.await() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: DeadObjectException) {
            throw QairtDryRunWorkerException("The QAIRT separation process has been withdrawn; this security launch has not been completed.", error)
        } finally {
            runCatching { remote?.cancel(QairtDryRunWorkerProtocol.cancel(requestId)) }
            deathRecipient?.let { recipient -> runCatching { binder?.unlinkToDeath(recipient, 0) } }
            if (bound) runCatching { appContext.unbindService(connection) }
        }
    }

    companion object {
        private const val CONNECTION_TIMEOUT_MS = 15_000L
        private const val RUN_TIMEOUT_MS = 150_000L
    }
}

internal open class QairtDryRunWorkerException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

internal class QairtDryRunWorkerRemoteException(val code: String, message: String) :
    QairtDryRunWorkerException(message)

/**
 * Certification is an explicit foreground user action. Keep only its bound,
 * disposable process important while QAIRT allocates large HTP/DMA buffers;
 * otherwise LMKD may kill the worker before it can unload and certify. The
 * priority boost ends when [QairtDryRunWorkerClient.certify] unbinds.
 */
internal fun qairtDryRunBindingFlags(): Int =
    Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
