package com.muyuchat.mca

import com.muyuchat.core.deviceprofile.DeviceAccelerationAnalyzer
import com.muyuchat.core.deviceprofile.DeviceProfile
import com.muyuchat.core.deviceprofile.QnnRuntimeProfileSelector
import com.muyuchat.core.download.ImageEngineBundleSpec
import com.muyuchat.core.nativebridge.NativeQnnBridge
import java.io.File
import org.json.JSONObject

/**
 * QNN package inspection for the managed model download installer (P6/M8), moved verbatim from
 * ManagedModelDownloadInstaller: metadata-only context/bundle preflight (never creates a QNN
 * device/context/graph). device arrives as an explicit parameter and runtime-directory discovery as
 * a lambda (P6/M9 seam), so the preflight is fully JVM-testable; the installer keeps a
 * same-signature delegate so its call sites stay unchanged. QnnBundlePreflight is internal because
 * the installer consumes its return type; the metadata/diagnostic types stay file-private.
 */

internal data class QnnBundlePreflight(val status: String, val message: String)

private data class QnnPackageMetadata(
    val socModel: Int? = null,
    val socVersion: String? = null,
    val htpArch: Int? = null,
    val qnnSdk: String? = null,
    val source: String = ""
)

private data class QnnContextDiagnostic(
    val text: String,
    val metadataParsed: Boolean,
    val packageMetadata: QnnPackageMetadata? = null,
    val target: QnnContextTargetIdentity? = null
)

private fun readQnnPackageMetadata(bundleDir: File): QnnPackageMetadata? {
    val candidates = bundleDir.walkTopDown()
        .filter { file ->
            file.isFile && file.name.lowercase() in setOf(
                "metadata.json", "qnn_metadata.json", "context.json",
                "qnn_context.json", "runtime.json", "release_assets.json"
            )
        }
        .take(24)
        .toList()
    for (file in candidates) {
        val root = runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrNull() ?: continue
        val objects = buildList {
            fun collect(value: Any?, depth: Int) {
                if (depth > 4) return
                when (value) {
                    is JSONObject -> {
                        add(value)
                        val keys = value.keys()
                        while (keys.hasNext()) collect(value.opt(keys.next()), depth + 1)
                    }
                    is org.json.JSONArray -> {
                        for (index in 0 until value.length()) collect(value.opt(index), depth + 1)
                    }
                }
            }
            collect(root, 0)
        }
        fun firstInt(vararg keys: String): Int? = objects.asSequence()
            .flatMap { objectValue -> keys.asSequence().map { key -> objectValue.optInt(key, 0) } }
            .firstOrNull { it > 0 }
        fun firstText(vararg keys: String): String? = objects.asSequence()
            .flatMap { objectValue -> keys.asSequence().map { key -> objectValue.optString(key) } }
            .map { it.trim() }
            .firstOrNull(String::isNotBlank)
        val socModel = firstInt("soc_model", "socModel", "target_soc", "targetSoc")
        val htpArch = firstInt("htp_version", "htpVersion", "htp_arch", "htpArch", "htp_arch_version")
        val qnnSdk = firstText("qnnSdk", "qnn_sdk", "qairt", "qnn", "sdkVersion", "sdk")
        val socVersion = firstText("socVersion", "soc_version", "marketing_name", "chipset", "name")
        if (socModel != null || htpArch != null || qnnSdk != null || socVersion != null) {
            return QnnPackageMetadata(
                socModel = socModel,
                socVersion = socVersion,
                htpArch = htpArch,
                qnnSdk = qnnSdk,
                source = file.relativeTo(bundleDir).invariantSeparatorsPath
            )
        }
    }
    return null
}

