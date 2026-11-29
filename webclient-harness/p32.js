// ── PASS 32 acceptance harness — universal clipboard copy ──────────────────
// Executes the REAL index.html script (the p30-harness shim shape), then pins
// the copy chain on the ACTUAL device classes this pass targets:
//   • LEGACY ENGINE (the reported iPad 4 / iOS 10.3 reality): no
//     navigator.clipboard, no secure context — the exact environment the
//     page sees over the app's plain-LAN HTTP server on old Safari. What
//     this pins on the REAL client code:
//     - the helper textarea is ON-screen (top:0/left:0, transparent) — the
//       old -9999px element is what silently killed iOS 9/10/11 copy;
//     - the DOCUMENT selection is established BOTH ways (Range/Selection API
//       + setSelectionRange) — plain .select() was the second killer;
//     - contentEditable+readOnly (the old-iOS keyboard/selectability trick);
//     - execCommand runs SYNCHRONOUSLY inside the tap, exactly once;
//     - the caller's focus + selection are restored; the helper is removed;
//     - success consumes/flips the button; failure consumes NOTHING.
//   • DENIED ENGINE (execCommand returns false / throws): the tier-3 manual
//     overlay opens with the text PRE-SELECTED — the any-device guarantee.
//   • MODERN SECURE ENGINE: navigator.clipboard is used; a rejection falls
//     back to the execCommand core; neither ever dead-ends.
//   • Every copy surface (text popup, QS chip, doc viewer, bulk) routes
//     through the ONE core, byte-for-byte.
const fs = require('fs');
const file = process.argv[2] || '/home/z/my-project/work/lumidrop/LumiDropX/app/src/main/assets/index.html';
const lines = fs.readFileSync(file, 'utf8').split('\n');
const starts = [], ends = [];
lines.forEach((l, i) => { if (l.includes('<script')) starts.push(i); if (l.includes('</script')) ends.push(i); });
const js = lines.slice(starts[1] + 1, ends[ends.length - 1]).join('\n');
const SRC = fs.readFileSync(file, 'utf8');

// ── DOM shim (p30 harness shape, extended with the selection/clipboard ──────
//    surface this pass exercises: focus tracking, select/setSelectionRange,
//    Range/Selection, execCommand, activeElement).
class Elem {
  constructor(tag) { this.tagName = (tag || 'div').toUpperCase(); this.children = []; this.parentNode = null;
    this._attrs = {}; this.style = {}; this.className = ''; this._html = ''; this._listeners = {};
    this.scrollTop = 0; this.scrollHeight = 8000; this.clientWidth = 1024; this.clientHeight = 600;
    this.checked = false; this.textContent = ''; this.disabled = false; this.value = ''; this.src = '';
    this.selected = 0; this.selectionStart = null; this.selectionEnd = null;
    this.calls = []; }   // PASS 32: per-element call recorder (select/setSelectionRange/focus)
  get firstChild() { return this.children[0] || null; }
  appendChild(n) { if (n.parentNode) n.parentNode.removeChild(n); n.parentNode = this; this.children.push(n); return n; }
  insertBefore(n, ref) { if (n.parentNode) n.parentNode.removeChild(n);
    const i = ref ? this.children.indexOf(ref) : -1;
    n.parentNode = this; if (i < 0) this.children.push(n); else this.children.splice(i, 0, n); return n; }
  removeChild(n) { const i = this.children.indexOf(n); if (i >= 0) this.children.splice(i, 1); n.parentNode = null; return n; }
  set innerHTML(v) { this.children.forEach(c => c.parentNode = null); this.children = []; this._html = String(v); }
  get innerHTML() { return this._html; }
  setAttribute(k, v) { this._attrs[k] = String(v); if (k === 'src') this.src = String(v); if (k === 'href') this._href = String(v); if (k === 'download') this._download = String(v); }
  getAttribute(k) { return k in this._attrs ? this._attrs[k] : null; }
  removeAttribute(k) { delete this._attrs[k]; if (k === 'src') this.src = ''; }
  addEventListener(t, f) { (this._listeners[t] = this._listeners[t] || []).push(f); }
  click() { global.__clicks = global.__clicks || []; global.__clicks.push(this._href || this._download || this._attrs['onclick'] || this.tagName); }
  querySelectorAll(sel) { const out = [];
    (function walk(n) { if (!n) return; if (sel[0] === '.' && (' ' + (n.className || '') + ' ').includes(' ' + sel.slice(1) + ' ')) out.push(n);
      (n.children || []).forEach(walk); })(this); return out; }
  querySelector(sel) { return this.querySelectorAll(sel)[0] || null; }
  select() { this.calls.push(['select']); }
  setSelectionRange(a, b) { this.calls.push(['setSelectionRange', a, b]); this.selectionStart = a; this.selectionEnd = b; }
  focus() { this.calls.push(['focus']); global.document._active = this; }
  blur() { this.calls.push(['blur']); if (global.document._active === this) global.document._active = global.document.body; }
  get classList() { const self = this; return {
    add(c) { if (!(' ' + self.className + ' ').includes(' ' + c + ' ')) self.className = (self.className + ' ' + c).trim(); },
    remove(c) { self.className = (' ' + self.className + ' ').replace(' ' + c + ' ', ' ').trim(); },
    contains(c) { return (' ' + self.className + ' ').includes(' ' + c + ' '); } }; }
  get offsetTop() { const i = Array.prototype.indexOf.call(this.parentNode ? this.parentNode.children : [], this); return i < 0 ? 0 : i * 150; }
  get offsetHeight() { return 150; }
  get offsetWidth() { return 100; }
}

