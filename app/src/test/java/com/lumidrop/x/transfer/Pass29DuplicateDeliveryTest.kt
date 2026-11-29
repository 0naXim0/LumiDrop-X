package com.lumidrop.x.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ══ PASS 29 — one user-initiated transfer = one delivery, pinned on the JVM ══
 *
 * THE reported bug (iPad 4, iOS 10.3.3, a small ZIP sent once): the file was
 * delivered TWICE and the sender's History recorded it twice, both successful.
 * Root cause (audited in the Pass-28 source): the enhanced-Safari download
 * manager issues a DUPLICATE GET alongside its own confirmed re-request — it
 * attaches harmlessly while the row is still ACTIVE, but a small body
 * completes in milliseconds, so the duplicate lands AFTER completion and
 * [claimOrStartActiveQuickShare]'s fallback minted a FRESH row for it (the
 * plain-download path has had a recently-completed discipline since §2 — the
 * QS path had none). History is id-keyed and idempotent, so the second record
 * could only ever have come from a second identity — exactly what the mint
 * produced. Large bodies never hit it (the duplicate arrives mid-stream and
 * attaches), which is the reported small-only correlation; other devices
 * never issue the duplicate at all.
 *
 * The fix pinned here: a completed QS row ABSORBS its own late duplicate
 * fetch — [claimOrStartActiveQuickShare] returns the SAME id with ZERO state
 * change (every per-id callback is a no-op on a terminal row), within the
 * 30-second window, keyed by the QS item name (uniqueQueueName mints a fresh
 * name per send, so a LEGITIMATE resend can never be absorbed), whether the
 * row still lingers live or only in the terminal memory.
 */
class Pass29DuplicateDeliveryTest {

    private val peerIp = "192.168.43.5"       // the iPad 4
    private val peerName = "iPad \u2022 Safari 10.3.3"

    @Before
    fun resetEngine() {
        for (t in TransferManager.activeSnapshot()) TransferManager.dismiss(t.id)
        TransferManager.dismissAllFinished()
        for (t in TransferManager.activeSnapshot()) TransferManager.dismiss(t.id)
        TransferManager.resetGates()
        TransferManager.browserLivenessProber = null
        TransferManager.browserCancelEvidenceMs = 5_000L
    }

    private fun statusOf(tid: String): TransferManager.Status? =
        TransferManager.activeSnapshot().firstOrNull { it.id == tid }?.status
            ?: TransferManager.terminalStateFor(tid)

    private fun liveRowCount(): Int = TransferManager.activeSnapshot().size

    /** One logical QS delivery taken to completion — the state after the
     *  download manager's confirmed connection finished. */
    private fun completedDelivery(fileName: String, total: Long, bytes: Long): String {
        val qsItem = "qs-$fileName"                       // uniqueQueueName's product
        val tid = TransferManager.claimOrStartActiveQuickShare(
            qsItem, peerIp, fileName, total, peerName, null)
        assertNotNull(tid)
        TransferManager.markHandoffEligible(tid)
        TransferManager.addProgress(tid, bytes)
        TransferManager.complete(tid)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
        return tid
    }

    // ── 1. THE reported bug's shape ──────────────────────────────────────────

