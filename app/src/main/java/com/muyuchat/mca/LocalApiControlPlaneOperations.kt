package com.muyuchat.mca

import com.muyuchat.api.local.LocalApiBusyState
import com.muyuchat.api.local.LocalApiControlResult
import com.muyuchat.api.local.LocalApiPreflightRequest
import com.muyuchat.api.local.LocalApiPreflightResult
import com.muyuchat.api.local.LocalApiTuningJobCreateRequest
import com.muyuchat.core.engine.CompletionPreflight
import com.muyuchat.core.engine.McaInferenceService
import com.muyuchat.core.engine.ModelRuntimeIdentity
import com.muyuchat.core.modelstore.ModelManifest
import com.muyuchat.core.tuning.PerformanceMode
import com.muyuchat.core.tuning.UserPreference
import com.muyuchat.feature.agent.AgentEngineLifecycle
import com.muyuchat.feature.agent.AgentTuningJobState
// R1/S4: AgentDebugMode 已移至同包 AgentDebugModeSupport.kt，无需限定导入。
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * P8/S40 part 1: the read-only half of the Local API control plane. Busy-state and preflight
 * decisions moved verbatim out of MainViewModel's `LocalApiRuntime.controlPlane` object; the
 * VM object delegates here. Callers keep the same evaluation order and payloads.
 */
internal fun localApiBusyStateFor(state: MainUiState, tuningJson: () -> String): LocalApiBusyState {
    val busyCode = when {
        state.isGenerating || state.engineLifecycle == AgentEngineLifecycle.GENERATING ->
            "generation_in_progress"
        state.engineLifecycle == AgentEngineLifecycle.LOADING -> "model_loading"
        state.engineLifecycle == AgentEngineLifecycle.RELOADING -> "model_reloading"
        state.engineLifecycle == AgentEngineLifecycle.ROLLING_BACK -> "profile_rollback"
        state.tuningJobState in setOf(
            AgentTuningJobState.QUEUED,
            AgentTuningJobState.RUNNING,
            AgentTuningJobState.VALIDATING,
            AgentTuningJobState.CANCELING,
            AgentTuningJobState.RECOVERING
        ) -> "tuning_in_progress"
        state.busy && !state.isGenerating -> "runtime_busy"
        else -> return LocalApiBusyState.IDLE
    }
    return LocalApiBusyState(
        busy = true,
        code = busyCode,
        message = state.statusMessage ?: "The local model is in the process of being operated with exclusive ownership, and please try again later.",
        retryAfterMs = 1_000L,
        detailsJson = tuningJson()
    )
}

internal fun localApiPreflightFor(
    request: LocalApiPreflightRequest,
    state: MainUiState,
    engine: McaInferenceService,
    publicModelId: (displayName: String, id: String) -> String,
    runtimeProfileJson: () -> String
): LocalApiPreflightResult {
    val requestedModel = request.requestedModel?.trim().orEmpty()
    if (requestedModel.isNotBlank()) {
        val matches = requestedModel == state.loadedModelId ||
            requestedModel == state.loadedModelName ||
            state.models.firstOrNull { it.id == state.loadedModelId }?.let { model ->
                requestedModel == model.fileName ||
                    requestedModel == model.displayName ||
                    requestedModel == publicModelId(model.displayName, model.id)
            } == true
        if (!matches) {
            return LocalApiPreflightResult.Rejected(
                httpStatus = 409,
                code = "model_mismatch",
                message = "The requested model is not the current official MainActivity loaded model.",
                detailsJson = JSONObject()
                    .put("requestedModel", requestedModel)
                    .put("loadedModelId", state.loadedModelId)
                    .put("loadedModelName", state.loadedModelName)
                    .toString()
            )
        }
    }
    return when (val preflight = runBlocking(Dispatchers.IO) {
        engine.preflightChat(request.chatRequest)
    }) {
        is CompletionPreflight.Ready -> LocalApiPreflightResult.Ready
        is CompletionPreflight.Rejected -> LocalApiPreflightResult.Rejected(
            httpStatus = 409,
            code = preflight.code,
            message = preflight.message,
            detailsJson = JSONObject()
                .put("changedFields", JSONArray(preflight.changedFields.toList().sorted()))
                .put("quarantinedOverrides", JSONArray().also { array ->
                    preflight.quarantinedOverrides.forEach { value -> array.put(value.toString()) }
                })
                .put("profile", JSONObject(runtimeProfileJson()))
                .toString()
        )
    }
}

