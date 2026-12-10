package com.muyuchat.mca

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

internal data class QwenWorkerExitEvidence(
    val processName: String,
    val timestampMs: Long,
    val reason: Int,
    val status: Int
)

internal fun currentQwenWorkerExit(
    exits: List<QwenWorkerExitEvidence>,
    packageName: String,
    requestStartedAtMs: Long
): QwenWorkerExitEvidence? = exits
    .filter { it.processName == "${packageName}:qwen_image21" && it.timestampMs >= requestStartedAtMs }
    .maxByOrNull { it.timestampMs }

internal fun qwenWorkerExitMessage(exit: QwenWorkerExitEvidence?): String = when (exit?.reason) {
    ApplicationExitInfo.REASON_LOW_MEMORY ->
        "The system has terminated the Qwen biograph process due to memory pressure. Please try again after reducing the resolution or releasing the loaded chat model; the total memory of the mobile phone is not equal to the current available memory."
    ApplicationExitInfo.REASON_CRASH_NATIVE ->
        "Qwen Brush Process (system exit code) "+exit.status+") can be regenerated; please keep a diagnostic log to locate running libraries or model problems."
    ApplicationExitInfo.REASON_CRASH ->
        "An anomaly occurs in the Qwen biograph process. You can regenerate it; see the cause of the anomaly in the diagnostic log."
    ApplicationExitInfo.REASON_ANR ->
        "The Qwen map process is not responsive and has been systematically terminated. It can be retried or reduced."
    ApplicationExitInfo.REASON_USER_REQUESTED ->
        "The Qwen graphic process is stopped by the system or user. Please keep applying the front desk and try again."
    else -> "The Qwen biomapping process has been disconnected and the system has not yet provided the reason for this withdrawal. It can be retried; this state cannot be directly judged to be insufficient memory."
}

internal fun readQwenWorkerExitMessage(context: Context, requestStartedAtMs: Long): String {
    val evidence = if (Build.VERSION.SDK_INT >= 30) runCatching {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val exits = manager?.getHistoricalProcessExitReasons(context.packageName, 0, 16).orEmpty()
            .map { QwenWorkerExitEvidence(it.processName, it.timestamp, it.reason, it.status) }
        currentQwenWorkerExit(exits, context.packageName, requestStartedAtMs)
    }.getOrNull() else null
    return qwenWorkerExitMessage(evidence)
}
