package com.muyuchat.mca

import com.muyuchat.core.deviceprofile.DeviceProfileReader
import com.muyuchat.core.engine.GenerationParams
import com.muyuchat.core.engine.LoadParams
import com.muyuchat.core.engine.LocalChatRuntime
import com.muyuchat.core.engine.McaInferenceService
import com.muyuchat.core.modelstore.ModelManifest
import com.muyuchat.core.modelstore.ModelStoreRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

// R3-S26：稳定性自检纵切片自 MainViewModel 迁出（体逐字；依赖参数化/对象注入）。

/** R3-S26：两冒烟结果类型自 MainViewModel 迁出（private → internal，仅修饰符/文件变化）。 */
internal data class LocalGenerationSmokeResult(
    val visibleChars: Int,
    val completionTokens: Int,
    val decodeTps: Double
)

internal data class LocalApiStreamSmokeResult(
    val visibleContentSeen: Boolean,
    val doneSeen: Boolean,
    val stopCalls: Int
)

internal fun runAgentStabilitySmokeFor(
    scope: CoroutineScope,
    store: UiStateWriter<RuntimeProfileFields>,
    engine: McaInferenceService,
    modelStore: ModelStoreRepository,
    cloudApiStore: CloudApiStore,
    readinessGate: ManagedRuntimeReadinessRefreshGate,
    readinessPort: ManagedRuntimeReadinessPort,
    deviceReader: DeviceProfileReader,
    diagnostics: DiagnosticsOperations,
    cancelGeneration: () -> Unit,
    busy: (String) -> Unit,
    loadSmoke: suspend (ModelManifest, LocalChatRuntime, LoadParams) -> Long,
    generationSmoke: suspend (GenerationParams) -> LocalGenerationSmokeResult,
    apiSmoke: suspend () -> LocalApiStreamSmokeResult,
    engineSmoke: suspend (GenerationParams) -> LocalApiStreamSmokeResult
) {
        scope.launch(Dispatchers.IO) {
            val initialState = store.current
            if (initialState.isGenerating) {
                store.showStatus("Please stop the current generation and run the stability self-check.")
                return@launch
            }
            val requestedModel = initialState.models.firstOrNull { it.id == initialState.loadedModelId }
            if (requestedModel == null) {
                store.showStatus("Please load a local reasoning model and run the stability self-check.")
                return@launch
            }
            busy("Running stability self-checking...")
            runCatching {
                cancelGeneration()
                engine.stopGeneration()
                val preflight = modelStore.validateForLoad(requestedModel.id)
                val validatedCatalog = publishChatCatalogSnapshot(readinessPort)
                if (!preflight.canLoad) error("Could not close temporary folder: %s ${preflight.message}")
                val model = validatedCatalog.models.firstOrNull { it.id == requestedModel.id }
                    ?: requestedModel
                LocalModelMemoryAdmissionPolicy.evaluate(model, deviceReader.read()).blocker
                    ?.let { error("Could not close temporary folder: %s ${it}") }

                val runtime = model.runtime.toLocalChatRuntime()
                val loadParams = model.buildLoadParamsFor(initialState.params)
                val firstLoadMs = loadSmoke(model, runtime, loadParams)
                val secondLoadMs = loadSmoke(model, runtime, loadParams)
                val generation = generationSmoke(initialState.params)
                val apiGuard = apiSmoke()
                val apiEngine = engineSmoke(initialState.params)
                val nativeStats = engine.nativeStatsJson()
                val summary = buildString {
                    append("Reload ").append(firstLoadMs).append("ms / ").append(secondLoadMs).append("ms")
                    append(" · Stream ").append(generation.visibleChars).append(" Word")
                    append(" · API truncation check ").append(if (apiGuard.stopCalls == 0 && apiGuard.visibleContentSeen && apiGuard.doneSeen) "Pass." else "We need to check.")
                    append(" :: HTTP current ").append(if (apiEngine.visibleContentSeen && apiEngine.doneSeen) "Pass." else "We need to check.")
                    append(" · n_ctx ").append(JSONObject(nativeStats).optInt("nCtx", initialState.params.nCtx))
                }
                modelStore.markLoaded(model.id)
                cloudApiStore.saveSelectedBackend(ChatBackend.LOCAL)
                readinessGate.invalidate()
                val currentModels = modelStore.listModels()
                val currentLogs = engine.recentLogs()
                val diagnosticReport = diagnostics.buildDiagnosticReport()
                store.update { state ->
                    state.copy(
                        loadedModelId = model.id,
                        loadedModelName = model.displayName,
                        selectedChatBackend = ChatBackend.LOCAL,
                        models = currentModels,
                        busy = false,
                        nativeStatsJson = nativeStats,
                        logs = currentLogs,
                        localStabilitySmokeSummary = summary,
                        diagnosticReport = diagnosticReport,
                        statusMessage = "The stability check is through: ${summary}"
                    )
                }
            }.onFailure { error ->
                val message = "The stability self-check failed: ${error.message?: "Unknown error"}"
                val nativeStats = engine.nativeStatsJson()
                val diagnosticReport = diagnostics.buildDiagnosticReport()
                store.update {
                    it.copy(
                        busy = false,
                        nativeStatsJson = nativeStats,
                        localStabilitySmokeSummary = message,
                        diagnosticReport = diagnosticReport,
                        statusMessage = message
                    )
                }
            }
        }
    }
