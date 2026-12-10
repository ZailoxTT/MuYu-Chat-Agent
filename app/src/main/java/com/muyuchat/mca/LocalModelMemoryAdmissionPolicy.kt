package com.muyuchat.mca

import com.muyuchat.core.deviceprofile.DeviceProfile
import com.muyuchat.core.modelstore.ChatModelRuntime
import com.muyuchat.core.modelstore.ModelManifest
import com.muyuchat.core.modelstore.sparseMoeInfo

internal enum class LocalModelMemoryAdmissionMode {
    ALLOW,
    SPARSE_MOE_MMAP,
    DENY
}

internal data class LocalModelMemoryAdmission(
    val mode: LocalModelMemoryAdmissionMode,
    val blocker: String? = null,
    val advisory: String? = null,
    val estimatedDenseNeedBytes: Long = 0L
) {
    val allowed: Boolean
        get() = mode != LocalModelMemoryAdmissionMode.DENY
}

/**
 * Product load admission. File-backed mmap pages and anonymous runtime memory
 * are deliberately not treated as the same thing.
 *
 * A metadata-identified sparse MoE on llama.cpp is admitted in supervised mmap
 * mode even when the GGUF is larger than the generic dense-model budget. The
 * runtime profile coordinator forces mmap on and mlock off for this capability;
 * native/runtime pressure guards remain authoritative after admission.
 */
internal object LocalModelMemoryAdmissionPolicy {
    fun evaluate(model: ModelManifest, device: DeviceProfile): LocalModelMemoryAdmission {
        if (model.runtime == ChatModelRuntime.GENIEX_QAIRT) {
            return LocalModelMemoryAdmission(LocalModelMemoryAdmissionMode.ALLOW)
        }

        val sparseMoe = model.sparseMoeInfo()
        if (model.runtime == ChatModelRuntime.LLAMA_CPP && sparseMoe.isSparseMoe) {
            val totalParametersB = sparseMoe.totalParametersB
            val activeParametersB = sparseMoe.activeParametersB
            val scale = if (activeParametersB != null && totalParametersB != null) {
                "Total ${formatScale(totalParametersB)} B / Every token activated engagement ${formatScale(activeParametersB)} B"
            } else {
                "The GGF architecture has been identified as thin MoE"
            }
            val pressureAdvisory = when {
                device.isLowMemory ->
                    "The system currently reports low memory and will continue to be tried in Map mode; it is recommended to close the backstage application first."
                device.availableRamBytes in 1 until 2L * GIB ->
                    "Current available memory is low and will still be tried in Map mode."
                else -> null
            }
            return LocalModelMemoryAdmission(
                mode = LocalModelMemoryAdmissionMode.SPARSE_MOE_MMAP,
                advisory = listOfNotNull(
                    "${scale} ;using the mamap file page is moved on demand, without static rejection by full GGUF size.",
                    pressureAdvisory
                ).joinToString(" ")
            )
        }

        val totalRam = device.displayTotalRamBytes
        val availableRam = device.availableRamBytes
        val modelBudget = device.modelMemoryBudgetBytes.takeIf { it > 0L }
            ?: maxOf(availableRam, (device.totalRamBytes * 0.70).toLong())
        val estimatedNeed = denseEstimate(model.sizeBytes)
        // A file-size/total-RAM estimate cannot prove that mmap, KV cache, or the selected
        // backend will fail. Keep pressure as a warning and let the real native load/graph result
        // decide; static RAM checks previously rejected viable large quantized models.
        val advisory = when {
            totalRam > 0L && estimatedNeed > (totalRam * 0.88).toLong() ->
                "Models required ${formatBytes(estimatedNeed)} Approaching the main memory. ${formatBytes(totalRam)} ;the original mamp load will continue to be tried and will be processed on the basis of actual error if failure occurs."
            device.isLowMemory ->
                "The system is currently in low memory (available approximately) ${formatBytes(availableRam)} ); still try to load the original and suggest closing the backstage application."
            estimatedNeed > modelBudget ->
                "Existing system available memory protocol ${formatBytes(availableRam)}, the operating budget is tight; the original loading results will be used."
            else -> null
        }
        return LocalModelMemoryAdmission(
            mode = LocalModelMemoryAdmissionMode.ALLOW,
            advisory = advisory,
            estimatedDenseNeedBytes = estimatedNeed
        )
    }

    private fun denseEstimate(fileBytes: Long): Long {
        if (fileBytes <= 0L) return 768L * MIB
        val scaled = if (fileBytes > Long.MAX_VALUE / 118L) {
            Long.MAX_VALUE
        } else {
            fileBytes * 118L / 100L
        }
        return if (scaled > Long.MAX_VALUE - 768L * MIB) Long.MAX_VALUE else scaled + 768L * MIB
    }

    private fun formatScale(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString() else "%.1f".format(value)

    private fun formatBytes(bytes: Long): String {
        val gib = bytes / GIB.toDouble()
        val mib = bytes / MIB.toDouble()
        return if (gib >= 1.0) "%.2f GB".format(gib) else "%.1f MB".format(mib)
    }

    private const val MIB = 1024L * 1024L
    private const val GIB = 1024L * 1024L * 1024L
}
