package com.muyuchat.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pins the chat model `n_ctx` dialog contract: range plus the output-reservation rule. */
class ChatContextLengthTest {

    @Test
    fun acceptsAContextAboveTheOutputBudget() {
        assertNull(validateChatContextLength("16384", 1024))
        assertNull(validateChatContextLength(" 8193 ", 8192))
        assertNull(validateChatContextLength(MIN_CHAT_CONTEXT_LENGTH.toString(), 16))
        assertNull(validateChatContextLength(MAX_CHAT_CONTEXT_LENGTH.toString(), 65_536))
    }

    @Test
    fun rejectsAContextThatLeavesNoPromptBudget() {
        assertEquals(
            "Context n_ctx must be greater than maximum output tokens (current) 8192)",
            validateChatContextLength("8192", 8192)
        )
        assertEquals(
            "Context n_ctx must be greater than maximum output tokens (current) 4096)",
            validateChatContextLength("2048", 4096)
        )
    }

    @Test
    fun rejectsNonNumericAndOutOfRangeValues() {
        assertEquals(
            "Context n_ctx Please enter 512 Present 1048576 Integer between",
            validateChatContextLength("abc", 1024)
        )
        assertEquals(
            "Context n_ctx Please enter 512 Present 1048576 Integer between",
            validateChatContextLength("128", 16)
        )
        assertEquals(
            "Context n_ctx Please enter 512 Present 1048576 Integer between",
            validateChatContextLength("2000000", 1024)
        )
    }
}
