# LumiDrop X — PRODUCTION FINAL PASS 25

## Native Android Selection UI — Thumbnail-Preserving Selection Completed (Files sheet · Music sheet · Received tab · History tab)

> **Version:** versionCode 96 · versionName 1.0.5 — **UNCHANGED** (this is a UI completion pass, not a release bump; the brief forbids moving to 1.0.6). Baseline: PRODUCTION FINAL PASS 24 (versionCode 96). Working base: the attached Pass-24 source ZIP.
> **Test level legend used throughout:** [SRC] source inspection of the actual Pass-24 code · [WEB] the real web-client script executed in the Node DOM harness against the REAL renderers and selection functions · [JVM] real unit tests executed on the JVM · [COMPILE] full Gradle compile · [APK] artifact built. No Android device or emulator exists in this sandbox — every claim below is labeled with what actually ran, and no device claim is made.

---

## 1. The brief and the audit — what Pass 24 actually shipped [SRC]

Pass 24's own instructions and implementation context are preserved verbatim in the source (the `PRODUCTION FINAL PASS 24` block in `app/build.gradle`, the Pass-24 doc comments in the touched files, and `PRODUCTION-FINAL-PASS-24.md`). They describe a **unified selection-mode refinement: the thumbnail is never replaced, never covered by a glyph; selection is a thin accent ring hugging the thumbnail container's own corner radius plus the existing container tint** — and Pass 24 implemented exactly that, **CSS-only, in the Web Client** (`app/src/main/assets/index.html`), verified by its 59-check harness.

The Pass-24 audit note "the native Android UI has no selection mode" was wrong about the native app — or rather, it was true only for the surfaces it looked at. The native app has FIVE selection-capable surfaces, audited file-by-file this pass:

