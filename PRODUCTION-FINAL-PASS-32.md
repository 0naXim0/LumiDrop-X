# LumiDrop X — PRODUCTION PASS 32

## Universal Clipboard Copy (the iPad 4 / iOS 10 fix)

> **Version (UNCHANGED, as required):** versionCode 98 · versionName "1.0.8" · package `com.lumidrop.x` — verified on the built artifact with aapt. The signing identity is unchanged (the release keystore, alias `lumidrop-release`, certificate SHA-256 `1e397d74f91c4d5043d95fbfd0cb81600f721760fe3b5748f403ae611d66c95a` — the same key that signed every release since 1.0.7). This build's SHA-256: `5a486fd3bb57c68cddc350d158098a6df6318f23f71974e75347d8970ade7614`.
> **Test level legend:** [SRC] source inspection · [JS-HARNESS] the real client script executed in a simulated DOM · [JVM] the Android unit suite · [APK] artifact built + inspected. **No physical iPad exists in this sandbox — the fix is verified by executing the real client code under the exact environment an iPad 4 / iOS 10.3 presents to this page (no Clipboard API, no secure context, plain-LAN HTTP), not on the physical device.** Everything below states exactly what was and was not run.

---

## 1. The reported bug [SRC]

"Copying through the Copy button in the incoming text modal in the web side isn't working on iPad 4 / iOS 10."

**Reproduction root cause.** Every copy on the web side routes through one shared core (`_copyTextExact` → `_copyFallback`). The modern Clipboard API tier never engages on the reported setup for two independent reasons — iOS 10 Safari has no `navigator.clipboard` at all, and the app's web client is served over plain HTTP on the LAN (never a secure context) — so the copy always fell through to `_copyFallback`, and that function violated three documented rules of the old-WebKit contract:

1. **The helper textarea was parked at `top:-9999px; left:-9999px`.** iOS 9/10/11 Safari silently denies `execCommand('copy')` when the selected element is far off-screen. This is the single reason Copy did nothing on exactly those devices: the API call went through, the engine returned false, and the old code showed its "please select and copy manually" toast (or the user saw nothing happen).
2. **Plain `ta.select()` was the only selection setup.** Old iOS does not propagate a focused textarea's `.select()` into the *document* selection that `execCommand` reads; the Range/Selection API (`createRange` + `selectNodeContents` + `getSelection().addRange`) is what establishes it there, with `setSelectionRange` additionally covering the desktop engines.
3. **No keyboard-avoidance.** The old code focused a plain editable textarea, which on iOS pops the soft keyboard over the sheet during the tap. The old-iOS trick — `contentEditable=true` + `readOnly=true` for the duration of the copy — keeps the node Range-selectable without opening the keyboard.

(For the record: the app's CSS already permits selection on inputs/textareas globally, and the modal's text was always manually long-press-copyable — only the automatic button was broken.)

## 2. The fix — one hardened core, every copy surface [SRC]

`_copyFallback` was rebuilt (in place — same signature, same call sites, no API change):

- **The helper textarea is ON-screen**: fixed at `top:0; left:0`, fully transparent (`opacity:0`, `background:transparent`, `color:transparent`), `z-index:-1`, behind everything, with explicit `-webkit-user-select:text` so no present or future inherited `user-select:none` can reach it. On-screen but invisible — the pattern the battle-tested clipboard libraries use for iOS precisely because off-screen coordinates fail there.
- **The selection is established BOTH ways**: `focus()` + `select()`, then the Range/Selection API on the node (what old iOS actually reads), then `setSelectionRange(0, text.length)` (the desktop engines). Belt and suspenders by design.
- **`contentEditable=true` + `readOnly=true` for the duration of the copy**, both restored afterwards (the keyboard-avoidance contract).
- **Everything runs synchronously inside the tap's user-gesture window** — no timers, no promises ahead of the `execCommand('copy')` call (iOS only honors it inside a genuine gesture).
- **The caller's state is restored**: the helper is removed from the DOM, the page's previous selection ranges are re-added, the previous focus is restored, and the helper's `contentEditable`/`readOnly` are reset. A copy action no longer destroys the page's own selection.
- **The result contract is unchanged and still honest**: `onDone` (the "✓ Copied" flip, the item consumption) runs only on a true result — the FINAL PASS 4 "never consume on a failed copy" guarantee, re-pinned by the harness.

**Tier 3 — the any-device guarantee.** When BOTH programmatic paths are denied (an engine that refuses `execCommand` even inside a genuine gesture — locked-down WebViews, kiosk browsers), the old code showed a bare error toast. Now a small dedicated overlay ("Copy manually") opens with the text in a readonly field, **fully pre-selected**, so the platform's own native copy affordance is always one gesture away: long-press → Copy on iPhone/iPad (selection handles already active), Ctrl/⌘+C on desktop. The surface deliberately uses plain fixed positioning with no transforms — old WebKit selects text erratically inside transformed containers (the same discipline the text popup and doc viewer already follow) — and it sits above the text popup (z-index 10100) because it opens on top of the very popup whose Copy was denied. It is registered in the ESC-close chain and the edge-swipe overlay guard, and its "Done" button closes it and clears the lingering selection. No modern device ever sees it.

