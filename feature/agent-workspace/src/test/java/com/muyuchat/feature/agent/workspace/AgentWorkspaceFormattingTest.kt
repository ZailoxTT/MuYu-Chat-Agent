package com.muyuchat.feature.agent.workspace

import com.muyuchat.core.agent.contract.AgentModelLoadState
import com.muyuchat.core.agent.contract.AgentProtocolMode
import com.muyuchat.core.agent.contract.AgentRetryability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentWorkspaceFormattingTest {

    @Test
    fun relativeTimeUsesHumanBucketsAndClampsFutureValues() {
        assertEquals("Just now", formatRelativeTime(TEST_NOW, TEST_NOW))
        assertEquals("Just now", formatRelativeTime(TEST_NOW, TEST_NOW + 5_000L))
        assertEquals("Just now", formatRelativeTime(TEST_NOW, TEST_NOW - 59_999L))
        assertEquals("1 A minute ago", formatRelativeTime(TEST_NOW, TEST_NOW - 60_000L))
        assertEquals("59 A minute ago", formatRelativeTime(TEST_NOW, TEST_NOW - 3_599_999L))
        assertEquals("1 hour ago", formatRelativeTime(TEST_NOW, TEST_NOW - 3_600_000L))
        assertEquals("23 Hours ago", formatRelativeTime(TEST_NOW, TEST_NOW - 86_399_999L))
        assertEquals("1 Days ago", formatRelativeTime(TEST_NOW, TEST_NOW - 86_400_000L))
        assertEquals("30 Days ago", formatRelativeTime(TEST_NOW, TEST_NOW - 30L * 86_400_000L))
    }

    @Test
    fun bytesFormattingHandlesBoundariesAndDoesNotGoNegative() {
        assertEquals("0 B", formatBytes(-1L))
        assertEquals("0 B", formatBytes(0L))
        assertEquals("1023 B", formatBytes(1_023L))
        assertEquals("1.0 KB", formatBytes(1_024L))
        assertEquals("1.5 KB", formatBytes(1_536L))
        assertEquals("1.0 MB", formatBytes(1_024L * 1_024L))
        assertEquals("1.00 GB", formatBytes(1_024L * 1_024L * 1_024L))
        assertEquals("1.50 GB", formatBytes(1_610_612_736L))
    }

    @Test
    fun shortHashIsBoundedAndBlankIsExplicit() {
        assertEquals("—", formatShortHash(null))
        assertEquals("—", formatShortHash("  "))
        assertEquals("0123456789ab", formatShortHash("0123456789ab"))
        val value = "abcdef123456" + "0".repeat(52)
        assertEquals("abcdef123456…", formatShortHash(value))
    }

    @Test
    fun durationFormattingKeepsMinuteAndHourBoundaries() {
        assertEquals("0 秒", formatDurationShort(-5L))
        assertEquals("59 秒", formatDurationShort(59_000L))
        assertEquals("1 min 0 sec", formatDurationShort(60_000L))
        assertEquals("59 min 59 sec", formatDurationShort(3_599_000L))
        assertEquals("1 Time 0 min", formatDurationShort(3_600_000L))
    }

    @Test
    fun loadBadgeAndActionCoverBothLocalLoadStates() {
        assertEquals("Loaded", modelLoadBadge(AgentModelLoadState.LOADED))
        assertEquals("Not loaded", modelLoadBadge(AgentModelLoadState.UNLOADED))
        assertEquals("Go load the chat page", MODEL_UNLOADED_ACTION)
        assertEquals("Direct Load", MODEL_DIRECT_LOAD_ACTION)
        assertEquals("Local models", LOCAL_MODEL_SECTION_TITLE)
        assertEquals("Cloud models", CLOUD_MODEL_SECTION_TITLE)
        val hint = modelUnloadedHint("Qwen3 4B")
        assertTrue(hint.contains("Qwen3 4B"))
        assertTrue(hint.contains("Not loaded"))
        assertTrue(modelUnloadedPickerHint("Qwen3 4B").contains("Direct Load"))
        assertEquals("Model not loaded", statusLabel(AgentWorkspaceStatus.MODEL_UNLOADED))
    }

    @Test
    fun selectionReasonIsOneLineAndContractSourced() {
        assertEquals(
            "This agreement is not supported, Agent",
            modelSelectionReason(
                protocolMode = AgentProtocolMode.NONE,
                loadState = AgentModelLoadState.LOADED,
                availableOffline = true,
                networkEnabled = true
            )
        )
        assertEquals(
            MODEL_UNLOADED_SELECTION_REASON,
            modelSelectionReason(
                protocolMode = AgentProtocolMode.PROMPTED_V1,
                loadState = AgentModelLoadState.UNLOADED,
                availableOffline = true,
                networkEnabled = true
            )
        )
        assertEquals(
            MODEL_OFFLINE_SELECTION_REASON,
            modelSelectionReason(
                protocolMode = AgentProtocolMode.NATIVE,
                loadState = AgentModelLoadState.LOADED,
                availableOffline = false,
                networkEnabled = false
            )
        )
        assertNull(
            modelSelectionReason(
                protocolMode = AgentProtocolMode.PROMPTED_V1,
                loadState = AgentModelLoadState.LOADED,
                availableOffline = true,
                networkEnabled = false
            )
        )
    }

    @Test
    fun everyWorkspaceStatusHasANonBlankLabelAndTone() {
        AgentWorkspaceStatus.entries.forEach { status ->
            assertTrue("label for $status", statusLabel(status).isNotBlank())
            statusTone(status)
        }
        assertEquals("Completed", statusLabel(AgentWorkspaceStatus.SUCCEEDED))
        assertEquals("MCP Disconnected", statusLabel(AgentWorkspaceStatus.MCP_OFFLINE))
        assertEquals("Skill missing tools", statusLabel(AgentWorkspaceStatus.SKILL_MISSING_TOOL))
        assertEquals("Protocol not supported", statusLabel(AgentWorkspaceStatus.PROTOCOL_UNSUPPORTED))
        assertEquals("Reached run-out limit", statusLabel(AgentWorkspaceStatus.BUDGET_LIMIT))
        assertEquals("No model available", statusLabel(AgentWorkspaceStatus.NO_MODEL))
    }

    @Test
    fun protocolAndAvailabilityLabelsAreExplicit() {
        assertEquals("Native protocol", protocolLabel(AgentProtocolMode.NATIVE))
        assertEquals("Phrasing Protocol V1", protocolLabel(AgentProtocolMode.PROMPTED_V1))
        assertEquals("Unsupported Agent protocol", protocolLabel(AgentProtocolMode.NONE))
        assertEquals("Offline Available", offlineLabel(true))
        assertEquals("Need for networking", offlineLabel(false))
        assertEquals("Safely retry", retryabilityLabel(AgentRetryability.SAFE_RETRY))
    }

    @Test
    fun boundedTextTruncatesWithAnExplicitMarker() {
        assertNull(boundedText(null, 10))
        assertNull(boundedText("   ", 10))
        assertEquals("short", boundedText("short", 10))
        val truncated = requireNotNull(boundedText("x".repeat(50), 10))
        assertTrue(truncated.startsWith("x".repeat(10)))
        assertTrue(truncated.endsWith("（内容已截断）"))
    }

    @Test
    fun clockTimeUsesAStableHourMinuteShape() {
        assertTrue(formatClockTime(TEST_NOW).matches(Regex("^\\d{2}:\\d{2}$")))
    }
}