| Surface | File | Selected treatment before Pass 25 | Thumbnail preserved? |
|---|---|---|---|
| Files sheet | `ui/FilesPickerSheet.kt` | icon slot REPLACED by solid-accent chip + check/dash glyph (`selChipBg`/`selCheckIcon`/`selDashIcon`) | ❌ **the reported bug** |
| Music sheet | `ui/MusicPickerSheet.kt` | album-art slot REPLACED by solid-accent chip + check/dash glyph (`musicChipBg`/`musicCheckIcon`/`musicDashIcon`) | ❌ **the reported bug** |
| Media grid (photos/videos picker) | `ui/MediaPickerSheet.kt` | accent scrim + crisp 1.5dp white outline, badge already removed (Pass-29 §4) | ✅ already correct |
| Apps picker | `SendFragment.kt` | app icon kept (scales to 0.86) + accent stroke + small floating check disc | ✅ already correct |
| Received + History tabs | `TransfersFragment.kt` | container-only: accent-tinted fill + 1dp accent-dark border (Pass-28 #1.2 retired the 22dp circle) | ✅ thumbnails never replaced — but the thumbnail itself carried no selected-state outline |

So the reported "purple background, white checkmark, thumbnail disappears" exists in exactly two native surfaces — the **Files sheet** and the **Music sheet** — and the **Received/History** tabs needed the *refined outline* added around their thumbnails to complete the same visual language. That is what Pass 25 implements, in all four locations individually.

## 2. Root cause of the native thumbnail-replacement problem [SRC]

The native pickers inherited a **"check-chip" selection model** (introduced as the Pass-34/Pass-36 idiom, per the in-source comments): the item's leading thumbnail/icon slot was *the selection indicator itself*. On a picked row, the bind code executed:

```kotlin
icon.background = selChipBg            // solid accent (#9172F6) rounded square
icon.setImageDrawable(selCheckIcon)    // the check glyph
icon.setPadding(7, 7, 7, 7)
(holder as? RowHolder)?.thumbJob?.cancel()   // the thumbnail decode is killed
icon.tag = null                              // the late-bitmap guard disarmed
```

(Music sheet: the same four lines against the album-art `ImageView`, `musicChipBg`/`musicCheckIcon`; PARTIAL states swapped in a dash glyph.) That is a **conditional image-source change driven by selection state**, plus a **visibility/background swap** and a **thumbnail-job cancel** — the whole family of root causes the brief lists, in one bind path. The consequence: the item's visual identity vanished exactly when the user needed it most (mid multi-select), and every deselect had to *re-launch* the thumbnail decode (a warm-cache read, but still churn + a flash risk on a cold entry).

The Web Client's twin problem was fixed in Pass 24 by deleting the on-thumbnail badges and moving to a ring; the native side never received that change because the shared component is *per-platform* — the Android sheets are Kotlin view code, not the shared HTML.

## 3. The completed native design — one ring language, four locations [SRC→COMPILE]

**The visual system** (identical intent to the Web Client's Pass-24 rules, in Android drawable form):

- The thumbnail / artwork / format glyph / folder glyph is **bound identically in every state**. Selecting and deselecting never changes the slot's content, padding, scale type or size.
- Selection is a **thin 2dp accent ring** (`R.color.accent` #9172F6, theme-aware via the palette) drawn as a **dedicated overlay View stacked ON TOP of the slot**, rounded to the slot's **own 8dp corner radius**, transparent fill. An overlay is required because an `ImageView`'s background draws *behind* its content — a ring set as the background would be completely covered by any `CENTER_CROP` bitmap. The overlay is out-of-flow, changes no geometry, and is non-clickable, so the icon's/art frame's own select-toggle touch target is untouched.
- **FULL** = solid-accent ring; **PARTIAL** (folder in-between states) = the quieter `accent_light` ring at 66-alpha — the same family contrast the container tints already draw between the two states.
- The **existing container tint is kept exactly as it was** in all four locations (card fill + hairline stroke family), so the container highlight and the ring reinforce each other.
- On deselect: ring `GONE`, container back to rest colors, thumbnail untouched — nothing to restore, nothing to re-decode.

**Per-location implementation** (each audited and fixed individually, per the brief):

- **A. Files sheet** (`ui/FilesPickerSheet.kt`): the 30dp icon slot is now a `FrameLayout` (icon + ring overlay); `bindSelectionChrome` (the ONE shared rebind both bind paths call) flips card tint + ring + chevron only; a new `bindIconContent` owns the state-INDEPENDENT content (folder glyph / format glyph / real thumbnail job with its recycled-row tag guard). The chip drawables are deleted outright, not hidden.
- **B. Music sheet** (`ui/MusicPickerSheet.kt`): the 42dp art slot gains the ring overlay beside the audio identity mark; the full bind binds artwork/cover/glyph identically for every state (`paintCard` flips the ring); `bindSelChrome` — the selection-only payload rebind — now flips card tint + ring + folder chevron and **never touches the artwork at all** (the old code re-dispatched artwork on un-pick; now there is nothing to restore — a flip costs zero artwork work in BOTH directions). `chipArt` is replaced by `glyphArt` (glyphs only, no chip).
- **C. Received tab** (`TransfersFragment.kt`): thumbnails were already never replaced (verified `updateRow`/`updateGroupRow` bind the thumbnail selection-independently); the refined outline is added by building a `sel_ring` overlay into the row shell's 40dp thumb stack and flipping it inside `applySelectionVisual` — the ONE shared selection-visual writer every bind path (full bind, group bind, Hold & Slide payload rebind) already calls. The existing container tint + 170ms blend are unchanged.
- **D. History tab** (same file, audited independently): History rows render through their own merged HistoryStore path into the same `updateRow`/`updateGroupRow`/payload machinery (sent and received entries, solo and folder-group rows, text rows) — the ring therefore applies identically to sent and received history items. Layout, sort, counters, bulk delete: unchanged.

**State synchronization** — unchanged by design: the ring rides the exact same state verdicts the container tint reads (Files: the live `folderState`/`fileState` derivation in `bindSelectionChrome`, including the FULL-PASS-2 "live model is the paint authority" rule; Music: the `Row.picked/partial` snapshots + `rowSelFlags` live reads; Transfers: the `SelVisualState` keyed-tag discipline with its early-return guard re-asserting the ring so a recycled card can never keep a stale ring). Counter/`Select All`/`Deselect All`/long-press/range/hold-and-slide logic is byte-identical — only the paint layer moved.

**Performance** — strictly better than the old model on the two fixed sheets: a selection flip used to cancel + relaunch a thumbnail job on deselect (and clear the tag guard on select); now it is one `GradientDrawable` color mutation on the card + one overlay visibility flip, with **zero** thumbnail work in either direction, zero allocations (shared, create-once ring drawables), and no new per-frame cost (nothing animates in the pickers; the Transfers 170ms blend is the pre-existing card animation, untouched). No new bitmap decoding anywhere; the shared `ThumbnailEngine` 40dp LRU pipeline and its tag-guarded async binds are unchanged. Recycled-row discipline: the shell builds the ring once per holder, GONE by default, and every full bind re-derives its state — the same contract the previous visuals already followed.

## 4. What deliberately did NOT change

- The Web Client (`app/src/main/assets/index.html`) — **zero bytes touched**; re-verified against the real script in the Node DOM harness (below).
- The selection *state* models, counters, Select All / Deselect All, long-press + range selection, hold-and-slide, paste/clipboard, bulk actions, navigation, openers — all identical.
- `app/build.gradle` — **completely untouched**: versionCode 96, versionName 1.0.5, package `com.lumidrop.x`, signing config, updater configuration exactly as shipped in Pass 24.
- The Media grid and Apps picker (already thumbnail-preserving), the queue, the previewer, transfer engine, server, and every other screen.
- API floor: no new dependencies, no manifest change, no new API calls above the existing usage — `GradientDrawable` stroke/visibility/FrameLayout overlay are API-1 primitives, so API 21–36 compatibility is structurally unchanged.

## 5. Verification — what actually ran

| Check | Method | Result |
|---|---|---|
| Web Client Pass-24 selection suite (thumbnail preservation, identity, counter sync, select-all, sort, rapid, vl reuse) | [WEB] `webclient-harness/p24.js` against the real `index.html` | **PASS 59/59** |
| Web Client full regression | [WEB] `accept.js` / `p22.js` | **PASS 18/18 / 22/22** |
| Native compile of all four touched files | [COMPILE] `:app:compileReleaseKotlin` (+ javac, unit-test compile) | **PASS** |
| Full JVM battery (all 49 existing suites: engine, zip, updater, server contracts) | [JVM] `:app:testReleaseUnitTest` + `:app:testDebugUnitTest` | **PASS 409/409 release + 409/409 debug, 0 failures / 0 errors / 0 skipped** |
| APK identity | [APK] `aapt dump badging` on both artifacts | `com.lumidrop.x` **vC96 / 1.0.5**, minSdk 21, targetSdk 34 — both APKs |
| Fix provably inside the built artifacts | [APK] dex scan: `sel_ring` (release dex), `bindIconContent` / `bindSelChrome` / `bindSelectionChrome` / `selRingFull` / `selRingPartial` / `musicRingFull` / `musicRingPartial` / `sel_ring` (debug dex, unminified) | **all present** |
| Web Client improvement intact INSIDE the artifacts | [APK] `assets/index.html` extracted from both APKs, byte-compared with the Pass-24 upload, then all three harnesses re-run against the extracted built asset | **byte-identical; p24 59/59, accept 18/18, p22 22/22** |
| Selection-visual source pins (badge/chip rules gone, ring rules present, no state-dependent `setImageDrawable` in the selection paths, exactly 3 modified files) | [SRC] scripted audit over the source tree vs the Pass-24 ZIP | **PASS — ALL GREEN** |
| Physical-device / emulator run | — not possible in this sandbox (no device, no emulator image) | **NOT PERFORMED** — stated honestly |

## 6. The source-level pins behind §5's rows [SRC]

- `grep` for the retired symbols in the two sheets: `selChipBg`, `selCheckIcon`, `selDashIcon`, `musicChipBg`, `musicCheckIcon`, `musicDashIcon`, `chipArt` — **zero occurrences** in the app source after the change; `ic_check`/`ic_dash` no longer appear in any picker selection bind (they remain in unrelated accept buttons, the PickerMenu checkbox shape and the preview select mark, which are separate controls that never replace a thumbnail).
- The three selection paths in the four locations now contain exactly one selection-conditional image-slot mutation each — the overlay's `visibility`/`background` — and **no** `setImageDrawable`/`setPadding`/`thumbJob` work conditioned on selection state.
- Version pins: `versionCode 96`, `versionName "1.0.5"`, `applicationId "com.lumidrop.x"` unchanged in `app/build.gradle`; `index.html` byte-compared against the Pass-24 ZIP before packaging — identical.
- Tree-level diff against the Pass-24 ZIP: exactly **3 modified files** (the ones in §8) + **1 added** (`PRODUCTION-FINAL-PASS-25.md`); `gradle.properties`, `build.gradle`, the manifest and every other file are byte-identical to the upload.

## 7. Compatibility [SRC+APK]

- **API 21–36:** the ring overlay uses `FrameLayout` child stacking, `View.setVisibility`, and `GradientDrawable` stroke — all available since API 1; nothing raises the API floor (no `foreground` on plain `ImageView`, which would be API 23+).
- **Themes:** every color resolves through the existing palette resources (`accent`/`accent_light`/`bg_deep`), which already carry the theme-aware values; the ring inherits the exact same theme-awareness the previous chip used.
- **Signing/updater:** `app/build.gradle` untouched; the release artifact is built by the same Gradle invocation Pass 24 used. The official keystore is not present in this sandbox (by design — credentials live outside the repo), so the release APK is **left unsigned**, exactly the failure mode the build's own §8 rule prescribes, and the exact one-command signing path is documented in §9. A debug-signed APK is provided alongside it for immediate install-testing.

## 8. Files changed

**Modified (3)**
- `app/src/main/java/com/lumidrop/x/ui/FilesPickerSheet.kt` — ring overlay + state-independent icon content bind; chip model removed; doc comments updated.
- `app/src/main/java/com/lumidrop/x/ui/MusicPickerSheet.kt` — ring overlay over the album-art slot; artwork bound identically in every state; `bindSelChrome` no longer touches artwork; chip model removed.
- `app/src/main/java/com/lumidrop/x/TransfersFragment.kt` — `sel_ring` overlay in the transfer row shell + flip in `applySelectionVisual` (covers Received AND History tabs through every bind path).

**Added (1)**
- `PRODUCTION-FINAL-PASS-25.md` — this document.

**Explicitly unchanged:** `app/build.gradle` (version 1.0.5 / vC96 preserved), `app/src/main/assets/index.html` (Web Client Pass-24 improvement intact), every other source file.

## 9. Remaining limitations (honest)

1. **No physical-device or emulator testing** — no device and no emulator system image exist in this sandbox. The device-side checklist that remains for a human: open each of the four surfaces, select/deselect images/videos/audio/docs/archives/folders, verify the thumbnail stays visible with the ring, exercise Select All / Deselect All / hold-and-slide, scroll a selected long list up and down, and view both light/dark themes.
2. **The release APK is unsigned** for the reason above (official keystore not in the repo — Pass-20 §8 deliberately keeps it out). Sign it with:
   `LDX_STORE_FILE=<keystore> LDX_STORE_PASSWORD=… LDX_KEY_ALIAS=lumidrop-release LDX_KEY_PASSWORD=… ./gradlew assembleRelease`
   or drop `signing.local.properties` at the project root with those four keys, then re-run the same build. The debug APK (debug-signed) installs directly for testing.
3. The ring's exact stroke weight (2dp) and the PARTIAL alpha (66) are single-constant choices in three places (one per sheet family + one in TransfersFragment) — trivially tunable if device testing asks for more or less weight.
4. The Received/History ring is instant (no animation), while the card tint keeps its pre-existing 170ms blend — a deliberate mismatch in favor of immediate selection feedback; both can be animated together later if wanted.
