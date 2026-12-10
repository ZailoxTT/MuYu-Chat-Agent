package com.muyuchat.mca

internal data class PreparedLocalImageUi(
    val capabilities: LocalImageUiCapabilitiesSnapshot?,
    val readiness: String?,
    val label: String
)

/** Call on IO. Compose consumes only the immutable result, never the model filesystem. */
internal fun prepareLocalImageUi(model: LocalImageModelRecord, verified: Boolean?): PreparedLocalImageUi =
    try {
        val capabilities = model.imageCapabilitiesForUi()
        PreparedLocalImageUi(capabilities,
            model.localImageReadinessForUi(verified, capabilities),
            model.localImageReadinessLabelForUi(verified, capabilities))
    } catch (error: Exception) {
        PreparedLocalImageUi(null, "Could not read the model configuration: ${error.message}. Please refresh or re-import on the model page.", "Reading Failed")
    }
