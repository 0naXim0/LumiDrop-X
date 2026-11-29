package com.lumidrop.x.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/**
 * ══ PASS 30 — transfer-identity integrity, pinned on the JVM ══
 *
 * THE Pass-29 review finding: the QS item NAME is the transfer identity, but
 * the name mint ([LumiDropServer.uniqueQueueName]) only checked the VISIBLE
 * queue — so after an item was consumed and removed, a genuinely new send of
 * the same filename reused the same name, and the Pass-29 duplicate absorb
 * (keyed by name+peer within 30s of completion) swallowed that legitimate
 * new send into the previous completed transfer: no new row, no progress, no
 * new History record. The same reuse also let an explicit Resend/Retry
 * (which re-offered the SAME name) be swallowed, or let a new send attach to
 * a previous attempt's still-live row.
 *
 * The fix pinned here at the engine level: [qsIdentityInUse] — the
 * full-lifecycle name-in-use query the mint now consults. A name is taken
 * for the targeted peers while ANY live row (PENDING/ACTIVE/FAILED/CANCELLED
 * — all still claimable, attachable, re-openable or absorbable by name+peer)
 * or terminal-memory entry (TTL-bounded) carries it, so the mint hands a
 * genuine new send a DISTINCT name (the queue's own "(n)" convention) and
 * every genuinely new user operation gets a fresh, unambiguous identity —
 * immediately, never waiting for any deduplication window to expire.
 */
class Pass30IdentityIntegrityTest {

    private val ipad = "192.168.43.5"        // the iPad 4
    private val laptop = "192.168.43.9"      // the laptop browser
    private val peerName = "Peer"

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

    private fun claim(qsItem: String, peer: String, bytes: Long): String =
        TransferManager.claimOrStartActiveQuickShare(qsItem, peer, qsItem, bytes, peerName, null)

    // ── 1. THE reported shape: same-filename send right after completion ─────