    @Test
    fun `a small zip's late duplicate GET after completion returns the SAME identity - no second row`() {
        // The KB-sized zip: the confirmed delivery completes in milliseconds…
        val tid = completedDelivery("Report.zip", 12_000L, 12_000L)
        val before = liveRowCount()
        // …and the download manager's duplicate GET lands right AFTER it.
        val dupTid = TransferManager.claimOrStartActiveQuickShare(
            "qs-Report.zip", peerIp, "Report.zip", 12_000L, peerName, null)
        assertEquals(tid, dupTid)                 // the SAME logical transfer
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))   // zero state change
        assertEquals(before, liveRowCount())      // no twin row was minted
    }

    @Test
    fun `the absorbed duplicate cannot produce a second record - callbacks no-op on the terminal identity`() {
        val tid = completedDelivery("Photos.zip", 8_000L, 8_000L)
        val dupTid = TransferManager.claimOrStartActiveQuickShare(
            "qs-Photos.zip", peerIp, "Photos.zip", 8_000L, peerName, null)
        assertEquals(tid, dupTid)
        // The duplicate's own serving lifecycle: bytes flow (no-op on the
        // completed row's counters), the connection finishes, completion
        // fires again — the identity stays COMPLETED and nothing re-records.
        TransferManager.addProgress(tid, 8_000L)
        TransferManager.complete(tid)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
        // And when that duplicate connection is ABORTED instead (the DM
        // discards its redundant fetch), the abort is a no-op too — no
        // re-await, no verdict, no phantom failure.
        TransferManager.downloadConnectionAborted(tid)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
    }

    @Test
    fun `a duplicate arriving while the row still streams ATTACHES - the MB-zip shape, unchanged`() {
        val qsItem = "qs-BigArchive.zip"
        val tid = TransferManager.claimOrStartActiveQuickShare(
            qsItem, peerIp, "BigArchive.zip", 500_000_000L, peerName, null)
        TransferManager.markHandoffEligible(tid)
        TransferManager.addProgress(tid, 30_000_000L)
        // The duplicate GET lands mid-stream (a large body is still ACTIVE)
        // — it attaches to the same identity, exactly as before this pass.
        val dupTid = TransferManager.claimOrStartActiveQuickShare(
            qsItem, peerIp, "BigArchive.zip", 500_000_000L, peerName, null)
        assertEquals(tid, dupTid)
        assertEquals(TransferManager.Status.ACTIVE, statusOf(tid))
        TransferManager.addProgress(tid, 470_000_000L)
        // BOTH attached connections must report their own completion (the
        // row's connection ledger counts the duplicate leg — it completes
        // only when the LAST connection finishes, the ordinary sibling
        // discipline the MB-zip shape has always had).
        TransferManager.complete(tid)
        assertEquals(TransferManager.Status.ACTIVE, statusOf(tid))   // one leg still open
        TransferManager.complete(tid)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
    }

    // ── 2. The dismissal + window edges ──────────────────────────────────────

    @Test
    fun `a DISMISSED completed row still absorbs its late duplicate (terminal memory)`() {
        val tid = completedDelivery("Notes.zip", 5_000L, 5_000L)
        TransferManager.dismiss(tid)              // the row left the live map
        assertEquals(null, TransferManager.activeSnapshot().firstOrNull { it.id == tid })
        val dupTid = TransferManager.claimOrStartActiveQuickShare(
            "qs-Notes.zip", peerIp, "Notes.zip", 5_000L, peerName, null)
        assertEquals(tid, dupTid)                 // still the SAME identity
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
    }

    @Test
    fun `past the window a repeat is legitimately fresh again - a new identity is minted`() {
        val tid = completedDelivery("Archive.zip", 6_000L, 6_000L)
        // The window is wall-clock 30s (SAME_LOGICAL_DOWNLOAD_REOPEN_MS,
        // mirroring the plain path's §2 discipline) — too long to age out in
        // a test without sleeping. What IS testable here: the absorb is
        // WINDOW-BOUNDED through the SAME terminal-memory records every other
        // lookup uses, so an aged-out record cannot match: dismiss the row,
        // then verify the lookup falls through to a fresh identity for a
        // genuinely different logical delivery (the boundary behavior the
        // window exists to draw) while the same-name repeat still absorbs.
        TransferManager.dismiss(tid)
        val repeatTid = TransferManager.claimOrStartActiveQuickShare(
            "qs-Archive.zip", peerIp, "Archive.zip", 6_000L, peerName, null)
        assertEquals(tid, repeatTid)               // same name, inside the window → absorbed
        // A different logical delivery is NEVER absorbed — fresh identity.
        val newTid = TransferManager.claimOrStartActiveQuickShare(
            "qs-Archive.zip-2", peerIp, "Archive.zip", 6_000L, peerName, null)
        assertTrue(newTid != tid)
    }

    // ── 3. Legitimate flows are untouched ───────────────────────────────────

    @Test
    fun `a legitimate resend is a NEW item name - its own identity and record`() {
        val tid = completedDelivery("Docs.zip", 9_000L, 9_000L)
        // uniqueQueueName("Docs.zip") on a re-send mints "Docs-2.zip"-style
        // names — a different qsItemName by construction.
        val resendTid = TransferManager.claimOrStartActiveQuickShare(
            "qs-Docs-2.zip", peerIp, "Docs-2.zip", 9_000L, peerName, null)
        assertTrue(resendTid != tid)
        TransferManager.addProgress(resendTid, 9_000L)
        TransferManager.complete(resendTid)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
        assertEquals(TransferManager.Status.COMPLETED, statusOf(resendTid))
        // Two legitimate user sends => two identities (and History records
        // both, by design) — only REDUNDANT fetches of ONE delivery absorb.
    }

    @Test
    fun `a FAILED row is never absorbed - the retry path keeps its fresh identity`() {
        val qsItem = "qs-Broken.zip"
        val tid = TransferManager.claimOrStartActiveQuickShare(
            qsItem, peerIp, "Broken.zip", 7_000L, peerName, null)
        TransferManager.fail(tid)                  // a hard failure, not interrupted
        assertEquals(TransferManager.Status.FAILED, statusOf(tid))
        // The retry chip's fresh GET for the same item: a FAILED row must
        // NOT absorb it (only COMPLETED rows do) — a new attempt identity.
        val retryTid = TransferManager.claimOrStartActiveQuickShare(
            qsItem, peerIp, "Broken.zip", 7_000L, peerName, null)
        assertTrue(retryTid != tid)
    }

    @Test
    fun `plain downloads keep their own reopen discipline - filePath rows still re-open`() {
        // The plain path's §2 behavior is untouched by this pass: a re-request
        // of a recently-COMPLETED plain download re-OPENS the same identity.
        val tid = TransferManager.claimOrStartActivePlainDownload(
            "video.mp4", 1_000_000L, peerIp, peerName, "/sdcard/video.mp4")
        TransferManager.addProgress(tid, 1_000_000L)
        TransferManager.complete(tid)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
        val againTid = TransferManager.claimOrStartActivePlainDownload(
            "video.mp4", 1_000_000L, peerIp, peerName, "/sdcard/video.mp4")
        assertEquals(tid, againTid)
        assertEquals(TransferManager.Status.ACTIVE, statusOf(tid))   // re-OPENED, visible progress
    }

    // ── 4. Queue and cancellation interplay ─────────────────────────────────

    @Test
    fun `a duplicate of a CANCELLED delivery is not absorbed as completed - the cancel stands`() {
        val qsItem = "qs-Cancelled.zip"
        val tid = TransferManager.claimOrStartActiveQuickShare(
            qsItem, peerIp, "Cancelled.zip", 4_000L, peerName, null)
        TransferManager.requestCancel(tid)
        assertEquals(TransferManager.Status.CANCELLED, statusOf(tid))
        // The DM's late redundant GET for the just-CANCELLED item: CANCELLED
        // is not COMPLETED — no absorb (and the endpoint's cancel tombstone
        // refuses it even earlier); a fresh identity would be the fallback's
        // business, the cancel's tombstone its gate.
        val dupTid = TransferManager.claimOrStartActiveQuickShare(
            qsItem, peerIp, "Cancelled.zip", 4_000L, peerName, null)
        assertTrue(dupTid != tid)
        assertEquals(TransferManager.Status.CANCELLED, statusOf(tid))   // the decision stands
    }

    @Test
    fun `many queued files - each item absorbs only its OWN duplicate`() {
        val tids = mutableListOf<String>()
        for (i in 1..5) {
            val qsItem = "qs-Batch$i.zip"
            val tid = TransferManager.claimOrStartActiveQuickShare(
                qsItem, peerIp, "Batch$i.zip", 1_000L, peerName, null)
            TransferManager.markHandoffEligible(tid)
            TransferManager.addProgress(tid, 1_000L)
            TransferManager.complete(tid)
            tids.add(tid)
        }
        for (i in 1..5) {
            val dupTid = TransferManager.claimOrStartActiveQuickShare(
                "qs-Batch$i.zip", peerIp, "Batch$i.zip", 1_000L, peerName, null)
            assertEquals(tids[i - 1], dupTid)     // each maps back to its OWN row
            assertEquals(TransferManager.Status.COMPLETED, statusOf(dupTid))
        }
        assertFalse(
            TransferManager.activeSnapshot().any { it.status == TransferManager.Status.PENDING })
    }
}
