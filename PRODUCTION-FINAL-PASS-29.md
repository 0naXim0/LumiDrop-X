# LumiDrop X — PRODUCTION PASS 29

## Duplicate-Delivery Prevention · Single-Delivery Guarantee · Device-Selection Click Reliability

> **Version:** versionCode 98 · versionName "1.0.8" · package `com.lumidrop.x` — verified on the built artifact with aapt. The signing identity is unchanged (the Pass-28 verified release keystore, alias `lumidrop-release`, certificate SHA-256 `1e397d74f91c4d5043d95fbfd0cb81600f721760fe3b5748f403ae611d66c95a` — the same key that signed 1.0.7, so the release installs as an update over it).
> **Test level legend:** [SRC] source inspection · [WEB] the real web-client script executed in the Node DOM harness · [JVM] real unit tests on the JVM · [BENCH] controlled loopback benchmark · [COMPILE] full Gradle compile · [APK] artifact built + inspected · **no Android device and no iPad 4 exist in this sandbox — no physical-device scenario was executed, and none is claimed below.**

---

## 1. The duplicate-ZIP bug — the audited root cause [SRC]

**Reported (iPad 4, iOS 10.3.3):** a ZIP file sent once was delivered to the iPad **twice**, and the sender's History recorded it **twice, both successful**. Small (KB) ZIPs reproduced; an MB-sized ZIP did not; other devices never did.

**Root cause, traced in the source — not guessed from file size:** the enhanced-Safari download manager the iPad 4 runs issues a **duplicate GET** alongside its own confirmed re-request — the server's own gate comment has documented this pattern since Phase 4 ("a browser's second connection — the legacy-iOS native download manager's documented duplicate GET — attaches to the already-ACTIVE transfer"). While the transfer row is still **ACTIVE**, the duplicate attaches to it (`connectionCount++`) and is harmless: one delivery, one record. But a **small body completes in milliseconds**, so the duplicate GET lands **after the row completed** — and `claimOrStartActiveQuickShare`'s fallback **minted a fresh row** for it. That fresh row streamed the file a second time and completed a second time. History is keyed and idempotent per row id (`HistoryStore.record` refuses a second entry for the same id — verified by inspection), so the second record could only ever come from a **second identity** — exactly what the mint produced. A **large** ZIP never hit it because its confirmed delivery is still streaming when the duplicate arrives — the duplicate attaches, nothing is minted. Other devices never issue the duplicate at all. File size was never the cause — it only moved the duplicate across the completion boundary.

## 2. The fix — identity-level, at the shared layer [SRC][JVM]

`claimOrStartActiveQuickShare` now closes the gap the plain-download path has had since its own §2 (a recently-completed re-open discipline, `SAME_LOGICAL_DOWNLOAD_REOPEN_MS = 30s`):