    @Test
    fun `the completed identity keeps the name taken - so a new send MINTS a distinct one`() {
        val tid = claim("Report.zip", ipad, 9_000L)
        TransferManager.addProgress(tid, 9_000L)
        TransferManager.complete(tid)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
        // The mint's new full-lifecycle check: the name is still IN USE for
        // this peer (the completed row) — a genuinely new send of the same
        // filename gets "Report (1).zip", never the absorbed name.
        assertTrue(TransferManager.qsIdentityInUse("Report.zip", setOf(ipad)))
        assertFalse(TransferManager.qsIdentityInUse("Report (2).zip", setOf(ipad)))
        // And under the DISTINCT name the second send is a fully independent
        // logical transfer — its own identity, progress and completion.
        val tid2 = claim("Report (1).zip", ipad, 9_000L)
        assertNotEquals(tid, tid2)
        TransferManager.addProgress(tid2, 9_000L)
        TransferManager.complete(tid2)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid2))
        // Both legitimate sends own their separate records; the first is
        // still immune to a late duplicate of ITS OWN dispatch.
        assertEquals(tid, claim("Report.zip", ipad, 9_000L))
        assertEquals(tid2, claim("Report (1).zip", ipad, 9_000L))
    }

    @Test
    fun `a dismissed completed row still keeps the name taken (terminal memory)`() {
        val tid = claim("Docs.zip", ipad, 5_000L)
        TransferManager.addProgress(tid, 5_000L)
        TransferManager.complete(tid)
        TransferManager.dismiss(tid)
        assertTrue(TransferManager.qsIdentityInUse("Docs.zip", setOf(ipad)))
    }

    // ── 2. Peer scoping — different clients are independent ──────────────────

    @Test
    fun `the same filename for a DIFFERENT client is not taken - independent transfers`() {
        val tid = claim("Photo.jpg", ipad, 4_000L)
        TransferManager.addProgress(tid, 4_000L)
        TransferManager.complete(tid)
        // The iPad's completed identity does not hold the name for the laptop.
        assertFalse(TransferManager.qsIdentityInUse("Photo.jpg", setOf(laptop)))
        // Broadcast (null peers) DOES see it — a broadcast send's identity
        // could be claimed by any client, so the mint must not reuse it.
        assertTrue(TransferManager.qsIdentityInUse("Photo.jpg", null))
        // The laptop gets the SAME clean name and its own identity.
        val tid2 = claim("Photo.jpg", laptop, 4_000L)
        assertNotEquals(tid, tid2)
    }

    // ── 3. Non-completed identities are taken too (no reuse-while-live) ───────

    @Test
    fun `a FAILED row keeps the name taken - a retry after failure mints its own identity`() {
        val tid = claim("Broken.zip", ipad, 7_000L)
        TransferManager.fail(tid)
        assertEquals(TransferManager.Status.FAILED, statusOf(tid))
        assertTrue(TransferManager.qsIdentityInUse("Broken.zip", setOf(ipad)))
        // The retry's fresh name cannot be mistaken for the failed attempt —
        // no reopen/resurrection, a genuinely new attempt identity.
        val tid2 = claim("Broken (1).zip", ipad, 7_000L)
        assertNotEquals(tid, tid2)
        TransferManager.addProgress(tid2, 7_000L)
        TransferManager.complete(tid2)
        assertEquals(TransferManager.Status.FAILED, statusOf(tid))     // the old attempt's record stands
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid2))
    }

    @Test
    fun `a CANCELLED row keeps the name taken - a retry after cancel mints its own identity`() {
        val tid = claim("Stopped.zip", ipad, 6_000L)
        TransferManager.requestCancel(tid)
        assertEquals(TransferManager.Status.CANCELLED, statusOf(tid))
        assertTrue(TransferManager.qsIdentityInUse("Stopped.zip", setOf(ipad)))
        val tid2 = claim("Stopped (1).zip", ipad, 6_000L)
        assertNotEquals(tid, tid2)
        assertEquals(TransferManager.Status.CANCELLED, statusOf(tid)) // the decision stands
    }

    @Test
    fun `an ACTIVE row keeps the name taken - a second send cannot attach to the first's row`() {
        val tid = claim("Streaming.mp4", ipad, 10_000_000L)
        TransferManager.addProgress(tid, 100_000L)
        assertTrue(TransferManager.qsIdentityInUse("Streaming.mp4", setOf(ipad)))
        // With the distinct mint, the second send's row is separate — the two
        // user operations never collapse into one attachment.
        val tid2 = claim("Streaming (1).mp4", ipad, 10_000_000L)
        assertNotEquals(tid, tid2)
    }

    // ── 4. Concurrent claims: one logical transfer ───────────────────────────

    @Test
    fun `concurrent duplicate requests for the same fresh item create ONE logical transfer`() {
        val threads = 8
        val start = CountDownLatch(1)
        val results = java.util.Collections.synchronizedList(ArrayList<String>())
        val pool = (1..threads).map {
            Thread {
                start.await()
                results.add(claim("Concurrent.zip", ipad, 8_000L))
            }.apply { isDaemon = true }
        }
        pool.forEach { it.start() }
        start.countDown()
        pool.forEach { it.join(5_000) }
        assertEquals(threads, results.size)
        // Every concurrent duplicate resolved to the SAME identity — the
        // claim is the single check-then-act point (no twin rows minted).
        assertEquals(1, results.toSet().size)
        val tid = results[0]
        // All `threads` claims ATTACHED to that one identity (the connection
        // ledger counts every attached leg) — the row completes only when the
        // LAST connection reports in, the ordinary sibling discipline.
        for (i in 1 until threads) {
            TransferManager.addProgress(tid, 8_000L / threads)
            TransferManager.complete(tid)
            if (i < threads - 1) assertEquals(TransferManager.Status.ACTIVE, statusOf(tid))
        }
        TransferManager.addProgress(tid, 8_000L)
        TransferManager.complete(tid)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
    }

    @Test
    fun `concurrent duplicates of a COMPLETED delivery all absorb into the one identity`() {
        val tid = claim("Done.zip", ipad, 3_000L)
        TransferManager.addProgress(tid, 3_000L)
        TransferManager.complete(tid)
        val threads = 6
        val start = CountDownLatch(1)
        val mismatches = AtomicInteger(0)
        val pool = (1..threads).map {
            Thread {
                start.await()
                if (claim("Done.zip", ipad, 3_000L) != tid) mismatches.incrementAndGet()
            }.apply { isDaemon = true }
        }
        pool.forEach { it.start() }
        start.countDown()
        pool.forEach { it.join(5_000) }
        assertEquals(0, mismatches.get())
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
    }

    // ── 5. The Pass-29 duplicate-absorb behavior itself is preserved ─────────

    @Test
    fun `a real duplicate of a completed delivery is still absorbed - zero state change`() {
        val tid = claim("Real.zip", ipad, 2_000L)
        TransferManager.markHandoffEligible(tid)
        TransferManager.addProgress(tid, 2_000L)
        TransferManager.complete(tid)
        assertEquals(tid, claim("Real.zip", ipad, 2_000L))
        TransferManager.addProgress(tid, 2_000L)
        TransferManager.complete(tid)
        TransferManager.downloadConnectionAborted(tid)
        assertEquals(TransferManager.Status.COMPLETED, statusOf(tid))
    }
}