internal fun localApiTuningJobFor(
    requestedJobId: String?,
    currentIdentityKey: () -> String?,
    currentActiveTuningJobId: () -> String?,
    lookupJob: suspend (String) -> TuningJobEntity?,
    lookupActiveJob: suspend (String) -> TuningJobEntity?,
    tuningJson: () -> String,
    publicJobJson: (TuningJobEntity) -> JSONObject
): LocalApiControlResult {
    val requested = requestedJobId?.takeIf { it.isNotBlank() && !it.equals("current", ignoreCase = true) }
    val job = if (requested == null) {
        val identityKey = currentIdentityKey()
        runBlocking(Dispatchers.IO) {
            currentActiveTuningJobId()?.let { lookupJob(it) }
                ?: identityKey?.let { lookupActiveJob(it) }
        }
    } else {
        runBlocking(Dispatchers.IO) { lookupJob(requested) }
    }
    if (requested == null) {
        val payload = JSONObject(tuningJson())
        if (job != null) {
            payload
                .put("jobId", job.jobId)
                .put("state", job.state.lowercase(Locale.ROOT))
                .put("phase", job.phase)
                .put("job", publicJobJson(job))
        }
        return LocalApiControlResult.Success(payload.toString())
    }
    job
        ?: return LocalApiControlResult.Rejected(
            httpStatus = 404,
            code = "tuning_job_not_found",
            message = "No job to be done was found: ${requested}"
        )
    return LocalApiControlResult.Success(
        JSONObject(tuningJson())
            .put("job", publicJobJson(job))
            .toString()
    )
}

/**
 * P8/S40-2B-1: the MainViewModel surface used by [localApiCreateTuningJobFor]. Members mirror
 * the private helpers they delegate to so the moved body keeps its original call shapes; the
 * VM stays the only writer of `activeTuningJobId` and `MainUiState`.
 */
internal interface LocalApiTuningControlPort {
    fun activeRuntimeIdentity(): ModelRuntimeIdentity?
    fun activeModelForRuntimeProfile(): ModelManifest?
    fun localApiModelMatches(requestedModel: String, state: MainUiState, model: ModelManifest): Boolean
    fun localApiDebugMode(value: String): AgentDebugMode?
    fun localApiPerformancePreference(value: String?): UserPreference?
    fun localApiTuningRejected(
        httpStatus: Int,
        code: String,
        message: String,
        details: JSONObject = JSONObject()
    ): LocalApiControlResult.Rejected
    fun localApiTuningConflict(action: String, activeJobId: String?, message: String): LocalApiControlResult.Rejected
    fun localApiExclusiveLifecycleConflict(action: String, allowedStagedJobId: String? = null): LocalApiControlResult.Rejected?
    fun assignActiveTuningJobId(jobId: String?)
    fun updateUiState(transform: (RuntimeProfileFields) -> RuntimeProfileFields)
    fun tuningJobPublicJson(job: TuningJobEntity): JSONObject
    fun startAgentTuning(
        debugMode: AgentDebugMode,
        autoApply: Boolean,
        precreatedJob: TuningJobEntity?,
        preferenceOverride: UserPreference?
    ): Boolean
    suspend fun activeTuningJob(identityKey: String): TuningJobEntity?
    suspend fun createTuningJob(identityKey: String, autoApplyLoadChanges: Boolean, phase: String): TuningJobEntity
    suspend fun transitionTuningJob(
        jobId: String,
        state: PersistedTuningJobState,
        phase: String,
        failureCode: String?,
        failureSummary: String?
    ): TuningJobEntity?

