package com.muyuchat.feature.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Freezes the settings copy so a refactor cannot silently remove a label or help text. */
class SettingsSurfaceGoldenTest {

    @Test
    fun `every user-visible settings string is still present`() {
        val actual = englishLiterals()
        val golden = goldenFile()

        if (!golden.exists()) {
            golden.parentFile!!.mkdirs()
            golden.writeText(goldenText(actual))
            throw AssertionError(
                "Settings surface golden was missing and has been generated at $GOLDEN_PATH. " +
                    "Review it, commit it, then re-run."
            )
        }

        val frozen = golden.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
        val lost = frozen - actual.toSet()
        val added = actual - frozen.toSet()

        assertEquals(
            "settings strings disappeared from the UI; if a setting was intentionally " +
                "removed, that is a product change and needs its own task: $lost",
            emptyList<String>(),
            lost
        )
        assertEquals(
            "new settings strings appeared; add them to $GOLDEN_PATH once reviewed: $added",
            emptyList<String>(),
            added
        )
    }

    @Test
    fun `the settings surface is substantial enough for the golden to mean something`() {
        // A guard against the extraction silently breaking: if the regex stopped matching,
        // both sets would be empty and the comparison above would pass vacuously.
        val actual = englishLiterals()
        assertTrue(
            "expected the settings screen to carry hundreds of visible strings, found ${actual.size}",
            actual.size >= 300
        )
        assertTrue(
            "the settings source must still exist at its expected path",
            sourceFile().isFile
        )
    }

    /** Single-line quoted strings with at least one English letter, sorted and de-duplicated. */
    private fun englishLiterals(): List<String> =
        ENGLISH_LITERAL.findAll(sourceText())
            .map { it.groupValues[1].trim() }
            .distinct()
            .sorted()
            .toList()

    private fun sourceText(): String =
        SOURCE_FILES.joinToString("\n") { File(projectRoot(), it).readText() }

    private fun goldenText(values: List<String>): String = buildString {
        appendLine("# English strings in the settings source files, sorted and de-duplicated.")
        appendLine("# Generated from the source; reviewed before committing. See SettingsSurfaceGoldenTest.")
        appendLine("# A line disappearing means a settings label or help text was removed from the UI.")
        values.forEach { appendLine(it) }
    }

    private fun goldenFile(): File = File(projectRoot(), GOLDEN_PATH)

    private fun sourceFile(): File = File(projectRoot(), SOURCE_PATH)

    private fun projectRoot(): File {
        var directory: File? = File(requireNotNull(System.getProperty("user.dir"))).absoluteFile
        while (directory != null) {
            if (File(directory, "settings.gradle.kts").isFile) return directory
            directory = directory.parentFile
        }
        error("Unable to locate the project root from ${System.getProperty("user.dir")}")
    }

    private companion object {
        const val SOURCE_PATH =
            "feature/settings/src/main/java/com/muyuchat/feature/settings/SettingsScreens.kt"

        val SOURCE_FILES = listOf(
            SOURCE_PATH,
            "feature/settings/src/main/java/com/muyuchat/feature/settings/SettingsRuntimeScreen.kt",
            "feature/settings/src/main/java/com/muyuchat/feature/settings/SettingsLogsPrivacyScreens.kt",
            "feature/settings/src/main/java/com/muyuchat/feature/settings/SettingsSearchScreen.kt",
            "feature/settings/src/main/java/com/muyuchat/feature/settings/WebSearchDiagnostics.kt",
            "feature/settings/src/main/java/com/muyuchat/feature/settings/LocalApiToolScreen.kt",
            "feature/settings/src/main/java/com/muyuchat/feature/settings/LocalApiSelfTestSupport.kt",
            "feature/settings/src/main/java/com/muyuchat/feature/settings/SettingsSupport.kt"
        )
        const val GOLDEN_PATH = "feature/settings/src/test/resources/settings-surface.golden.txt"

        val ENGLISH_LITERAL = Regex("\"([^\"\\\\\\r\\n]*[A-Za-z][^\"\\\\\\r\\n]*)\"")
    }
}
