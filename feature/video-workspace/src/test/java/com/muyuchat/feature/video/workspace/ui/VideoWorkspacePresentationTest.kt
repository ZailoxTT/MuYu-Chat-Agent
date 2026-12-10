package com.muyuchat.feature.video.workspace.ui

import com.muyuchat.core.video.contract.VideoImportDiagnostic
import com.muyuchat.core.video.contract.VideoImportSeverity
import com.muyuchat.core.video.contract.VideoNode
import com.muyuchat.core.video.contract.VideoNodeTypeId
import com.muyuchat.core.video.contract.VideoNodeValue
import com.muyuchat.core.video.contract.VideoResourceState
import com.muyuchat.core.video.contract.VideoRunStage
import com.muyuchat.core.video.contract.VideoRunState
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure display mappings of the V1-05 library/run/import surfaces (no Android rendering). */
class VideoWorkspacePresentationTest {

    @Test
    fun `durations format as clock text without inventing hours`() {
        assertEquals("00:00", formatVideoDuration(0L))
        assertEquals("00:05", formatVideoDuration(5_000_000L))
        assertEquals("01:05", formatVideoDuration(65_000_000L))
        assertEquals("59:59", formatVideoDuration(3_599_000_000L))
        assertEquals("1:00:00", formatVideoDuration(3_600_000_000L))
        assertEquals("1:02:03", formatVideoDuration(3_723_000_000L))
        // Negative/unknown durations never render a negative clock.
        assertEquals("00:00", formatVideoDuration(-1L))
    }

    @Test
    fun `progress shows a percentage only when the owner reported both step and total`() {
        assertNull(videoRunProgress(null, 20L))
        assertNull(videoRunProgress(null, null))
        val countOnly = videoRunProgress(5L, null)
        assertEquals("Step 5", countOnly)
        assertTrue(countOnly!!.contains("%").not())
        assertEquals("Step 10 / 20 (50%)", videoRunProgress(10L, 20L))
        assertEquals("Step 21 / 20 (100%)", videoRunProgress(21L, 20L))
    }

    @Test
    fun `run state stage and resource map to English text labels`() {
        assertEquals("Queued", videoRunStateLabel(VideoRunState.QUEUED))
        assertEquals("Sampling", videoRunStateLabel(VideoRunState.SAMPLING))
        assertEquals("Cancellation requested", videoRunStateLabel(VideoRunState.CANCEL_REQUESTED))
        assertEquals("Completed", videoRunStateLabel(VideoRunState.COMPLETED))
        assertEquals("Failed", videoRunStateLabel(VideoRunState.FAILED))
        assertEquals("Unknown status", videoRunStateLabel(VideoRunState.UNKNOWN))
        assertEquals("Sample", videoRunStageLabel(VideoRunStage.SAMPLE))
        assertEquals("Resources released", videoResourceStateLabel(VideoResourceState.RELEASED))
    }

    @Test
    fun `import diagnostics summarize severity counts`() {
        val diagnostics = listOf(
            VideoImportDiagnostic(VideoImportSeverity.ERROR, "3", "inputs.width", "宽度必须是 32 的倍数"),
            VideoImportDiagnostic(VideoImportSeverity.WARNING, "7", null, "缺少可选节点"),
            VideoImportDiagnostic(VideoImportSeverity.INFO, null, null, "已忽略注释"),
        )
        assertEquals("3 diagnostics: 1 error, 1 warning, 1 info", importDiagnosticSummary(diagnostics))
        assertEquals("No diagnostics", importDiagnosticSummary(emptyList()))
    }

    @Test
    fun `diagnostic lines keep severity node and path anchors`() {
        val anchored = VideoImportDiagnostic(
            VideoImportSeverity.ERROR,
            "12",
            "inputs.seed",
            "种子超出范围",
        )
        assertEquals("[Error] Node 12 · Path inputs.seed: 种子超出范围", importDiagnosticLine(anchored))
        val bare = VideoImportDiagnostic(VideoImportSeverity.WARNING, null, " ", "工作流缺少编码节点")
        assertEquals("[Warning] 工作流缺少编码节点", importDiagnosticLine(bare))
    }

    @Test
    fun `prompt summary keeps the full text for semantics and the sheet`() {
        val prompt = "a red ball bouncing on a wooden table, cinematic light"
        val node = VideoNode(
            nodeId = "node-1",
            typeId = VideoNodeTypeId.INPUT_TEXT.typeId,
            typeVersion = 1,
            params = mapOf("prompt" to VideoNodeValue.TextValue(prompt)),
        )
        assertEquals(prompt, VideoNodePresentations.summaryOf(node))
    }

    @Test
    fun `bytes and created time render fixed readable text`() {
        assertEquals("0 B", formatVideoBytes(0L))
        assertEquals("1.5 KB", formatVideoBytes(1_536L))
        assertEquals("2.0 MB", formatVideoBytes(2L * 1024L * 1024L))
        assertEquals(
            "2026-10-18 14:05",
            formatVideoCreatedAt(
                1_792_303_500_000L,
                ZoneId.of("Asia/Shanghai"),
            ),
        )
        assertEquals("480 × 832", formatVideoResolution(480L, 832L))
    }
}