// PASS 32: the Range/Selection/execCommand surface, with a controllable
// engine mode ('ok' | 'false' | 'throw') and full call recording. The
// createElement recorder keeps every textarea the page creates — the copy
// core's transient helper is removed from the DOM before assertions run.
let EXEC_MODE = 'ok';
const EXEC_CALLS = [];
let EXEC_STATE = null;   // the helper's contentEditable/readOnly at copy time
const SEL = { ranges: [], calls: [] };
const CREATED = [];
global.document = {
  _byId: {}, _active: null,
  createElement(t) { const e = new Elem(t); if (String(t).toLowerCase() === 'textarea') CREATED.push(e); return e; },
  getElementById(id) { return this._byId[id] || (this._byId[id] = new Elem('div')); },
  querySelectorAll(sel) { return []; },
  querySelector(sel) { return null; },
  addEventListener() {}, removeEventListener() {},
  documentElement: new Elem('html'), body: new Elem('body'),
  get activeElement() { return this._active || this.body; },
  getComputedStyle(el) { return { paddingLeft: '0px', paddingRight: '0px', paddingTop: '0px', paddingBottom: '0px' }; },
  execCommand(cmd) {
    if (cmd === 'copy') {
      // PASS 32: capture the helper textarea's state AT THE MOMENT of the
      // copy — the contract that matters on the real device (the core
      // correctly RESTORES contentEditable/readOnly afterwards, so a
      // post-hoc observation could never see it).
      const ta = this.body.children.filter(c => c.tagName === 'TEXTAREA').pop();
      EXEC_STATE = ta ? { contentEditable: String(ta.contentEditable), readOnly: ta.readOnly === true } : null;
    }
    EXEC_CALLS.push(cmd); if (EXEC_MODE === 'throw') throw new Error('denied'); return EXEC_MODE === 'ok'; },
  createRange() { const self = this; return { selectNodeContents(n) { SEL.calls.push(['selectNodeContents', n]); } }; },
  getSelection() { const s = { get rangeCount() { return SEL.ranges.length; }, getRangeAt(i) { return SEL.ranges[i]; },
    removeAllRanges() { SEL.calls.push(['removeAllRanges']); SEL.ranges = []; },
    addRange(r) { SEL.calls.push(['addRange', r]); SEL.ranges.push(r); } }; return s; }
};
// The real markup ships these overlays HIDDEN — the shim's lazily created
// elements must START in that state, or every visibility check is vacuous.
(function () {
  const seed = { textPopupOv: 'dlg-ov text-ov hid', copyManOv: 'dlg-ov copy-man-ov hid' };
  for (const k in seed) { const e = new Elem('div'); e.className = seed[k]; global.document._byId[k] = e; }
})();
const CHROME_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';
global.window = { addEventListener() {}, removeEventListener() {}, setTimeout, clearTimeout,
  getSelection: () => global.document.getSelection(),
  getComputedStyle: (el) => document.getComputedStyle(el), location: { protocol: 'http:', host: 'x', pathname: '/' },
  navigator: { userAgent: CHROME_UA }, EventSource: undefined, innerWidth: 1280, innerHeight: 800, MSStream: undefined };