    suspend fun tuningJob(jobId: String): TuningJobEntity?

    suspend fun pendingTransaction(identityKey: String): PendingRuntimeProfileTransaction?

    fun setTuningCancelRequested(value: Boolean)

    fun setTuningPauseRequested(value: Boolean)

    fun launchTuningApply(pending: PendingRuntimeProfileTransaction)

    suspend fun currentRuntimeState(identityKey: String): CurrentRuntimeProfileState?

    fun launchTuningRollback(identity: ModelRuntimeIdentity, model: ModelManifest)
}

/**
 * P8/S40-2B-1: the Local API control-plane main tuning-job create overload, moved verbatim out
 * of MainViewModel's `LocalApiRuntime.controlPlane` object. The VM keeps every state and
 * persistence write behind [LocalApiTuningControlPort]; evaluation order, rejection matrix and
 * payloads are unchanged.
 */
internal fun localApiCreateTuningJobFor(
    request: LocalApiTuningJobCreateRequest,
    idempotencyKey: String,
    state: MainUiState,
    engine: McaInferenceService,
    port: LocalApiTuningControlPort
): LocalApiControlResult = with(port) {
    val identity = activeRuntimeIdentity()
        ?: return localApiTuningRejected(
            httpStatus = 409,
            code = "model_not_loaded",
            message = "Please load local models through the official MainActivity."
        )
    val model = activeModelForRuntimeProfile()
        ?: return localApiTuningRejected(
            httpStatus = 409,
            code = "model_not_loaded",
            message = "The current model does not have a monetized local running identity."
        )
    if (engine.activeExecutionProfile() == null) {
        return localApiTuningRejected(
            httpStatus = 409,
            code = "profile_not_loaded",
            message = "The current model has not been created."
        )
    }
    if (!localApiModelMatches(request.modelId, state, model)) {
        return localApiTuningRejected(
            httpStatus = 409,
            code = "model_mismatch",
            message = "The model for the request is not currently official MainActivity loaded.",
            details = JSONObject()
                .put("requestedModel", request.modelId)
                .put("loadedModelId", state.loadedModelId)
                .put("loadedModelName", state.loadedModelName)
        )
    }
    val debugMode = localApiDebugMode(request.mode)
        ?: return localApiTuningRejected(
            httpStatus = 400,
            code = "invalid_tuning_mode",
            message = "Mode only supports quick, Standard, Deep or power_save."
        )
    val requestedPreference = localApiPerformancePreference(request.performancePreference)
    if (!request.performancePreference.isNullOrBlank() && requestedPreference == null) {
        return localApiTuningRejected(
            httpStatus = 400,
            code = "invalid_performance_preference",
            message = "Only Balanced, Speed, Quality, Long_context or Power_Save are supported."
        )
    }
    val preference = requestedPreference ?: if (debugMode == AgentDebugMode.PowerSave) {
        state.preference.copy(mode = PerformanceMode.PowerSave)
    } else {
        state.preference
    }
    val existing = runCatching {
        runBlocking(Dispatchers.IO) { activeTuningJob(identity.identityHash) }
    }.getOrElse { error ->
        return localApiTuningRejected(
            httpStatus = 409,
            code = "tuning_state_unavailable",
            message = error.message ?: "Could not read the current tuning job status."
        )
    }
    if (existing != null) {
        return localApiTuningConflict(
            action = "create",
            activeJobId = existing.jobId,
            message = "The current model has an uncompleted task of embedding."
        )
    }
    localApiExclusiveLifecycleConflict("create")?.let { return it }
    val job = runCatching {
        runBlocking(Dispatchers.IO) {
            createTuningJob(
                identityKey = identity.identityHash,
                autoApplyLoadChanges = request.autoApply,
                phase = "QUEUED"
            )
        }
    }.getOrElse { error ->
        return localApiTuningRejected(
            httpStatus = 409,
            code = "tuning_create_conflict",
            message = error.message ?: "Modified task creation failed."
        )
    }
    assignActiveTuningJobId(job.jobId)
    updateUiState {
        it.copy(
            tuningJobState = AgentTuningJobState.QUEUED,
            tuningPhase = "Waiting for an optimisation life cycle",
            statusMessage = "Local API has created an optimisation mission and is entering a secure candidate search."
        )
    }
    val started = startAgentTuning(
        debugMode = debugMode,
        autoApply = request.autoApply,
        precreatedJob = job,
        preferenceOverride = preference
    )
    if (!started) {
        val failed = runCatching {
            runBlocking(Dispatchers.IO) {
                transitionTuningJob(
                    jobId = job.jobId,
                    state = PersistedTuningJobState.FAILED,
                    phase = "START_REJECTED",
                    failureCode = "LIFECYCLE_CONFLICT",
                    failureSummary = "Modified assignments do not acquire life cycle ownership."
                )
            }
        }.getOrNull()
        assignActiveTuningJobId(null)
        updateUiState {
            it.copy(
                tuningJobState = AgentTuningJobState.FAILED,
                tuningPhase = "Commence conflict",
                statusMessage = "The modulation task could not be started and the running-time status has changed."
            )
        }
        return localApiTuningConflict(
            action = "create",
            activeJobId = failed?.jobId,
            message = "The modulation task could not be started and the running-time status has changed."
        )
    }
    return com.muyuchat.api.local.LocalApiControlResult.Success(
        json = JSONObject()
            .put("accepted", true)
            .put("job", tuningJobPublicJson(job))
            .put("idempotencyKeyAccepted", idempotencyKey.isNotBlank())
            .toString(),
        httpStatus = 202
    )
}


