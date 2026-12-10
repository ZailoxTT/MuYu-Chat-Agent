package com.muyuchat.mca

import android.content.SharedPreferences
import java.security.MessageDigest
import java.util.Locale
import org.json.JSONObject

// R1/S3: 从 MainViewModel 抽出的 Local API 幂等键哈希（纯函数，JVM 可直测）。
internal fun localApiIdempotencyKeyHash(value: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(Locale.ROOT, byte.toInt() and 0xff) }

internal fun encodeDurableLocalApiResult(
    requestFingerprint: String,
    result: com.muyuchat.api.local.LocalApiControlResult
): JSONObject = JSONObject()
    .put("formatVersion", 1)
    .put("requestFingerprint", requestFingerprint)
    .put("state", "completed")
    .put("updatedAt", System.currentTimeMillis())
    .apply {
        when (result) {
            is com.muyuchat.api.local.LocalApiControlResult.Success -> {
                put("resultType", "success")
                put("httpStatus", result.httpStatus)
                put("retryAfterMs", result.retryAfterMs)
                put("json", result.json)
            }
            is com.muyuchat.api.local.LocalApiControlResult.Rejected -> {
                put("resultType", "rejected")
                put("httpStatus", result.httpStatus)
                put("retryAfterMs", result.retryAfterMs)
                put("code", result.code)
                put("message", result.message)
                put("detailsJson", result.detailsJson)
            }
        }
    }

internal fun decodeDurableLocalApiResult(
    entry: JSONObject,
    localApiTuningRejected: (Int, String, String) -> com.muyuchat.api.local.LocalApiControlResult
): com.muyuchat.api.local.LocalApiControlResult = when (entry.optString("resultType")) {
    "success" -> com.muyuchat.api.local.LocalApiControlResult.Success(
        json = entry.optString("json", "{}"),
        httpStatus = entry.optInt("httpStatus", 200),
        retryAfterMs = entry.optLong("retryAfterMs", 0L).coerceAtLeast(0L)
    )
    "rejected" -> com.muyuchat.api.local.LocalApiControlResult.Rejected(
        httpStatus = entry.optInt("httpStatus", 409),
        code = entry.optString("code", "control_plane_rejected"),
        message = entry.optString("message", "The request was denied at the local run-time control face."),
        detailsJson = entry.optString("detailsJson", "{}"),
        retryAfterMs = entry.optLong("retryAfterMs", 0L).coerceAtLeast(0L)
    )
    else -> localApiTuningRejected(
        409,
        "idempotency_journal_corrupt",
        "The Idempotency-Key final response record is not readable; replaying has been refused in order to avoid duplication of execution."
    )
}

internal fun runDurableLocalApiControlFor(
    preferences: SharedPreferences,
    lock: Any,
    idempotency: com.muyuchat.api.local.LocalApiIdempotencyContext,
    localApiTuningRejected: (Int, String, String) -> com.muyuchat.api.local.LocalApiControlResult,
    operation: () -> com.muyuchat.api.local.LocalApiControlResult
): com.muyuchat.api.local.LocalApiControlResult = synchronized(lock) {
    if (idempotency.key.isBlank() || idempotency.requestFingerprint.isBlank()) {
        return@synchronized localApiTuningRejected(
            400,
            "invalid_idempotency_context",
            "Idempotency-Key or request for fingerprints is invalid."
        )
    }
    val storageKey = "entry_${localApiIdempotencyKeyHash(idempotency.key)}"
    preferences.getString(storageKey, null)?.let { persisted ->
        val entry = runCatching { JSONObject(persisted) }.getOrNull()
            ?: return@synchronized localApiTuningRejected(
                409,
                "idempotency_journal_corrupt",
                "The persistent Idempotency-Key record is not readable; replaying has been refused in order to avoid duplication of implementation."
            )
        if (entry.optString("requestFingerprint") != idempotency.requestFingerprint) {
            return@synchronized localApiTuningRejected(
                409,
                "idempotency_key_conflict",
                "The same Idempotency-Key cannot be used for different requests."
            )
        }
        if (entry.optString("state") == "completed") {
            return@synchronized decodeDurableLocalApiResult(entry, localApiTuningRejected)
        }
        return@synchronized localApiTuningRejected(
            409,
            "idempotency_recovery_required",
            "This writing operation started but did not last the final response; please query the task/profile status and the system does not automatically duplicate."
        )
    }
    val pending = JSONObject()
        .put("formatVersion", 1)
        .put("requestFingerprint", idempotency.requestFingerprint)
        .put("state", "pending")
        .put("updatedAt", System.currentTimeMillis())
    if (!preferences.edit().putString(storageKey, pending.toString()).commit()) {
        return@synchronized localApiTuningRejected(
            503,
            "idempotency_journal_unavailable",
            "Unable to perpetuate services such as stylium, write operation not performed."
        )
    }
    val result = runCatching(operation).getOrElse {
        com.muyuchat.api.local.LocalApiControlResult.Rejected(
            httpStatus = 500,
            code = "control_plane_failure",
            message = "The local runtime control operation failed."
        )
    }
    val completed = encodeDurableLocalApiResult(idempotency.requestFingerprint, result)
    preferences.edit().putString(storageKey, completed.toString()).commit()
    result
}