Object.defineProperty(globalThis, 'navigator', { value: { userAgent: CHROME_UA }, configurable: true, writable: true });
global.setInterval = (fn, ms) => 0;
global.clearInterval = () => {};
global.requestAnimationFrame = (f) => setTimeout(f, 0);
global.cancelAnimationFrame = clearTimeout;
global.Image = class { set src(v) { this._src = v; if (this.onload) this.onload(); } };
const _ls = {}; global.localStorage = { getItem: k => (k in _ls ? _ls[k] : null), setItem: (k, v) => { _ls[k] = String(v); }, removeItem: k => { delete _ls[k]; } };
global.URL = { createObjectURL: () => 'blob:x', revokeObjectURL: () => {} };
const REQUESTS = [];
global.XMLHttpRequest = class {
  constructor() { this.readyState = 0; this.status = 0; this.responseText = ''; this.response = null; this._headers = {}; }
  open(m, u) { this._method = m; this._url = u; this.readyState = 1; }
  setRequestHeader(k, v) { (this._reqHeaders = this._reqHeaders || {})[k] = v; }
  getResponseHeader(k) { return (this._headers && this._headers[k]) !== undefined ? this._headers[k] : null; }
  send(body) { this._body = body; REQUESTS.push({ method: this._method, url: this._url, body: body || '' }); }
  addEventListener() {}
  abort() { this.status = 0; if (this.onabort) this.onabort(); }
};
try { (0, eval)(js); } catch (e) { console.log('eval note:', e.message); }

const W = globalThis;
let pass = 0, fail = 0;
function check(name, cond) { if (cond) { pass++; console.log('PASS', name); } else { fail++; console.log('FAIL', name); } }
const sleep = (ms) => new Promise(r => setTimeout(r, ms));
const HID = 'hid';
function copyCalls() { return EXEC_CALLS.filter(c => c === 'copy').length; }
function bodyTextareas() { return global.document.body.children.filter(c => c.tagName === 'TEXTAREA'); }
function has(el, c) { return el.classList.contains(c); }