/**
 * P8/S40-2B-2: the Local API control-plane apply overload, moved verbatim out of
 * MainViewModel's `LocalApiRuntime.controlPlane` object. Validation chain, gated state writes
 * and the 202 accept payload are unchanged; the apply job launch and its lifecycle ownership
 * stay on the VM behind [LocalApiTuningControlPort.launchTuningApply].
 */
internal fun localApiApplyTuningJobFor(
    jobId: String,
    idempotencyKey: String,
    port: LocalApiTuningControlPort
): LocalApiControlResult = with(port) {
    val identity = activeRuntimeIdentity()
        ?: return localApiTuningRejected(409, "model_not_loaded", "Currently, there are no loaded local models.")
    if (activeModelForRuntimeProfile() == null) {
        return localApiTuningRejected(409, "model_not_loaded", "The current model does not have an operational configuration that can be applied.")
    }
    val job = runCatching {
        runBlocking(Dispatchers.IO) { tuningJob(jobId) }
    }.getOrNull() ?: return localApiTuningRejected(
        httpStatus = 404,
        code = "tuning_job_not_found",
        message = "No job to be done was found: ${jobId}"
    )
    if (job.identityKey != identity.identityHash) {
        return localApiTuningRejected(
            409,
            "tuning_job_model_mismatch",
            "This task is not part of the currently loaded model."
        )
    }
    localApiExclusiveLifecycleConflict("apply", allowedStagedJobId = jobId)?.let { return it }
    val pending = runCatching {
        runBlocking(Dispatchers.IO) { pendingTransaction(identity.identityHash) }
    }.getOrElse { error ->
        return localApiTuningRejected(
            409,
            "pending_profile_unavailable",
            error.message ?: "Can not get message: %s %s"
        )
    }
    if (pending == null || pending.journal.jobId != jobId) {
        return localApiTuningRejected(
            409,
            "staged_candidate_not_found",
            "There is no applicable service for this task."
        )
    }
    if (pending.journal.state != TuningJournalState.STAGED.name) {
        return localApiTuningRejected(
            409,
            "staged_candidate_not_ready",
            "Candidates are in the middle of the campaign. ${pending.journal.state.lowercase()}, application cannot be repeated."
        )
    }
    if (job.state !in setOf(PersistedTuningJobState.PAUSED.name, PersistedTuningJobState.RUNNING.name)) {
        return localApiTuningRejected(
            409,
            "tuning_apply_state_conflict",
            "Optimizing task currently in place ${job.state.lowercase()}, cannot apply staged candidate."
        )
    }
    assignActiveTuningJobId(jobId)
    setTuningCancelRequested(false)
    setTuningPauseRequested(false)
    updateUiState {
        it.copy(
            busy = true,
            engineLifecycle = AgentEngineLifecycle.RELOADING,
            tuningJobState = AgentTuningJobState.VALIDATING,
            tuningPhase = "Waiting for application",
            statusMessage = "Local API has accepted apply, is gaining a run-time life cycle."
        )
    }
    launchTuningApply(pending)
    return com.muyuchat.api.local.LocalApiControlResult.Success(
        json = JSONObject()
            .put("accepted", true)
            .put("action", "apply")
            .put("job", tuningJobPublicJson(job))
            .put("idempotencyKeyAccepted", idempotencyKey.isNotBlank())
            .toString(),
        httpStatus = 202
    )
}


