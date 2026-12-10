package com.muyuchat.mca

import com.muyuchat.core.engine.GenerationParams
import com.muyuchat.core.engine.McaInferenceService
import com.muyuchat.core.engine.ModelRuntimeIdentity
import com.muyuchat.feature.agent.AgentPendingProfile
import com.muyuchat.feature.agent.AgentTuningJobState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

internal fun stageDirectParameterProfileFor(
    store: UiStateWriter<AssistantProfileFields>,
    scope: CoroutineScope,
    engine: McaInferenceService,
    runtimeProfileStore: ModelRuntimeProfileStore,
    activeRuntimeIdentity: () -> ModelRuntimeIdentity?,
    runtimeUserOverrideFields: Set<String>,
    directParameterStageGeneration: AtomicLong,
    getActiveDirectParameterStageJob: () -> Job?,
    setActiveDirectParameterStageJob: (Job?) -> Unit,
    directParameterStageMutex: Mutex,
    adaptiveTuningJobIsActive: () -> Boolean,
    getActiveTuningJobId: () -> String?,
    getPendingProfileTransactionId: () -> String?,
    setPendingProfileTransactionId: (String?) -> Unit,
    params: GenerationParams
) {
    val identity = activeRuntimeIdentity() ?: return
    val active = engine.activeExecutionProfile() ?: return
    if (store.state.value.loadedModelId == null || active.runtimeIdentity.identityHash != identity.identityHash) return
    val stageGeneration = directParameterStageGeneration.incrementAndGet()
    getActiveDirectParameterStageJob()?.cancel()
    val job = scope.launch(Dispatchers.IO) {
        delay(120L)
        directParameterStageMutex.withLock {
            withContext(NonCancellable) stage@{
                if (stageGeneration != directParameterStageGeneration.get()) return@stage
                if (adaptiveTuningJobIsActive() || getActiveTuningJobId() != null) {
                    store.update {
                        it.copy(statusMessage = "The current task of optimization has not yet been completed; custom running parameters will be applied after completion or cancellation.")
                    }
                    return@stage
                }
                val latestParams = store.state.value.params
                if (latestParams != params) return@stage
                runCatching {
                    val nextRevision = nextExecutionProfileRevision(
                        committedRevision = active.revision,
                        persistedRevisions = runtimeProfileStore.profiles(identity.identityHash).map { it.revision }
                    )
                    val requested = engine.resolveExecutionProfile(
                        identity = identity,
                        requestedParamsJson = latestParams.toJson(),
                        profileId = "manual-${UUID.randomUUID().toString().replace("-", "").take(20)}",
                        revision = nextRevision
                    ).profile
                    val candidate = mergeUserRequestedIntoProfile(
                        base = active,
                        requested = requested,
                        authoritativeFields = runtimeUserOverrideFields
                    )
                    if (candidate.resolvedLoadSignature.digest == active.resolvedLoadSignature.digest &&
                        candidate.committedExecutionSignature.digest == active.committedExecutionSignature.digest
                    ) {
                        setPendingProfileTransactionId(null)
                        store.update {
                            it.copy(
                                reloadRequired = false,
                                pendingProfile = null,
                                statusMessage = "Custom parameters are consistent with the configuration currently in force."
                            )
                        }
                        return@runCatching
                    }

                    runtimeProfileStore.pendingTransaction(identity.identityHash)?.let { existing ->
                        if (existing.journal.transactionId != getPendingProfileTransactionId()) {
                            error("If you have a qualified candidate waiting to be processed, apply it, roll back or cancel it.")
                        }
                        val recovery = runtimeProfileStore.rejectCandidate(
                            transactionId = existing.journal.transactionId,
                            failureStage = "USER_EDIT_REPLACED",
                            failureCode = "SUPERSEDED",
                            failureSummary = "The user continues to modify the running parameters, and the old candidate has been replaced by the new candidate."
                        )
                        runtimeProfileStore.completeRecovery(
                            transactionId = existing.journal.transactionId,
                            restoredProfileId = recovery.rollbackProfileId
                        )
                    }

                    val transactionId = "manual-${UUID.randomUUID()}"
                    runtimeProfileStore.stageCandidate(
                        snapshot = candidate.toPersistedExecutionProfileSnapshot(
                            parentCommittedProfileId = active.profileId,
                            verificationLevel = PersistedProfileVerificationLevel.SAFE,
                            sourceSummaryJson = JSONObject()
                                .put("kind", "user_parameter_edit")
                                .put("authoritativeFields", JSONArray(runtimeUserOverrideFields.sorted()))
                                .toString()
                        ),
                        transactionId = transactionId,
                        rollbackTargetProfileId = active.profileId
                    )
                    if (stageGeneration != directParameterStageGeneration.get() || store.state.value.params != params) {
                        val recovery = runtimeProfileStore.rejectCandidate(
                            transactionId = transactionId,
                            failureStage = "USER_EDIT_SUPERSEDED",
                            failureCode = "SUPERSEDED",
                            failureSummary = "The user changes the parameter again during the candidate's establishment and the invalid candidate is withdrawn."
                        )
                        runtimeProfileStore.completeRecovery(transactionId, recovery.rollbackProfileId)
                        return@runCatching
                    }
                    setPendingProfileTransactionId(transactionId)
                    val currentCtx = active.resolvedLoadBoundValues.toJsonObject().optInt("n_ctx", store.state.value.stats.nCtx)
                    val pendingCtx = candidate.resolvedLoadBoundValues.toJsonObject().optInt("n_ctx", latestParams.nCtx)
                    store.update {
                        it.copy(
                            reloadRequired = true,
                            pendingProfile = AgentPendingProfile(
                                profileId = candidate.profileId,
                                revision = candidate.revision,
                                summary = "Current n_ctx= ${currentCtx} · n_ctx= to be applied ${pendingCtx}",
                                readyToApply = true
                            ),
                            tuningJobState = AgentTuningJobState.PAUSED,
                            tuningPhase = "Customize parameters to wait for application",
                            statusMessage = "Context modified to ${pendingCtx}, effective after reloading; current chat is still used ${currentCtx} 。"
                        )
                    }
                }.onFailure { error ->
                    if (error is CancellationException) return@onFailure
                    store.update {
                        it.copy(
                            pendingProfile = null,
                            reloadRequired = true,
                            statusMessage = "Could not close temporary folder: %s ${error.message?: "Unknown error"}"
                        )
                    }
                }
            }
        }
    }
    setActiveDirectParameterStageJob(job)
}