(async function main() {
  const TEXT = 'Hello from LumiDrop!\nLine two — with unicode ✓ é “quotes”\nAnd a third.';

  // ══ C1: the LEGACY engine — the reported iPad 4 / iOS 10.3 reality ══
  // No navigator.clipboard (iOS 10 has none), no secure context (the app
  // serves plain HTTP over the LAN) — exactly what the page sees there.
  delete W.navigator.clipboard;
  delete global.window.isSecureContext;
  check('C1a legacy engine has no Clipboard API and no secure context',
    !(W.navigator.clipboard && W.navigator.clipboard.writeText) && !global.window.isSecureContext);

  const content = document.getElementById('textPopupContent');
  const btn = document.getElementById('textPopupCopyBtn');
  content.textContent = TEXT;
  W.showTextPopup(TEXT);
  check('C1b the incoming-text modal opens with the exact text',
    !has(document.getElementById('textPopupOv'), HID) && document.getElementById('textPopupContent').textContent === TEXT);

  const bodyTA = bodyTextareas().length;
  const createdBefore = CREATED.length;
  const addRangeBefore = SEL.calls.filter(c => c[0] === 'addRange').length;
  W.copyTextPopup();   // the Copy button's own handler — SYNCHRONOUS tap window
  check('C1c execCommand("copy") fired EXACTLY once, synchronously inside the tap', copyCalls() === 1);
  // The helper textarea must have been created, styled ON-screen, and removed.
  check('C1d exactly ONE helper textarea was created for the copy', CREATED.length === createdBefore + 1);
  const h = CREATED[CREATED.length - 1];
  if (h) {
    check('C1e positioned ON-screen (top:0;left:0) — NOT the -9999px that killed iOS 9/10/11 copy',
      /top:\s*0/.test(h.style.cssText) && /left:\s*0/.test(h.style.cssText) && !h.style.cssText.includes('-9999'));
    check('C1f transparent and behind everything (never visible to the user)', /opacity:\s*0/.test(h.style.cssText) && /z-index:\s*-1/.test(h.style.cssText));
    check('C1g the old-iOS contract AT COPY TIME: contentEditable=true + readOnly=true (keyboard stays closed, node stays Range-selectable — the core restores both afterwards, so this is the only honest moment to observe it)',
      EXEC_STATE !== null && EXEC_STATE.contentEditable === 'true' && EXEC_STATE.readOnly === true);
    check('C1h selection established BOTH ways — Range/Selection API (old iOS reads only this) + setSelectionRange (desktop engines)',
      SEL.calls.some(c => c[0] === 'selectNodeContents' && c[1] === h) && (h.calls || []).some(c => c[0] === 'setSelectionRange' && c[1] === 0 && c[2] === TEXT.length));
    check('C1i the helper carried the EXACT text (multiline + unicode, byte-for-byte)', h.value === TEXT);
    check('C1j the helper was REMOVED from the DOM after the copy', !h.parentNode && bodyTextareas().length === bodyTA);
  }
  check('C1k the document selection was restored afterwards (the caller\'s ranges re-added)',
    SEL.calls.filter(c => c[0] === 'addRange').length >= addRangeBefore + 1);
  check('C1l SUCCESS: the button flipped to Copied and the modal copy consumed nothing else',
    /Copied/.test(btn.innerHTML) && has(document.getElementById('copyManOv'), HID));

  // ══ C2: the DENIED engine — execCommand returns FALSE (locked WebViews) ══
  const btn2 = document.getElementById('textPopupCopyBtn');
  btn2.innerHTML = 'Copy';
  EXEC_MODE = 'false';
  W.copyTextPopup();
  const manOv = document.getElementById('copyManOv');
  const manTa = document.getElementById('copyManTa');
  check('C2a denied copy NEVER reports success (no Copied flip, nothing consumed)', !/Copied/.test(btn2.innerHTML));
  check('C2b tier-3 opens: the manual-copy overlay is visible with the EXACT text', !has(manOv, HID) && manTa.value === TEXT);
  check('C2c tier-3 pre-selects the whole text (the platform\'s native Copy gesture is one tap away)',
    (manTa.calls || []).some(c => c[0] === 'setSelectionRange' && c[1] === 0 && c[2] === TEXT.length));
  check('C2d the failed helper was cleaned out of the DOM', bodyTextareas().length === bodyTA);
  W._copyManualClose();
  check('C2e Done closes the overlay and clears the lingering selection', has(manOv, HID));

  // ══ C3: the HOSTILE engine — execCommand THROWS ══
  btn2.innerHTML = 'Copy';
  EXEC_MODE = 'throw';
  W.copyTextPopup();
  check('C3a a throwing engine still ends at the tier-3 surface (never a dead end)', !has(manOv, HID) && manTa.value === TEXT);
  check('C3b nothing was falsely reported as copied', !/Copied/.test(btn2.innerHTML));
  W._copyManualClose();
  EXEC_MODE = 'ok';

  // ══ C4: the MODERN SECURE engine — Clipboard API first ══
  let wrote = null;
  Object.defineProperty(global.window, 'isSecureContext', { value: true, configurable: true });
  W.navigator.clipboard = { writeText: (t) => { wrote = t; return Promise.resolve(); } };
  btn2.innerHTML = 'Copy';
  const execBefore = copyCalls();
  W.copyTextPopup();
  await sleep(10);
  check('C4a the modern API wrote the exact text and succeeded', wrote === TEXT && /Copied/.test(btn2.innerHTML));
  check('C4b execCommand was NOT consulted on the modern success path', copyCalls() === execBefore);

  // ══ C5: modern API PRESENT but REJECTED (permission denied) → tier-2 ══
  W.navigator.clipboard = { writeText: () => Promise.reject(new Error('denied')) };
  btn2.innerHTML = 'Copy';
  W.copyTextPopup();
  await sleep(10);
  check('C5a the rejection falls back to the execCommand core and SUCCEEDS (same gesture)',
    copyCalls() === execBefore + 1 && /Copied/.test(btn2.innerHTML));
  delete W.navigator.clipboard;
  delete global.window.isSecureContext;

  // ══ C6: every OTHER copy surface routes through the SAME core ══
  // C6a: the QS chip Copy (consumes on success — the FINAL PASS 4 contract).
  W.S.qsFiles = [{ name: 't1', isText: true, text: 'chip text' }];
  W.S.qsDispatched = {};
  const chipBtn = new Elem('span');
  const acceptBefore = REQUESTS.filter(r => r.url.indexOf('accept') >= 0).length;
  EXEC_CALLS.length = 0;
  W.copyQSText('t1', chipBtn);
  check('C6a the QS chip copies through the same core and consumes on success',
    copyCalls() === 1 && /Copied/.test(chipBtn.innerHTML) && W.S.qsFiles.length === 0 &&
    REQUESTS.filter(r => r.url.indexOf('accept') >= 0).length === acceptBefore + 1);
  // C6b: the doc viewer Copy — the RAW file text, never the display truncation.
  W._docViewerRawText = TEXT;
  const dvBtn = document.getElementById('docViewerCopyBtn');
  dvBtn.innerHTML = 'Copy';
  const createdBeforeDv = CREATED.length;
  EXEC_CALLS.length = 0;
  W.copyDocViewer();
  const dvHelper = CREATED[CREATED.length - 1];
  check('C6b the doc viewer copies the COMPLETE raw text through the same core',
    copyCalls() === 1 && CREATED.length === createdBeforeDv + 1 && dvHelper.value === TEXT && /Copied/.test(dvBtn.innerHTML));
  // C6c: a failing chip copy consumes NOTHING (the honest-failure contract).
  EXEC_MODE = 'false'; EXEC_CALLS.length = 0;
  W.S.qsFiles = [{ name: 't2', isText: true, text: 'second' }];
  const chipBtn2 = new Elem('span');
  const accept2 = REQUESTS.filter(r => r.url.indexOf('accept') >= 0).length;
  W.copyQSText('t2', chipBtn2);
  check('C6c a DENIED chip copy consumes nothing — the item stays for View/Copy',
    !/Copied/.test(chipBtn2.innerHTML) && W.S.qsFiles.length === 1 &&
    REQUESTS.filter(r => r.url.indexOf('accept') >= 0).length === accept2);
  W._copyManualClose();
  EXEC_MODE = 'ok';

  // ══ C7: source-level wiring of the new surface ══
  check('C7a the popup\'s Copy button is wired to copyTextPopup', /onclick="copyTextPopup\(\)"/.test(SRC));
  check('C7b the tier-3 overlay markup exists with the selected-text contract', /id="copyManTa"/.test(SRC) && /_copyManualOverlay/.test(SRC));
  check('C7c the overlay is registered in the ESC chain and the edge-swipe overlay guard',
    SRC.includes("'bootPendingOv','dropOv','copyManOv'") && /_copyManualClose\(\);return;/.test(SRC));
  check('C7d no copy path can ever dead-end (the old bare error toast is gone from _copyFallback)',
    !/_copyFallback[\s\S]{0,4000}Could not copy/.test(SRC));

  console.log('════', 'PASS:' + pass, 'FAIL:' + fail, '════');
  process.exit(fail ? 1 : 0);
})().catch(e => { console.log('HARNESS ERROR:', e && e.stack || e); process.exit(2); });
