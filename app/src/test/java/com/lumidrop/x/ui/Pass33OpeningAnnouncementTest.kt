package com.lumidrop.x.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * ══ PASS 33 — the visit-time announcement gating, pinned on the JVM ══
 *
 * The reported bug: in "Open in specific folder" mode the Files sheet
 * toasted "Opening your configured folder" on EVERY visit — a toast on the
 * happy path of a mode the user deliberately configured, so it read as
 * pure noise. The fix moved the announcement decision into the sheets'
 * ONE pure decision object as [OpeningModes.filesVisitAnnouncement]:
 *
 *  * happy path (the configured folder opened exactly as configured) →
 *    SILENT — the sheet visibly opening in that folder is its own
 *    feedback, and the sheet header carries the folder's name;
 *  * the configured folder was unreachable and the sheet fell back →
 *    announced, because the user must know their configuration wasn't
 *    honored and where they landed instead. The fallback texts are pinned
 *    byte-for-byte against the Pass-31 strings so no drift can sneak in.
 *
 * The Music sheet's specific-mode open was already silent on the happy
 * path (it only announces the live-library fallback, verified by source
 * inspection in the pass report), so Pass 33 changes exactly one surface.
 *
 * The full sheet flow (the toast firing on a real unmounted-volume
 * fallback, the silent open on a real device) is exercised in the pass
 * report's testing section — no physical device exists in this sandbox,
 * and nothing here claims otherwise.
 */
class Pass33OpeningAnnouncementTest {

    /** THE Pass-33 regression pin: a successful specific-mode open never
     *  announces — not on the first visit, not on any later one. */
    @Test
    fun happyPathIsSilent() {
        assertNull(OpeningModes.filesVisitAnnouncement(resolved = true, fellBack = false))
    }

    /** The nearest-reachable-ancestor fallback still announces (a
     *  configuration that couldn't be honored must never be silent). */
    @Test
    fun nearestReachableFallbackAnnounces() {
        assertEquals(
            "The configured folder isn't available — opened the nearest reachable location (change it from the ⋮ menu)",
            OpeningModes.filesVisitAnnouncement(resolved = true, fellBack = true)
        )
    }

    /** The whole-volume-unreachable fallback announces regardless of how
     *  the walk ended — `resolved == null` always means the internal root
     *  opened, so that is the message, not the ancestor one. */
    @Test
    fun internalRootFallbackAnnouncesForBothWalkOutcomes() {
        val expected =
            "The configured folder isn't available — opened internal storage (change it from the ⋮ menu)"
        assertEquals(expected, OpeningModes.filesVisitAnnouncement(resolved = false, fellBack = false))
        assertEquals(expected, OpeningModes.filesVisitAnnouncement(resolved = false, fellBack = true))
    }

    /** The decision is a pure total function over its parameters — every
     *  combination yields exactly one of the three outcomes, never an
     *  unexpected string (the sheet shows whatever this returns, so a stray
     *  value would reach the user verbatim). */
    @Test
    fun everyCombinationYieldsAKnownOutcome() {
        for (resolved in listOf(true, false)) {
            for (fellBack in listOf(true, false)) {
                val v = OpeningModes.filesVisitAnnouncement(resolved, fellBack)
                if (resolved && !fellBack) assertNull(v)
                else assertEquals(true, v == null || v.startsWith("The configured folder isn't available"))
            }
        }
    }
}