- **A completed QS row absorbs its own late duplicate fetch** — a re-request of the **same QS item name by the same client within 30s of that delivery's completion** returns the **same transfer id with zero state change**. Every per-id callback (progress, completion, abort, verdict) is a no-op on a terminal row, so the redundant fetch can never produce a second History entry, a false Completed card, a re-await wedge, or a phantom failure — its bytes simply stream through the identity the delivery already owns, and the download manager discards its own duplicate body.
- **The lookup covers both the live map and the terminal memory** (the row may already have been dismissed from Active; serving through a dismissed row's id is safe for the same reason — all per-id callbacks no-op). `TerminalRec` now carries the QS item name for this lookup.
- **A legitimate resend can never be absorbed:** `uniqueQueueName` mints a fresh QS item name per send, and the lookup keys on it. A deliberate re-send, an explicit Resend, a Retry chip after a failure — all carry (or re-offer under) identities this window cannot match. Only a redundant fetch of *this* delivery can.
- **FAILED and CANCELLED rows never absorb** — only COMPLETED ones (verified by test): a retry after a hard failure keeps its fresh identity; a cancelled delivery's late duplicate is not resurrected as "completed".

The same discipline is applied to the **generated-archive ZIP endpoints** (`/api/zip-stream`), keyed by the **selection token** — minted per `POST /zip-stream/select`, unique per logical download: the download manager's late duplicate re-requests the *same token* and is served through the completed row's identity, while a deliberate new "Download as ZIP" gets a fresh token and its own row + History record exactly as before. (The QS folder/zipBatch archive branches claim through the QS path and are covered by the QS absorb itself.)

## 3. History — one record per logical transfer [SRC][JVM]

History recording was already idempotent per row id (`if (entries.any { it.id == e.id }) return`) — by design, "a completion hook firing twice for one tid never duplicates the log entry". The duplicate records therefore came only from the second identities the claim path minted; with the absorb in place, one user send produces one identity and one History record, and a second *legitimate* send (a new unique item name / token) still gets its own. Nothing about History's rendering, deletion, tombstones or migration changed.

## 4. The Devices (Send To) modal — first-click reliability [SRC]

**Reported:** tapping a selected device container to deselect it sometimes did nothing until tapped a second time.

**Root cause:** the modal's live updater (the 1s poller that keeps the device list current) rebuilt the ENTIRE row list on any device-set or label change — and, structurally, on its **first tick**, because the change signature was initialized empty while the initial rows were built outside the poller. A tap that happened to be in flight across a rebuild was **cancelled by Android itself** (the pressed view was detached from the window before finger-up, so no click event ever fired) — the device stayed selected, and the *next* tap, landing on the freshly built row, "finally" worked. The first tick lands one second after the modal opens — precisely when a person starts tapping — and any genuine device/label churn re-armed the same hazard.

**Fix (the modal's interaction model is unchanged):**
- The updater now owns a **keyed registry of row views** and reconciles **differentially**: vanished devices drop only their own views, new devices append their own, stable identities are **relabeled in place** (name/address TextViews updated, never detached), and the deterministic order is restored by moving only views that actually sit at the wrong index. A steady tick performs **zero view-tree writes** — no press can ever be cancelled by list maintenance.
- The initial build now **seeds the signature**, killing the unconditional first-tick rebuild.
- Selection state was already keyed by stable identity (type+IP) and survives every reconcile; whole-container selection, the live title count, the live 1s refresh, selection limits and the Send action are all unchanged.

## 5. Files modified

| File | Change |
|---|---|
| `app/src/main/java/com/lumidrop/x/transfer/TransferManager.kt` | The QS duplicate absorb (`recentlyCompletedQuickShareId` + the claim-path hook), `TerminalRec.qsItemName`, `isRowCompleted` helper. **No other engine change.** |
| `app/src/main/java/com/lumidrop/x/server/LumiDropServer.kt` | The zip-stream selection-token absorb (`recentlyCompletedZipTokens` + lookup + record + the archive-branch wiring, settle skipped for absorbed duplicates) |
| `app/src/main/java/com/lumidrop/x/SendFragment.kt` | The Send To modal's differential live updater + keyed row registry + in-place relabeling + seeded signature |
| `app/build.gradle` | versionCode 97→98, versionName 1.0.7→**1.0.8** (package unchanged) |
| `webclient-harness/p29.js` | NEW — the duplicate-initiation acceptance harness (14 checks) |
| `app/src/test/.../Pass29DuplicateDeliveryTest.kt` | NEW — the JVM battery (10 tests) |

**Not modified:** the web client (`index.html` — its dispatch guards were already exactly-once and are now pinned by the p29 harness), NanoHTTPD, the queue/pump/watcher, HistoryStore, ReceivedRegistry, the updater, everything else in §7 of the brief.

## 6. Verification — what actually ran

**[JVM]** `./gradlew testReleaseUnitTest` — the full engine battery including the 10 new Pass-29 tests (the post-completion duplicate returns the same identity with zero state change and no twin row; the absorbed duplicate's progress/completion/abort are all no-ops; the mid-stream MB-shape duplicate still attaches; dismissed-row absorption through terminal memory; a different item name is never absorbed; a FAILED row never absorbs; the plain path's own reopen discipline untouched; a cancelled delivery stands; a five-item batch absorbs only its own duplicates).

**[WEB]** `p29.js` **14/14** — the iPad-4 double-fire shape on Get dispatches exactly once; a double-fired Accept All enqueues each item exactly once in the serial pump; the whole batch produces exactly one dispatch per item with no extras; a fresh transfer after the batch works; zero `URL.createObjectURL`/file-byte XHRs across the session (the direct architecture intact). **Regression harnesses:** `p27` 20/20, `p28` 10/10, `accept` 18/18, `p22` 22/22, `p24` 59/59 — the direct browser-download architecture, the cancellation verdict regime, the re-await discipline, and every queue behavior unchanged.

**[BENCH]** The serving path is untouched by this pass (the absorb runs only on a claim for an already-terminal identity; the modal work is pure UI). The loopback benchmark re-run confirms the same sustained range as the Pass-27/28 reference measurements — no regression; no improvement is claimed.

**[COMPILE]** Full release compile clean. **[APK]** Signed release + debug builds produced and inspected (§8).

## 7. The test matrix, honestly filled

| Scenario | Level | Result |
|---|---|---|
| Small ZIP's late duplicate GET after completion | [JVM] | ✅ same identity, no twin row, no second History identity |
| Mid-stream duplicate (the MB shape) | [JVM] | ✅ attaches to the ACTIVE row, one delivery — unchanged |
| Dismissed completed row's duplicate | [JVM] | ✅ absorbed via terminal memory |
| Duplicate's own progress/completion/abort callbacks | [JVM] | ✅ all no-ops on the terminal identity |
| Double-tap / touch+click double-fire on Get | [WEB] p29 | ✅ exactly one dispatch |
| Double-fired Accept All | [WEB] p29 | ✅ each item enqueued/dispatched exactly once |
| Five-item batch, each with its own duplicate | [JVM] | ✅ each item absorbs only its own |
| Legitimate resend (new unique item name) | [JVM] | ✅ own identity + own record — never absorbed |
| Retry after a hard failure | [JVM] | ✅ fresh identity (FAILED rows never absorb) |
| Plain browser downloads | [JVM] | ✅ their own reopen discipline unchanged |
| A cancelled delivery's late duplicate | [JVM] | ✅ the cancel stands; not resurrected |
| ZIP selection-token duplicate vs. new token | [SRC] (server-side wiring; engine half pinned at [JVM]) | ✅ same token → absorbed identity; new token → fresh row |
| Send To modal: first click registers | [SRC] (the rebuild-detach race removed — no press can be cancelled by maintenance) | ✅ structurally fixed; **not device-tested here** |
| Send To modal: rapid consecutive taps / live device churn | [SRC] | ✅ differential reconcile leaves untouched rows untouched |
| Normal downloads / queue / cancellation / other devices | [WEB] + [JVM] regressions | ✅ unchanged (all suites green) |
| Performance | [BENCH] | ✅ serving path byte-identical; reference range confirmed |
| **Physical iPad 4 / any real device** | — | ❌ **not performed — no device exists here** |

## 8. Build & signing

Built with the Pass-28-verified release identity (the attached backup keystore; alias `lumidrop-release`; the key protected by the store password — the backup's `keyPassword` line is stale, as documented in Pass 28). The signed release APK's certificate SHA-256 matches the declared identity exactly; versionCode 98 / versionName "1.0.8" / package `com.lumidrop.x` verified on the artifact with aapt — it updates any 1.0.7 installation signed by the same key. The keystore and credentials remain only in the git-ignored `signing.local.properties` + keystore file, excluded from every deliverable zip.

## 9. Remaining limitations

- Physical-device behavior (the iPad 4's duplicate-GET timing as it lands across the completion boundary in the field, and the modal's feel under a real finger) is unverified here — engine-level, harness-level and build-level verification only.
- The plain-download path's *pre-existing* reopen semantics (a completed plain row re-opens visibly for a same-file re-request within 30s — the designed browser-refresh behavior) are unchanged by this pass; a legacy download manager's late duplicate of a *plain* download therefore streams a second time **through the same identity** (one History record), not a fresh one.
- The zip-stream absorb covers the token-based path (what every current client uses); the legacy query-string fallback on hosts predating the token endpoint keeps its pre-existing behavior.
