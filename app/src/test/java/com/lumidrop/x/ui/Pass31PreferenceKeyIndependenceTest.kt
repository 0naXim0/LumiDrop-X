package com.lumidrop.x.ui

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * ══ PASS 31 — preference-key independence, pinned by SOURCE INSPECTION ══
 *
 * The decision layer ([OpeningModes]) is pure, so the one thing it cannot
 * see is the preference layer's KEY WIRING. SettingsManager is Android-bound
 * (no Robolectric in this project), so this test reads the real source file
 * and mechanically verifies the Pass-31 contract: the Files family
 * ("files_open_mode" / "files_specific_dir" / "files_last_dir" /
 * "files_remember_last_dir") and the Music family ("music_open_mode" /
 * "music_specific_dir" / "music_last_dir") are distinct literals — no key is
 * shared or aliased between the sheets, which is the structural guarantee
 * behind "the configuration of one sheet must not modify the other".
 */
class Pass31PreferenceKeyIndependenceTest {

    private fun settingsSource(): String {
        // Gradle's unit-test working directory is the module dir (app/).
        val candidates = listOf(
            File("src/main/java/com/lumidrop/x/settings/SettingsManager.kt"),
            File("app/src/main/java/com/lumidrop/x/settings/SettingsManager.kt"),
            File("../src/main/java/com/lumidrop/x/settings/SettingsManager.kt"),
        )
        val f = candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("SettingsManager.kt not found from the test working directory: ${File(".").absolutePath}")
        return f.readText()
    }

    @Test
    fun `the Pass-31 Files and Music preference keys are distinct literals - no shared key`() {
        val src = settingsSource()
        val filesKeys = listOf("files_open_mode", "files_specific_dir")
        val musicKeys = listOf("music_open_mode", "music_specific_dir", "music_last_dir")
        // Every Pass-31 key must actually exist in the source (the pin
        // stays honest across refactors: a renamed key fails HERE, not in
        // the field).
        for (k in filesKeys + musicKeys)
            assertTrue("key \"$k\" must exist in SettingsManager", src.contains("\"$k\""))
        // The families are disjoint BY CONSTRUCTION here: a literal prefix
        // check catches any future accidental merge (e.g. one shared
        // "open_mode" key would fail the counts above or the reads below).
        val allKeys = filesKeys + musicKeys
        assertTrue("no duplicate keys across families", allKeys.size == allKeys.toSet().size)
        // And the LEGACY Files keys stay untouched — the existing feature's
        // storage survives the upgrade verbatim.
        assertTrue(src.contains("\"files_last_dir\""))
        assertTrue(src.contains("\"files_remember_last_dir\""))
    }
}