/**
 * P8/S40-2B-3: the Local API control-plane rollback overload, moved verbatim out of
 * MainViewModel's `LocalApiRuntime.controlPlane` object. Validation chain, gated state writes
 * and the 202 accept payload are unchanged; the rollback job launch and its lifecycle
 * ownership stay on the VM behind [LocalApiTuningControlPort.launchTuningRollback].
 */
internal fun localApiRollbackTuningFor(
    idempotencyKey: String,
    port: LocalApiTuningControlPort
): LocalApiControlResult = with(port) {
    val identity = activeRuntimeIdentity()
        ?: return localApiTuningRejected(409, "model_not_loaded", "Currently, there are no loaded local models.")
    val model = activeModelForRuntimeProfile()
        ?: return localApiTuningRejected(409, "model_not_loaded", "The current model does not have a running configuration to roll back.")
    val runtimeState = runCatching {
        runBlocking(Dispatchers.IO) { currentRuntimeState(identity.identityHash) }
    }.getOrElse { error ->
        return localApiTuningRejected(409, "rollback_state_unavailable", error.message ?: "Could not read the rollback state.")
    } ?: return localApiTuningRejected(409, "rollback_not_available", "The current operating configuration is not sustainable.")
    runtimeState.activeJob?.let { activeJob ->
        return localApiTuningConflict(
            action = "rollback",
            activeJobId = activeJob.jobId,
            message = "Unfinished task of reprioritization exists and cannot be sent back."
        )
    }
    localApiExclusiveLifecycleConflict("rollback")?.let { return it }
    val active = runtimeState.activeProfile
        ?: return localApiTuningRejected(409, "rollback_not_available", "Currently there is no defined profile.")
    val rollbackTarget = active.parentCommittedProfileId
        ?: runtimeState.pointers?.lastKnownGoodProfileId?.takeIf { it != active.profileId }
    if (rollbackTarget == null) {
        return localApiTuningRejected(409, "rollback_not_available", "There is currently no earlier stable version to roll back.")
    }
    updateUiState {
        it.copy(
            busy = true,
            engineLifecycle = AgentEngineLifecycle.ROLLING_BACK,
            tuningJobState = AgentTuningJobState.RECOVERING,
            tuningPhase = "Waiting for rollback life cycle",
            statusMessage = "Local API accepts rollback, which is gaining a run-time life cycle."
        )
    }
    launchTuningRollback(identity, model)
    return com.muyuchat.api.local.LocalApiControlResult.Success(
        json = JSONObject()
            .put("accepted", true)
            .put("action", "rollback")
            .put("targetProfileId", rollbackTarget)
            .put("idempotencyKeyAccepted", idempotencyKey.isNotBlank())
            .toString(),
        httpStatus = 202
    )
}
