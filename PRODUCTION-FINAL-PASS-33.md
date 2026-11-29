# LumiDrop X — PRODUCTION PASS 33

## The visit-time popup in "Open in specific folder" mode

> **Version (UNCHANGED, as required):** versionCode 98 · versionName "1.0.8" · package `com.lumidrop.x` — verified on the built artifact with aapt. The signing identity is unchanged (the release keystore, alias `lumidrop-release`, certificate SHA-256 `1e397d74f91c4d5043d95fbfd0cb81600f721760fe3b5748f403ae611d66c95a` — the same key that signed every release since 1.0.7, verified with apksigner on the final APK). This build's SHA-256: `ec09d5f40f0c868c5a900eadd748853f428dba3dd256d928d0ba71c7f90b404d`.
> **Test level legend:** [SRC] source inspection · [JVM] the Android unit suite · [APK] artifact built + inspected. **No physical Android device exists in this sandbox — nothing was run on one, and nothing below claims otherwise.**

---

## 1. The reported bug [SRC]

"Make sure that pop up 'Opening your configured folder' not shows every time I visit Files/Music sheet when I am 'Open in specific folder'."

**Root cause.** The Pass-31 Files sheet showed a toast on EVERY open in specific mode, with a success branch baked into the same expression as the failure branches (`if (resolved != null && !fellBack) "Opening your configured folder" else …`). A user who deliberately configured a starting folder saw that success toast on every single visit — pure noise, with no informational value: the sheet visibly opening in that folder is its own feedback, and the sheet header carries the folder's name. (The Music sheet never had this toast — its specific-mode open was already silent on the happy path; only its live-library fallback announces. Verified by source inspection; unchanged this pass.)

## 2. The fix [SRC] [JVM]

The announcement decision moved into the sheets' ONE pure decision object (`OpeningModes`, the same pinnable pattern the Pass-31 modes use), as `filesVisitAnnouncement(resolved, fellBack)`:

- **Happy path (the configured folder opened exactly as configured) → SILENT.** Not first-time-only, not once-per-launch — never. No state to track, no new preferences, deterministic on every device and every visit.
- **Honest fallbacks → still announced, byte-for-byte the Pass-31 texts** (pinned in tests so no drift can sneak in): the configured folder is unreachable and the sheet opened the nearest reachable ancestor, or the whole volume was unreachable and the internal storage root opened. A configuration that couldn't be honored must never be silent.
- The Files sheet's toast site now calls the pure decision and shows only a non-null result (LONG duration, exactly as the fallbacks always were).

No other behavior of the opening modes changed — the Pass-31 decision table (`filesOpeningTarget`, `musicOpeningScope`), the folder validation walk, the remembered-mode path, and the per-sheet independence are untouched, and the existing Pass-31 test battery still runs green against them.

## 3. Verification

- **[JVM] 486/486 green** — the full suite plus the NEW `Pass33OpeningAnnouncementTest` (4 tests): the happy path is null (THE regression pin — a successful specific-mode open never announces), the nearest-reachable fallback announces, the internal-root fallback announces for both walk outcomes, and every parameter combination yields one of the three known outcomes (never a stray string that could reach the user verbatim).
- **[JVM] The 16 Pass-31 opening-mode tests still green** — the mode machinery itself is unchanged.
- **[APK] The old toast string is GONE from the built release APK's dex (0 occurrences, verified by strings); the two fallback announcements are present (2 occurrences — exactly the two honest messages).** Certificate digest, versionCode 98 / versionName 1.0.8 / package name all verified on the final signed artifact.
- **No device-level test exists in this sandbox.** The observable claim verified here: the toast is gone from the compiled artifact and its gating is a pinned pure decision. On-device confirmation of the silent open remains open, as it has for every pass.

## 4. Build-environment recovery this pass (recorded for honesty)

The sandbox was partially recycled between passes, which this pass detected and repaired before any of the results above were produced:

- **The work tree was silently reverted in places**: 6 source files and `app/build.gradle` were back at old revisions (the build file at `versionCode 96` — pre-1.0.8!), the Pass-27..30 source and test files and their docs were deleted, and two stale Pass-26-era files were resurrected. Everything was restored from the verified Pass-32 source zip (this session's own deliverable); the tree was then diffed against that reference and confirmed to differ ONLY by this pass's intended changes (+25 and +19 lines in the two files below).
- **The Android SDK platform had lost `android.jar`** (reinstalled via sdkmanager; build-tools and platform-tools reinstalled likewise), and the Gradle caches were wiped (dependencies re-fetched).
- **JDK**: the system JDK 21 cannot build this project (a known AGP `core-for-system-modules.jar` incompatibility); a Temurin JDK 17 was installed under `tools/jdk` — the same JDK generation the earlier passes built with.
- **Signing**: the keystore was restored from the user's signing backup zip. The backup's `signing-values.txt` turned out to carry a WRONG key password (the keystore's real key password equals its store password — proven by a successful signing probe with the store password, after which the release build signed cleanly). The final APK's certificate digest above proves the restored material is the genuine release identity.

## 5. Files modified

| File | Change |
|---|---|
| `app/src/main/java/com/lumidrop/x/ui/OpeningModes.kt` | NEW pure decision `filesVisitAnnouncement` (+ its contract doc) |
| `app/src/main/java/com/lumidrop/x/ui/FilesPickerSheet.kt` | the visit-time toast now consults the pure decision — happy path silent, fallbacks unchanged |
| `app/src/test/java/com/lumidrop/x/ui/Pass33OpeningAnnouncementTest.kt` | NEW — the 4-test gating battery |

**Not modified:** the opening-mode decision table, the Music sheet (already silent on the happy path), any web-side code, `app/build.gradle` (version stays 98 / 1.0.8), the signing configuration beyond restoring the working credentials.

## 6. Remaining limitations

- "Music" in the report: the Music sheet never had the every-visit toast, so no Music change was needed — if the user's Music observation was a different popup (e.g. the live-library fallback firing because the configured folder has no music in the MediaStore), that fallback is intentionally honest and stays.
- On-device confirmation of the silent open (as with every pass in this sandbox) remains open.
