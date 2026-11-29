# LumiDrop X — PRODUCTION PASS 31

## Instant Files-Sheet Performance · Custom Starting Directory

> **Version (UNCHANGED, as required):** versionCode 98 · versionName "1.0.8" · package `com.lumidrop.x` — verified on the built artifact with aapt. The signing identity is unchanged (the release keystore, alias `lumidrop-release`, certificate SHA-256 `1e397d74f91c4d5043d95fbfd0cb81600f721760fe3b5748f403ae611d66c95a` — the same key that signed every release since 1.0.7, so this build installs as an in-place update).
> **Test level legend:** [SRC] source inspection · [JVM] real unit tests on the JVM · [COMPILE] full Gradle compile · [APK] artifact built + inspected. **No Android device or emulator exists in this sandbox — no physical first-open latency was measured, no real storage was enumerated, and no on-device before/after timing exists. Every performance claim below is source-level operation accounting, explicitly labeled as such; nothing device-tested is claimed.**

---

## 1. Objective A — what actually made the first Files open slow [SRC]

The sheet already carries substantial past performance work (GOAT-PASS 3's `AppPrewarm` start-up prewarm; the process-level `FilesSheetCache` with mtime-verified entries, 24-entry LRU bound; the child-count fill pass off the listing's critical path; GOAT-PASS 16's 5-second volume-probe memo). Auditing the FULL open path found the remaining causes:

1. **The prewarm warmed the WRONG directory.** `prewarmFilesSheetCache` warmed only the storage ROOT's listing. But the sheet does not open on the root — with Remember-last-opened (the default since GOAT-PASS 5) it opens on the remembered directory, often several levels deep. The first open after launch paid a cold `canonicalFile` pass, a cold ancestor-validation walk (an `isDirectory`+`canRead` stat per level), and a cold `listFiles()` of exactly that directory — none of it prewarmed.
2. **The heaviest start-up work could race a quick first open.** `AppPrewarm` ran its steps in an order that put the whole-storage SEARCH-INDEX walk (a budgeted 25,000-entry traversal — by far the heaviest step) BEFORE the MediaStore warm-ups. A user tapping Files in the first seconds after launch raced that walk's I/O for the very dentry cache the open needed — first-open lag that later opens (everything warm) never paid.
3. **Each open paid the volume probe twice.** `ExternalVolumes.mounted()` — a binder round-trip plus a readability stat per removable volume — ran once at sheet-build time and AGAIN inside the first `load()` (the 5-second memo never applies to a fresh sheet instance whose probe stamp starts at zero). Two synchronous main-thread storage queries per open, one of them pure redundancy within a single frame.

### The fixes (smallest reliable changes; no caching of anything the open does not already trust)

1. **`prewarmFilesSheetCache(context)` now warms the directory the NEXT open will actually resolve to** — the Specific-directory pick when that mode is active, otherwise the remembered directory — validated exactly the way the open itself validates it (the walk also warms every ancestor's dentry along the path), in addition to the root. The first frame after launch now paints the real starting content from resident data instead of spinner-first. The target read is best-effort: an absent/dead target skips silently, and the open's own validation remains the sole correctness path (no staleness is introduced — the cache is the same mtime-verified LRU the interactive path already uses; a changed directory is a cache miss by construction).
2. **`AppPrewarm`'s steps are re-sequenced by first-interaction need:** the Files-critical quick steps (SharedPreferences, the binder warm-up, the opening-target + root prewarms — all stat/list work) land FIRST; the MediaStore warm-ups follow; the 25,000-entry search-index walk moved LAST. Nothing heavy now competes with the Files open; the index is only on the first SEARCH's critical path, which comes much later than the first open.
3. **The open's first `load()` reuses the frame's build-time volume resolution** (`firstLoadAfterBuild`): one storage probe per open instead of two. Every later navigation keeps the per-call freshness exactly as before (a card pulled mid-browse still disappears at the next navigation), and the Open-Received-Folder flow's own explicit probe is untouched.

**What was deliberately NOT done:** no rewrite of the per-open programmatic sheet build (the perceived cost there is one-time class-load/JIT on the very first open only — an architectural change the pass forbids); no speculative caching beyond the existing mtime-verified LRU; no content sacrificed — listings stay live (a changed directory is a miss), counts still fill asynchronously, and the GOAT-PASS 9 live-sync refresh while the sheet is open is untouched.

## 2. Objective B — the two opening modes [SRC][JVM]

Both sheets' three-dot menus now carry ONE mutually exclusive opening-mode group (radio semantics — tapping the already-active mode is a no-op; one stored mode value per sheet, never two independent toggles):

- **Remember last opened** (the fresh-install default for both sheets; the existing Files behavior, preserved byte-for-byte through the `files_remember_last_dir`/`files_last_dir` keys).
- **Open in specific folder…** — the app's own multi-root visual directory browser (`showFolderPickerDialog`, the same picker the Received-destination setting uses): internal storage plus every mounted SD/USB root, plain `java.io.File` paths under the app's existing MANAGE_EXTERNAL_STORAGE grant. **No new permissions** (nothing SAF/persistable-grant-shaped is introduced — the "persistent permission where the framework requires it" clause does not apply to this app's file-access model). **Cancel-safe by construction**: nothing is written until a directory is actually picked. Picking stores it, switches the mode, and confirms with a toast; the menu item's label carries the configured folder's name so the user can always see which directory opens next.

### Per-sheet independence (structural)

Every preference lives on its OWN key family — Files: `files_open_mode` / `files_specific_dir` (+ the legacy `files_last_dir` / `files_remember_last_dir`); Music: `music_open_mode` / `music_specific_dir` / `music_last_dir` — pinned mechanically by `Pass31PreferenceKeyIndependenceTest` (a source-inspection test that fails if any key is renamed, aliased or shared). The decision layer (`OpeningModes`, a new pure object) resolves each sheet over its own explicit parameters; the JVM battery pins the full decision table.

### The resolution rules

- **Files** opens on: the explicit start-directory flow (unchanged) → the Specific pick when that mode is active → the remembered directory when remembering is on → the storage root. The Specific pick is validated on EVERY open (dead → nearest living parent inside its own volume, at most that volume's root, then the internal root), with an honest toast on fallback, and is **never silently re-saved** — browsing elsewhere never replaces it (Scenario C). Switching back to Remember adopts the directory on screen as the remembered one (Scenario D).
- **Music** (which had NO opening memory before this pass — it always opened on the folder list): Remember mode now records every genuine browsing scope (the folder list, the All-Tracks view, one folder) and restores it, validated against the LIVE library; in Specific mode nothing is written (the remembered value keeps reflecting Remember-mode browsing). A specific pick resolves against the live library — a folder with no music in it falls back honestly to the folder list with a toast, and the configuration survives until the user changes it. A sheet opened BY the floating player still reveals the playing track (the focus-track flow keeps priority, unchanged).

### Defaults, upgrades, and one honest menu-behavior change

Fresh installs: both sheets default to Remember (Files via the legacy default; Music via the `"last"` default of the new key), with nothing remembered yet — opening exactly where they always did, and no onboarding step. Existing installations: a user who never touches the new mode items keeps their stored behavior verbatim (a null Files mode resolves through the legacy keys; Music's absent-mode default opens the folder list exactly as before, and only after they browse does remembering kick in — the feature the pass adds). **The one deliberate behavior change:** the legacy Files menu item was a toggle (tapping "Remember last opened folder" while ON turned remembering OFF). In the two-mode model the item is a radio choice — it cannot turn remembering off, because the two-mode spec has no third "off" state. The existing remember-OFF state itself is honored forever via the compat path, and the equivalent preference (always open at the storage root) is expressible as Specific = internal storage's root.

## 3. Files modified

| File | Change |
|---|---|
| `ui/OpeningModes.kt` | NEW — the pure opening-mode decision object (both sheets share it; the JVM battery's subject) |
| `ui/FilesPickerSheet.kt` | The menu's two-mode group + handlers; the open-resolution block (Specific walk with volume rooting + validated fallback, routed through `OpeningModes`); `firstLoadAfterBuild` (one volume probe per open); `prewarmFilesSheetCache(context)` warms the actual next-open target |
| `ui/MusicPickerSheet.kt` | The menu's two-mode group + handlers; `open()`'s Remember-mode scope write; the `pendingOpenScope` resolution applied on the first loaded frame (the exact `pendingFocusTrack` discipline), routed through `OpeningModes` |
| `AppPrewarm.kt` | Step re-sequencing (Files-critical first, the search-index walk last); passes the context for the target-aware prewarm |
| `settings/SettingsManager.kt` | The six per-sheet Pass-31 keys (three Files, three Music — no shared key) |
| `app/src/test/.../Pass31OpeningModesTest.kt` | NEW — 16-check decision-table battery |
| `app/src/test/.../Pass31PreferenceKeyIndependenceTest.kt` | NEW — the source-inspection key-independence pin |

**Not modified:** `app/build.gradle` (version stays 98/1.0.8), BottomSheet, the sort/search/selection/multi-select systems, thumbnails, FileOps, playback, the transfer stack, the web client, the updater, all other menus. The legacy toggle's stored state is read, never rewritten.

## 4. Verification

**[COMPILE]** full release compile clean (after one intermediate Kotlin type error — an elvis that widened a volume root to `Any` — caught by the compiler and fixed, not worked around). **[JVM]** the full suite (465 pre-existing checks + the 17 new ones = **482, all green**) — including the 16-check decision battery (Scenarios A–D, F, H at the decision level; Music defaults/remembering/specific/garbage-mode; mutual exclusivity) and the key-independence source pin. **[SRC]** the sheet-level flows traced line-by-line: the specific walk's volume-rooted fallback, the cancel-safe picker write, the remember/specific priority, the per-sheet key writes (no shared code path between the two sheets' preference writes).

**What could NOT be tested here:** no device or emulator exists in this sandbox — no actual first-open latency, no animation smoothness, no restart cycle, no SD-card insert/pull, no real folder-picker interaction, no thumbnail-heavy directory. The before/after performance evidence is the source-level operation accounting in §1 (2→1 storage probes per open; the actual opening target now prewarmed; the heaviest start-up walk no longer racing the open) — it is an analysis of executed operations, not a timing measurement. On-device verification of §11's performance checklist remains open.

## 5. Remaining limitations

- The per-open programmatic sheet build (a fresh `BottomSheet` + full view graph per open) is unchanged by design — the brief forbids the rewrite, and its cost is a one-time class-load/JIT on the very first open. If first-open latency is still perceptible on a device after this pass, that architecture is the next candidate.
- Music's Specific-directory resolution opens the folder's track view only when the folder is a live AUDIO folder in the library (MediaStore's grouping); a music-containing folder MediaStore has not indexed yet surfaces with the honest no-music fallback until the library refreshes. This is the same freshness model the Music sheet has always had.
- The legacy "toggle remembering off" affordance is superseded by the two-mode menu (see §2); the stored state is honored, and root-opening remains expressible as Specific = the storage root.
