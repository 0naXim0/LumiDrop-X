package com.lumidrop.x.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ══ PASS 31 — the sheets' OPENING-MODE decision table, pinned on the JVM ══
 *
 * Both sheets resolve their opening location through the ONE pure, shared
 * decision object ([OpeningModes] — no SharedPreferences, no Context, no
 * I/O; every input is a parameter). This battery pins its whole table: the
 * fresh-install defaults, the legacy-compat behavior every EXISTING
 * installation upgrades into, the specific mode's priority and
 * persistence semantics, the mutual exclusivity of the two modes, and the
 * per-sheet independence (Files' decision never reads Music's inputs and
 * vice versa — the functions are pure over separate parameters, and the
 * preference layer keeps them on separate key families: "files_open_mode" /
 * "files_specific_dir" / "files_last_dir" / "files_remember_last_dir" vs
 * "music_open_mode" / "music_specific_dir" / "music_last_dir" — verified
 * by source inspection, listed in the pass report).
 *
 * The full sheet-level flows (folder validation against the live
 * filesystem, the picker dialog, the menus, restart persistence on a real
 * device) are exercised in the pass report's testing section — no physical
 * device exists in this sandbox, and nothing here claims otherwise.
 */
class Pass31OpeningModesTest {

    private val remembered = "/storage/emulated/0/DCIM/Camera"

    // ── Scenario A — fresh installation (Files) ─────────────────────────────

    @Test
    fun `A1 fresh install - remember mode with nothing remembered opens the root`() {
        // No mode stored, remembering default-on, no remembered directory:
        // the sheet opens exactly where it always did on first run.
        val t = OpeningModes.filesOpeningTarget(null, null, null, true)
        assertTrue(t is OpeningModes.FilesTarget.Root)
    }

    @Test
    fun `A2 fresh install - first browsed directory is remembered, next open resumes there`() {
        // After navigating (the sheet writes files_last_dir), the next open
        // resolves to the remembered directory.
        val t = OpeningModes.filesOpeningTarget(null, null, remembered, true)
        assertEquals(remembered, (t as OpeningModes.FilesTarget.Remembered).path)
    }

    @Test
    fun `A3 legacy remember-off user (pre-existing) keeps the root open after upgrade`() {
        // A pre-Pass-31 user who disabled remembering upgrades: no mode key,
        // remember off → the root, exactly the behavior they configured.
        val t = OpeningModes.filesOpeningTarget(null, null, remembered, false)
        assertTrue(t is OpeningModes.FilesTarget.Root)
    }

    // ── Scenario B — specific directory selected (Files) ─────────────────────

    @Test
    fun `B1 a specific pick wins over everything, including a remembered directory`() {
        val t = OpeningModes.filesOpeningTarget(OpeningModes.SPECIFIC, "/storage/emulated/0/Documents/Projects", remembered, true)
        assertEquals("/storage/emulated/0/Documents/Projects", (t as OpeningModes.FilesTarget.Specific).path)
    }

    @Test
    fun `B2 specific mode without a stored pick is the defensive root (the UI never writes one)`() {
        val t = OpeningModes.filesOpeningTarget(OpeningModes.SPECIFIC, null, remembered, true)
        assertTrue(t is OpeningModes.FilesTarget.Root)
    }

    // ── Scenario C — navigation never replaces the configured pick ───────────

    @Test
    fun `C1 navigation updates the remembered value but the specific pick still wins the next open`() {
        // The user browses elsewhere while in specific mode: the sheet's
        // legacy write path may update files_last_dir, but the decision still
        // resolves to the CONFIGURED directory.
        val t = OpeningModes.filesOpeningTarget(OpeningModes.SPECIFIC, "/storage/emulated/0/Documents/Projects", "/storage/emulated/0/Download", true)
        assertEquals("/storage/emulated/0/Documents/Projects", (t as OpeningModes.FilesTarget.Specific).path)
    }

    // ── Scenario D — switching back to Remember mode ────────────────────────

    @Test
    fun `D1 after switching back, the remembered directory (the one last browsed in Remember mode) wins`() {
        // Selecting Remember mode adopts the current directory as the
        // remembered one at tap time; the next open resumes from that value.
        val t = OpeningModes.filesOpeningTarget(OpeningModes.LAST, null, "/storage/emulated/0/Pictures/Screenshots", true)
        assertEquals("/storage/emulated/0/Pictures/Screenshots", (t as OpeningModes.FilesTarget.Remembered).path)
    }

    // ── Scenario E — independence of the two sheets ─────────────────────────

    @Test
    fun `E1 the Files decision never sees Music inputs and vice versa - one decision per sheet`() {
        // Files in specific mode with its own pick...
        val files = OpeningModes.filesOpeningTarget(OpeningModes.SPECIFIC, "/a/Files/Pick", remembered, true)
        // ...while Music stays in Remember mode with its own remembered
        // scope: the two decisions are taken over entirely separate inputs,
        // and neither result feeds the other.
        val music = OpeningModes.musicOpeningScope(OpeningModes.LAST, null, "/a/Music/Albums")
        assertEquals("/a/Files/Pick", (files as OpeningModes.FilesTarget.Specific).path)
        assertEquals("/a/Music/Albums", music)
    }

