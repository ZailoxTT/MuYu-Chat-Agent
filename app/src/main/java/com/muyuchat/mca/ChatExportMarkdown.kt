package com.muyuchat.mca

import com.muyuchat.core.engine.Role

/**
 * The Markdown body MCA writes when a conversation is exported.
 *
 * This is an output format the user keeps, so its shape is a contract: a level-1 title, a
 * metadata block, then one level-2 section per message with the reasoning trace kept
 * separate from the final answer. `safeChatExportTitle` names the file; this produces what
 * goes inside it.
 *
 * Extracted verbatim from `MainViewModel` during P2; no heading, label, or separator was
 * changed.
 */

/**
 * Renders this conversation as Markdown.
 *
 * The export timestamp is read from the clock at call time, so two calls are not
 * byte-identical; everything else is a pure function of the record. Content is written
 * as-is, including Markdown the user or model produced; only a blank message is replaced
 * with a placeholder so the section is not left empty.
 */
internal fun ChatSessionRecord.toMarkdown(): String = buildString {
    append("# ").append(title).append("\n\n")
    append("- Exported: ").append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())).append("\n")
    append("- Messages: ").append(messages.size).append("\n")
    append("- Session ID: ").append(id).append("\n\n")
    messages.forEach { message ->
        append("## ").append(message.role.displayLabel()).append("\n\n")
        if (message.role == Role.ASSISTANT && message.reasoningContent.isNotBlank()) {
            append("### Reasoning")
            if (message.reasoningDurationMs > 0L) {
                append(" (took ").append(message.reasoningDurationMs / 1000).append(" seconds)")
            }
            append("\n\n")
            append(message.reasoningContent).append("\n\n")
            append("### Final response\n\n")
        }
        append(message.content.ifBlank { "(Empty message)" }).append("\n\n")
    }
}

/** Section heading used for each role in an exported conversation. */
internal fun Role.displayLabel(): String = when (this) {
    Role.SYSTEM -> "System"
    Role.USER -> "User"
    Role.ASSISTANT -> "MCA"
}
