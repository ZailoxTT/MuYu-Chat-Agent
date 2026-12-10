package com.muyuchat.feature.video.workspace

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Upper bound of one ComfyUI API-format document read from the system picker. */
internal const val MAX_COMFY_API_JSON_BYTES: Int = 4 * 1024 * 1024

/**
 * Reads one ComfyUI API-format JSON document with an explicit 4 MiB byte ceiling and strict
 * UTF-8 validation. Android's default reader would silently replace malformed bytes; here an
 * invalid encoding is a reported import failure, never a half-parsed workflow. A leading UTF-8
 * BOM is stripped because some exporters write it and JSON parsers reject it as content.
 */
internal fun readComfyApiJson(
    input: InputStream,
    maxBytes: Int = MAX_COMFY_API_JSON_BYTES,
): String {
    require(maxBytes > 0) { "The read limit must be positive" }
    val buffer = ByteArray(64 * 1024)
    val collected = ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        total += read
        if (total > maxBytes) {
            throw IllegalArgumentException("Import File More Than ${maxBytes / (1024 * 1024)} MiB ceiling")
        }
        collected.write(buffer, 0, read)
    }
    if (total == 0) throw IllegalArgumentException("Import file as empty")
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val text = try {
        decoder.decode(ByteBuffer.wrap(collected.toByteArray())).toString()
    } catch (invalid: CharacterCodingException) {
        throw IllegalArgumentException("Importing file is not a valid UTF-8 text", invalid)
    }
    return text.removePrefix("\uFEFF")
}