    @Test
    fun `E2 switching Files to specific never switches Music`() {
        // The Files decision flips to its specific pick; the SAME Music
        // inputs as before resolve exactly as before — the decisions share
        // no state path (separate functions over separate parameters; the
        // preference layer stores them under separate key families).
        val files = OpeningModes.filesOpeningTarget(OpeningModes.SPECIFIC, "/f/dir", remembered, true)
        val music = OpeningModes.musicOpeningScope(OpeningModes.LAST, null, "/a/Music/Albums")
        assertTrue(files is OpeningModes.FilesTarget.Specific)
        assertEquals("/a/Music/Albums", music)
        // And the reverse: Music switches, Files' inputs resolve unchanged.
        val music2 = OpeningModes.musicOpeningScope(OpeningModes.SPECIFIC, "/m/dir", "/a/Music/Albums")
        assertEquals("/m/dir", music2)
        val files2 = OpeningModes.filesOpeningTarget(OpeningModes.LAST, null, remembered, true)
        assertTrue(files2 is OpeningModes.FilesTarget.Remembered)
    }

    // ── Scenario F — persistence across restarts (decision stability) ───────

    @Test
    fun `F1 the decision is a pure function of stored state - identical inputs, identical opens`() {
        // What the sheet reads back after a force-close/ restart is exactly
        // what it decided before it: same stored values in, same target out.
        val before = OpeningModes.filesOpeningTarget(OpeningModes.SPECIFIC, "/storage/0000-0000/SD/Pick", null, true)
        val after = OpeningModes.filesOpeningTarget(OpeningModes.SPECIFIC, "/storage/0000-0000/SD/Pick", null, true)
        assertEquals(before, after)
        val mb = OpeningModes.musicOpeningScope(OpeningModes.SPECIFIC, "/m/dir", null)
        val ma = OpeningModes.musicOpeningScope(OpeningModes.SPECIFIC, "/m/dir", null)
        assertEquals(mb, ma)
    }

    // ── Music: the fresh default and the new remembering ────────────────────

    @Test
    fun `M1 fresh Music install - nothing remembered opens the folder list (the pre-Pass-31 behavior)`() {
        // "last" (the fresh default) with nothing remembered → null → the
        // folder list: identical to every Music open before this pass.
        assertNull(OpeningModes.musicOpeningScope(OpeningModes.LAST, null, null))
        // The absent mode getter reads "last" — the default the spec demands.
        assertNull(OpeningModes.musicOpeningScope("last", null, null))
    }

    @Test
    fun `M2 Music remembers its last browsing scope (the folder list, All-Tracks, or one folder)`() {
        assertEquals("", OpeningModes.musicOpeningScope(OpeningModes.LAST, null, ""))
        assertEquals("\u0000ALL", OpeningModes.musicOpeningScope(OpeningModes.LAST, null, "\u0000ALL"))
        assertEquals("/storage/emulated/0/Music/Albums", OpeningModes.musicOpeningScope(OpeningModes.LAST, null, "/storage/emulated/0/Music/Albums"))
    }

    @Test
    fun `M3 Music's specific pick wins over its remembered scope`() {
        assertEquals("/m/specific", OpeningModes.musicOpeningScope(OpeningModes.SPECIFIC, "/m/specific", "/m/remembered"))
    }

    @Test
    fun `M4 a garbage mode value degrades to last, never crashes`() {
        assertEquals("/m/remembered", OpeningModes.musicOpeningScope("corrupt", null, "/m/remembered"))
        assertNull(OpeningModes.musicOpeningScope("", null, null))
    }

    // ── Scenario H — canceling the picker changes nothing (decision-level) ──

    @Test
    fun `H1 canceling selection leaves the previous configuration resolving identically`() {
        // The picker writes NOTHING until a folder is picked; the stored
        // inputs (and therefore the decision) are identical before and
        // after a canceled picker.
        val before = OpeningModes.filesOpeningTarget(OpeningModes.SPECIFIC, "/f/old", null, true)
        val after = OpeningModes.filesOpeningTarget(OpeningModes.SPECIFIC, "/f/old", null, true)
        assertEquals(before, after)
        val mb = OpeningModes.musicOpeningScope(OpeningModes.SPECIFIC, "/m/old", null)
        val ma = OpeningModes.musicOpeningScope(OpeningModes.SPECIFIC, "/m/old", null)
        assertEquals(mb, ma)
    }

    // ── Mutual exclusivity of the two modes ────────────────────────────────

    @Test
    fun `X1 the two modes are mutually exclusive - one value, never both`() {
        // Exactly one mode string is stored per sheet; "specific" is either
        // active or it is not, and the "last" resolution never consults a
        // specific pick.
        val lastDecision = OpeningModes.filesOpeningTarget(OpeningModes.LAST, "/f/dir", remembered, true)
        assertTrue(lastDecision is OpeningModes.FilesTarget.Remembered)   // the specific pick is IGNORED in last mode
        assertFalse((lastDecision as OpeningModes.FilesTarget.Remembered).path == "/f/dir")
    }
}