/** Metadata-only check: it never creates a QNN device, context, or graph. */
internal fun inspectQnnBundleCompatibility(
    bundleDir: File,
    installedBundle: ImageEngineBundleSpec,
    device: DeviceProfile,
    qnnRuntimeDirectoriesJson: (File) -> String
): QnnBundlePreflight {
    val profile = device.accelerationProfile
    val currentChipset = profile.chipsetCode.ifBlank { device.socModel }
    val currentSocModel = DeviceAccelerationAnalyzer.expectedQnnSocModelForChipsetCode(currentChipset)
    val deviceArch = profile.qnnRuntime.htpArchVersion.takeIf { it > 0 }
        ?: DeviceAccelerationAnalyzer.expectedQnnHtpArchVersionForChipsetCode(
            currentChipset
        )
    val expectedProfile = installedBundle.requiredRuntimeProfile
    val contextSpecs = installedBundle.qnnSmokeSpecs
    val runtimeStatus = profile.qnnRuntime
    val packagedRuntimeAvailable = qnnImageBundleRuntimeProfiles(bundleDir).isNotEmpty()
    val runtimeIssues = buildList {
        // A device-wide probe can inspect a different SDK from the runtime
        // packaged with this model. The bundle tuple is checked at staging.
        if (!packagedRuntimeAvailable) {
            if (!runtimeStatus.qnnSystemLibraryPresent) add("Missing libQnnSystem.so")
            if (!runtimeStatus.qnnHtpLibraryPresent) add("Missing libQnnHtp.so")
            if (!runtimeStatus.htpSkelLibraryPresent) {
                val arch = deviceArch?.toString()?.let { "V${it}" } ?: "V*"
                add("Missing libQnnHtp ${arch} Skel.so")
            }
            if (!runtimeStatus.htpStubLibraryPresent) {
                add("Missing QNN HTP stub transport (libQnnHtpV*Stub.so)")
            }
            if (runtimeStatus.probeState.name == "LOAD_FAILED") {
                runtimeStatus.probeMessage.takeIf { it.isNotBlank() }
                    ?.let { add("Device global QNN runtime detection failed: ${it}") }
            }
        }
    }
    if (contextSpecs.isEmpty()) {
        android.util.Log.i("McaModelDownload", "QNN metadata unavailable: ${installedBundle.id} has no context specifications")
        return QnnBundlePreflight(
            "EXPERIMENTAL",
            buildString {
                append("The package does not state QNN contact/target SoC/HTP information that can be checked; the installation will not be intercepted by the equipment model and the decision will be physically loaded for the first time.")
                expectedProfile?.let { append(" Statement SDK = ${it.qnnSdk?: "Unknown"} 、HTP V ${it.htpArch?: "Unknown"} 。") }
                if (runtimeIssues.isNotEmpty()) append(" On this machine: ${runtimeIssues.joinToString("；")} 。")
            }
        )
    }
    val packageMetadata = readQnnPackageMetadata(bundleDir)
    val observedContextArchs = mutableSetOf<Int>()
    val observedContextSocModels = mutableSetOf<Int>()
    val observedContextSocVersions = mutableSetOf<String>()
    val observedContextSdkVersions = mutableSetOf<String>()
    val diagnostics = contextSpecs.map { spec ->
        val relative = resolvedDownloadedQnnContextPath(spec.contextBinary, emptyList())
        val direct = File(bundleDir, relative).canonicalFile.takeIf {
            it.path.startsWith(bundleDir.canonicalPath + File.separator)
        }
        val file = direct?.takeIf(File::isFile) ?: bundleDir.walkTopDown()
            .firstOrNull { it.isFile && it.name.equals(spec.contextBinary.substringAfterLast('/'), ignoreCase = true) }
            ?: return@map QnnContextDiagnostic(
                text = "${spec.contextBinary}: context file missing",
                metadataParsed = false
            )
        if (file.length() <= 0L) return@map QnnContextDiagnostic(
            text = "${spec.contextBinary}: context file empty",
            metadataParsed = false
        )
        val json = runCatching {
            NativeQnnBridge().inspectContextMetadata(
                file.absolutePath,
                qnnRuntimeDirectoriesJson(bundleDir)
            )
        }.getOrElse { error -> return@map QnnContextDiagnostic(
            text = "${spec.contextBinary}: preflight unavailable (${error.message ?: "native bridge unavailable"})",
            metadataParsed = false
        ) }
        val root = JSONObject(json)
        val runtime = root.optJSONObject("runtime")
        val metadata = root.optJSONObject("binaryMetadata")
        val parsed = metadata?.optBoolean("parsed", false) == true
        val socModel = metadata?.optInt("socModel", 0)?.takeIf { it > 0 }
        val socVersion = metadata?.optString("socVersion").orEmpty().trim().takeIf { it.isNotBlank() }
        val build = metadata?.optString("buildId").orEmpty()
        val runtimeArch = runtime?.optInt("htpArchVersion", 0)?.takeIf { it > 0 }
        val arch = socModel?.let(QnnRuntimeProfileSelector::htpArchVersionForSocModel)
        val sdk = qnnSdkVersionFromContextBuildId(build)
        socModel?.let(observedContextSocModels::add)
        socVersion?.let(observedContextSocVersions::add)
        arch?.let(observedContextArchs::add)
        sdk?.let(observedContextSdkVersions::add)
        val target = if (parsed) {
            qnnContextTargetIdentity(
                socModel = socModel ?: 0,
                socVersion = socVersion.orEmpty(),
                buildId = build,
                htpArch = arch
            )
        } else null
        QnnContextDiagnostic(
            text = buildString {
            append(spec.contextBinary).append(": ")
            if (!parsed) {
                append("Context metadata could not be read: ").append(metadata?.optString("message").orEmpty())
            } else {
                append("Target SoC=").append(socModel ?: "Unknown")
                arch?.let { append("/HTP V").append(it) }
                sdk?.let { append("，context SDK=").append(it) }
                metadata.optString("coreApiVersion").takeIf { it.isNotBlank() }?.let { append("，QNN core API=").append(it) }
                metadata.optString("backendApiVersion").takeIf { it.isNotBlank() }?.let { append("，backend API=").append(it) }
                runtime?.optJSONObject("compile")?.let { compile ->
                    append("，APK SDK headers=").append(if (compile.optBoolean("sdkHeadersPresent", false)) "Yeah." else "None")
                }
                runtimeArch?.let { append("Runtime HTP V selected for this survey").append(it) }
                if (deviceArch != null && arch != null && deviceArch != arch) {
                    append(";current device HTP V").append(deviceArch).append(" Unlike context")
                }
                if (build.isNotBlank()) append("，buildId=").append(build)
            }
            },
            metadataParsed = parsed,
            packageMetadata = packageMetadata,
            target = target
        )
    }
    val text = diagnostics.joinToString("；")
    val targetSocMismatch = currentSocModel != null && observedContextSocModels.any { it != currentSocModel }
    val targetArchMismatch = deviceArch != null && when {
        observedContextArchs.isNotEmpty() -> observedContextArchs.any { it != deviceArch }
        else -> expectedProfile?.htpArch?.let { it != deviceArch } == true
    }
    val currentSocLabel = currentSocModel?.toString() ?: "Unknown"
    val deviceArchLabel = deviceArch?.toString() ?: "Unknown"
    val declaredSdkMismatch = expectedProfile?.qnnSdk?.let { declared ->
        observedContextSdkVersions.any { observed ->
            qnnContextSdkMatchesDeclared(observed, declared) == false
        }
    } == true
    val metadataUnavailable = diagnostics.any { diagnostic ->
        !diagnostic.metadataParsed ||
            diagnostic.target?.socModel == null ||
            diagnostic.target?.sdkVersion == null
    }
    val missingContextFiles = diagnostics.any { diagnostic ->
        diagnostic.text.contains("context file missing") || diagnostic.text.contains("context file empty")
    }
    val preflightUnavailable = diagnostics.any { diagnostic ->
        diagnostic.text.contains("preflight unavailable") || diagnostic.text.contains("metadata could not be read")
    }
    val mismatchReasons = buildList {
        if (targetSocMismatch) {
            add("Target SoC ${observedContextSocModels.joinToString()} With the current SoC ${currentSocLabel} Different.")
        }
        if (targetArchMismatch) {
            val target = observedContextArchs.takeIf { it.isNotEmpty() }
                ?.joinToString("/V") ?: expectedProfile?.htpArch?.toString() ?: "Unknown"
            add("Package/content target HTP V ${target} With current device detection HTP V ${deviceArchLabel} Different.")
        }
        if (declaredSdkMismatch) {
            add("context SDK ${observedContextSdkVersions.joinToString()} With Statement SDK ${expectedProfile.qnnSdk} Different.")
        }
    }
    val reasons = mismatchReasons + listOfNotNull(
        "SoC/HTP/SDK metadata incomplete for QNN context".takeIf { metadataUnavailable }
    )
    return if (missingContextFiles || preflightUnavailable || reasons.isNotEmpty() || runtimeIssues.isNotEmpty()) {
        val profileText = expectedProfile?.let { "Package Statement ${it.qnnSdk} / HTP V ${it.htpArch}" } ?: "Package Undeclared QNN SDK/HTP"
        val reasonText = reasons.joinToString("；").ifBlank { "Unable to read complete context metadata" }
        val runtimeText = runtimeIssues.takeIf { it.isNotEmpty() }?.joinToString("；")
        android.util.Log.i("McaModelDownload", "QNN preflight ${installedBundle.id}: $profileText; $reasonText; runtime=${runtimeText ?: "ok"}; $text")
        val userMessage = buildString {
            packageMetadata?.let { declared ->
                append("Package metadata ${declared.source} ：SoC= ${declared.socModel?: "Unknown"} 、HTP V ${declared.htpArch?: "Unknown"} 、SDK= ${declared.qnnSdk?: "Unknown"} 。")
                append(" ")
            }
            when {
                missingContextFiles -> append("QNN context file is missing or empty (file integrity is reported separately from operational package compatibility). Please revalidate or redownload.")
                mismatchReasons.isNotEmpty() -> append(mismatchReasons.joinToString("；")).append("。")
                preflightUnavailable -> append("This machine is temporarily unable to read QNN metadata; this is not file damage and the first real loading will still give the final result.")
                metadataUnavailable -> append("QNN target SoC/HTP/SDK metadata are incomplete and precise compatibility cannot be confirmed at this time.")
            }
            runtimeText?.let {
                if (isNotEmpty()) append(" ")
                append("QNN run time:").append(it).append("。")
            }
            if (isNotEmpty() && text.isNotBlank()) append(" Diagnostics:").append(text)
            if (isEmpty()) append("When installed, the real QNN graph smoke determines whether or not to execute it; the unknown device retains a general loading path.")
        }
        QnnBundlePreflight(
            if (missingContextFiles) "FAILED" else "EXPERIMENTAL",
            userMessage
        )
    } else {
        val deviceText = deviceArch?.let { "Current Device HTP V ${it}" } ?: "Current Device HTP Unknown"
        android.util.Log.i("McaModelDownload", "QNN preflight ${installedBundle.id}: $deviceText; $text")
        QnnBundlePreflight(
            "PREFLIGHT_PASSED",
            "The package statement, the context metadata, and the pre-checking information of the running library are recorded separately; the actual compatibility is loaded by the isolation process and the graph execution decision. Models can be selected on the local page."
        )
    }
}