**Surfaces covered (they all share the one core, by design):** the incoming-text modal's Copy button (`copyTextPopup`), the Quick Share text chip's Copy (`copyQSText`), the document viewer's Copy (`copyDocViewer`), and the combined-texts bulk copy (`dlAllQS`). The modern-secure path (Clipboard API first) is preserved exactly as before; a permission rejection there still falls back to the hardened execCommand core.

## 3. Verification

- **[JS-HARNESS] `webclient-harness/p32.js` — 29/29 green**, executing the REAL page script in a DOM shim, under the exact environment classes this pass targets:
  - **C1 — the legacy engine (the iPad 4 / iOS 10.3 reality: no `navigator.clipboard`, no secure context):** execCommand fires exactly once, synchronously inside the tap; exactly one helper textarea; positioned on-screen (`top:0/left:0`, NOT `-9999px`), transparent, behind everything; `contentEditable=true` + `readOnly=true` **at copy time** (observed at the moment of `execCommand`, since the core correctly restores both afterwards); the document selection established via the Range/Selection API AND `setSelectionRange`; the exact multiline/Unicode text carried byte-for-byte; the helper removed and the caller's selection restored after; the button flips to "✓ Copied" and the tier-3 overlay stays closed.
  - **C2 — the denied engine (`execCommand` returns false):** nothing falsely reported as copied; tier-3 opens with the exact text pre-selected; the failed helper cleaned out; Done closes it and clears the selection.
  - **C3 — the hostile engine (`execCommand` throws):** still ends at the tier-3 surface — no dead end, no crash.
  - **C4/C5 — the modern secure engine:** the Clipboard API writes the exact text (execCommand not consulted); a rejection falls back to the execCommand core and succeeds.
  - **C6 — every surface:** the QS chip consumes on success and consumes NOTHING on denial; the doc viewer copies the complete raw text (never the display truncation); each through the same core.
  - **C7 — wiring:** the modal button is wired to `copyTextPopup`; the overlay is registered in the ESC chain and the edge-swipe guard; no copy path can dead-end.
  - Two harness-only artifacts were fixed during development (a stale variable shadow and shim elements whose initial `hid` state didn't match the real markup — which made two checks fail/pass vacuously); the final run is fully green against the corrected shim.
- **[JS-HARNESS] Regression: all six prior web harnesses green on the changed file — p22 (22), p24 (59), p27 (20), p28 (10), p29 (14), p30 (21).**
- **[JVM] 482/482 green** (the Android side is untouched this pass; the suite re-ran clean on the release tree).
- **[APK] Signed release built and inspected:** version 98 / 1.0.8 / `com.lumidrop.x` unchanged; the certificate digest above verified with apksigner; the fixed copy core and tier-3 code confirmed inside the APK's bundled web client; the only remaining `-9999px` occurrence is this document's own explanatory comment, not code.

**What could NOT be tested here:** no physical iPad 4 / iOS 10.3 device exists in this sandbox. The fix is validated against the *documented behavior of that platform's engine class* via the simulated-environment harness above — which is exactly how the three bugs were found (by reading the code against the old-WebKit contract), not by guesswork. On-device confirmation of the tap-Copy on the physical iPad remains open; the tier-3 surface exists precisely so that even an unforeseen engine quirk cannot produce a copy dead end.

## 4. Files modified

| File | Change |
|---|---|
| `app/src/main/assets/index.html` | `_copyFallback` rebuilt (the old-WebKit contract: on-screen helper, dual selection, keyboard avoidance, state restore); new tier-3 `_copyManualOverlay`/`_copyManualClose` + overlay markup + CSS; ESC-chain and edge-swipe-guard registration |
| `webclient-harness/p32.js` | NEW — the 29-check acceptance harness (real script, simulated legacy/denied/hostile/modern engines) |

**Not modified:** `_copyTextExact`'s tiering, any consumer's contract (`copyTextPopup`, `copyQSText`, `copyDocViewer`, `dlAllQS`), the text modal's markup and behavior, any Android/native code, `app/build.gradle` (version stays 98 / 1.0.8), the signing configuration.

## 5. Remaining limitations

- On a hypothetical engine that also denies long-press selection of readonly fields, tier-3 degrades to displaying the text (still readable — never a crash, never a false "Copied"). No such engine class is known among this app's supported platforms.
- The Clipboard API tier engages only in secure contexts (localhost / HTTPS), which the app's plain-LAN HTTP serving model does not provide — by design; the execCommand core is the workhorse everywhere LumiDrop actually runs, and it is the tier this pass hardened.
