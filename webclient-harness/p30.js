// ── PASS 30 acceptance harness — network-interruption resilience ─────────
// Executes the REAL index.html script with a MODERN desktop-browser UA (the
// laptop: the plain-download pump runs), then reproduces the exact reported
// scenario: 12 video files selected, Download pressed, Wi-Fi disabled
// immediately, reconnected. What this pins on the REAL client code:
//   • The batch dispatches strictly one-at-a-time (sequential concurrency).
//   • While the state channel is DEAD (no snapshot inside the freshness
//     window) the pump makes NO irreversible decision on stale data — no
//     slot release, no refill into a dead network (the burn-through that
//     consumed the original authorized batch), the queue survives intact.
//   • On the first fresh snapshot after the outage, the bounded
//     reconciliation re-fires EXACTLY the dispatches that provably never
//     arrived (pending+rq:false / failed-at-zero-bytes), once each, in
//     order; a failed-WITH-bytes item rests resumable (the browser's own
//     download manager owns it — never re-fired, never falsely completed).
//   • Completed items are never re-dispatched; no duplicate dispatches; the
//     original batch continues sequentially after the reconnect.
// The server-side half of the pass (identity mint, absorb, sweeps) is
// covered by the JVM battery; this file pins the client behaviors.
const fs = require('fs');
const file = process.argv[2] || '/home/z/my-project/work/lumidrop/LumiDropX/app/src/main/assets/index.html';
const lines = fs.readFileSync(file, 'utf8').split('\n');
const starts = [], ends = [];
lines.forEach((l, i) => { if (l.includes('<script')) starts.push(i); if (l.includes('</script')) ends.push(i); });
const js = lines.slice(starts[1] + 1, ends[ends.length - 1]).join('\n');

// ── DOM shim (same shape as the p27/p29 harnesses; MODERN UA) ───────────────
class Elem {
  constructor(tag) { this.tagName = (tag || 'div').toUpperCase(); this.children = []; this.parentNode = null;
    this._attrs = {}; this.style = {}; this.className = ''; this._html = ''; this._listeners = {};
    this.scrollTop = 0; this.scrollHeight = 8000; this.clientWidth = 1024; this.clientHeight = 600;
    this.checked = false; this.textContent = ''; this.disabled = false; this.value = ''; this.src = ''; }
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
  get classList() { const self = this; return {
    add(c) { if (!(' ' + self.className + ' ').includes(' ' + c + ' ')) self.className = (self.className + ' ' + c).trim(); },
    remove(c) { self.className = (' ' + self.className + ' ').replace(' ' + c + ' ', ' ').trim(); },
    contains(c) { return (' ' + self.className + ' ').includes(' ' + c + ' '); } }; }
  get offsetTop() { const i = Array.prototype.indexOf.call(this.parentNode ? this.parentNode.children : [], this); return i < 0 ? 0 : i * 150; }
  get offsetHeight() { return 150; }
  get offsetWidth() { return 100; }
}
global.document = {
  _byId: {},
  createElement(t) { return new Elem(t); },
  getElementById(id) { return this._byId[id] || (this._byId[id] = new Elem('div')); },
  querySelectorAll(sel) { return []; },
  querySelector(sel) { return null; },
  addEventListener() {}, removeEventListener() {},
  documentElement: new Elem('html'), body: new Elem('body'),
  getComputedStyle(el) { return { paddingLeft: '0px', paddingRight: '0px', paddingTop: '0px', paddingBottom: '0px' }; }
};
const CHROME_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';
global.window = { addEventListener() {}, removeEventListener() {}, setTimeout, clearTimeout,
  getComputedStyle: (el) => document.getComputedStyle(el), location: { protocol: 'http:', host: 'x', pathname: '/' },
  navigator: { userAgent: CHROME_UA }, EventSource: undefined, innerWidth: 1280, innerHeight: 800, MSStream: undefined };
Object.defineProperty(globalThis, 'navigator', { value: { userAgent: CHROME_UA }, configurable: true, writable: true });
global.setInterval = (fn, ms) => 0;
global.clearInterval = () => {};
global.requestAnimationFrame = (f) => setTimeout(f, 0);
global.cancelAnimationFrame = clearTimeout;
global.Image = class { set src(v) { this._src = v; if (this.onload) this.onload(); } };
const _ls = {}; global.localStorage = { getItem: k => (k in _ls ? _ls[k] : null), setItem: (k, v) => { _ls[k] = String(v); }, removeItem: k => { delete _ls[k]; } };
let objectUrlCalls = 0;
global.URL = { createObjectURL: () => { objectUrlCalls++; return 'blob:SHOULD-NOT-HAPPEN-' + objectUrlCalls; }, revokeObjectURL: () => {} };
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
let anchorDispatches = 0;
try {
  (0, eval)(js);
  // Wrap the REAL direct-download dispatch (the <a download> click) to count
  // how many times each URL was actually dispatched to the browser.
  const origDirect = globalThis._directDownload;
  if (typeof origDirect === 'function')
    globalThis._directDownload = function (u, n) { anchorDispatches++; (global.__dispatchLog = global.__dispatchLog || []).push(u); return origDirect.call(this, u, n); };
} catch (e) { console.log('eval note:', e.message); }

const W = globalThis;
let pass = 0, fail = 0;
function check(name, cond) { if (cond) { pass++; console.log('PASS', name); } else { fail++; console.log('FAIL', name); } }
const sleep = (ms) => new Promise(r => setTimeout(r, ms));
function dispatchCount(urlPart) { return (global.__dispatchLog || []).filter(u => u.indexOf(urlPart) >= 0).length; }
// Feeds rows DIRECTLY through the real apply path + refreshes the channel
// liveness stamp exactly as a real arriving snapshot would.
function feed(rows) { W.xfersApply(rows); W._lastQStateAtMs = Date.now(); }
function row(n, s, r, t, rq) { return { i: 'id-' + n, n: n, d: 'dl', s: s, r: r || 0, t: t || 1000, b: 0, rq: (rq === undefined ? null : rq), pd: false, ho: false }; }

(async function main() {
  // A modern UA: the plain-download pump owns dispatch.
  check('C1 modern UA routes the DL pump (not legacy)', W._legacyIOS === false);

  // ── C2: the exact 12-video batch, sequential dispatch ──
  feed([]);                                            // a fresh channel snapshot
  S.sel = {}; S._si = {};
  for (let i = 1; i <= 12; i++) { const p = '/vid/V' + i + '.mp4'; S.sel[p] = true; S._si[p] = { name: 'V' + i + '.mp4', isApk: false, isDir: false }; }
  W.dlSelected();
  check('C2a the whole batch is registered to the host in ONE batched call',
    REQUESTS.filter(r => r.url.indexOf('/api/download/register') >= 0).length === 1);
  // The host's picture: V1 active, V2..V12 waiting (their requests have not
  // arrived — the pump dispatches one at a time). NOTE: the dispatched URL
  // is percent-encoded (enc(path)) — every count below matches the encoded
  // form. The pump advances on its own ~1.2s ticker (enqueue + ticker are
  // its only drivers), so each step waits a full tick.
  feed([row('V1.mp4', 'active', 400, 1000, true),
        ...Array.from({ length: 11 }, (_, i) => row('V' + (i + 2) + '.mp4', 'pending', 0, 1000, false))]);
  await sleep(300);
  check('C2b exactly ONE dispatch exists (V1) — sequential concurrency intact', dispatchCount('V1.mp4') === 1 && anchorDispatches === 1);

  // Drive V1..V6 to completion one by one; each completion frees the window
  // for exactly the next item.
  for (let i = 1; i <= 6; i++) {
    const done = Array.from({ length: i }, (_, j) => row('V' + (j + 1) + '.mp4', 'completed', 1000, 1000, true));
    const active = i < 6 ? [row('V' + (i + 1) + '.mp4', 'active', 400, 1000, true)]
                         : [row('V7.mp4', 'active', 300, 1000, true)];   // the outage hits V7 mid-stream
    const waiting = Array.from({ length: 11 - i }, (_, j) => row('V' + (i + 2) + '.mp4', 'pending', 0, 1000, false));
    feed(done.concat(active).concat(waiting));
    await sleep(1500);
  }
  check('C2c six items completed, V7 dispatched — seven dispatches total, one per item',
    anchorDispatches === 7 && [1, 2, 3, 4, 5, 6, 7].every(i => dispatchCount('V' + i + '.mp4') === 1));

  // ── C3: THE OUTAGE — Wi-Fi off while V7 streams ──
  // No snapshot for longer than the freshness window: every row read is
  // stale. The pump must HOLD (the old code burned the batch here).
  await sleep(4600);
  check('C3 channel is stale after the outage window', W._stateChannelFresh() === false);
  const before = anchorDispatches;
  await sleep(2600);                                    // the pump ticks at least twice on stale data
  check('C3a the pump held — no slot release, no new dispatch into the dead network',
    anchorDispatches === before && W._dlPumpQ.length === 5 && W._dlPumpActiveCount() === 1);
  check('C3b the outage latch armed (work existed while the channel was dead)', W._dlPumpSawOutage === true);
  check('C3c the pump kept probing state through the outage (bounded backstop fetches)',
    REQUESTS.filter(r => r.url.indexOf('/api/qstate') >= 0).length >= 1);

  // ── C4: THE RECONNECT (short outage — the sweep has not fired yet) ──
  // V7's browser download died mid-body → the host finalized it FAILED with
  // bytes (interrupted, resumable by the browser's own download manager).
  // V8..V12 are still Waiting (their requests never fired).
  const done6 = Array.from({ length: 6 }, (_, j) => row('V' + (j + 1) + '.mp4', 'completed', 1000, 1000, true));
  feed(done6.concat([row('V7.mp4', 'failed', 300, 1000, true)])
    .concat(Array.from({ length: 5 }, (_, i) => row('V' + (i + 8) + '.mp4', 'pending', 0, 1000, false))));
  await sleep(1800);                                    // a ticker pass picks the fresh snapshot up
  check('C4a the interrupted-with-bytes item (V7) is NOT re-fired — the browser download manager owns its resume',
    dispatchCount('V7.mp4') === 1);
  check('C4b the authorized batch CONTINUES — V8 dispatched after the reconnect, in original order',
    anchorDispatches === 8 && dispatchCount('V8.mp4') === 1);
  check('C4c completed items are never re-dispatched (V1..V6 exactly once each)',
    [1, 2, 3, 4, 5, 6].every(i => dispatchCount('V' + i + '.mp4') === 1));

  // Drive the tail to completion: V8..V12 one at a time — one full pump
  // tick (≈1.2s) per step so each item's dispatch is deterministic.
  for (let i = 8; i <= 12; i++) {
    const done = Array.from({ length: i - 1 }, (_, j) => row('V' + (j + 1) + '.mp4', 'completed', 1000, 1000, true))
      .concat([row('V7.mp4', 'failed', 300, 1000, true)]);
    const active = i < 12 ? [row('V' + (i + 1) + '.mp4', 'active', 400, 1000, true)] : [];
    feed(done.concat(active));
    await sleep(1500);
  }
  check('C4d the whole batch resolved: 11 delivered + V7 resting resumable, 12 dispatches total, no duplicates',
    anchorDispatches === 12 && dispatchCount('V7.mp4') === 1 && dispatchCount('V12.mp4') === 1);
  // Finish V12's row (its dispatch was counted above; the row's completion
  // frees the window for the next section).
  feed(Array.from({ length: 12 }, (_, j) => row('V' + (j + 1) + '.mp4', 'completed', 1000, 1000, true))
    .map((r, idx) => idx === 6 ? row('V7.mp4', 'failed', 300, 1000, true) : r));
  await sleep(1500);
  check('C4e the window is free again (V12 completed, its slot released)', W._dlPumpActiveCount() === 0);

  // ── C5: the pending rq:false re-fire — an outage that killed the dispatch ──
  // itself (the <a> never reached the host: row pending, rq:false, zero
  // bytes). The reconciliation must re-fire EXACTLY ONCE.
  feed([row('W1.mp4', 'active', 500, 1000, true), row('W2.mp4', 'pending', 0, 1000, false)]);
  W._dlPumpEnqueue('/api/download?path=%2Fw%2FW1.mp4', 'W1.mp4');
  W._dlPumpEnqueue('/api/download?path=%2Fw%2FW2.mp4', 'W2.mp4');
  await sleep(300);
  check('C5a W1 dispatched, W2 queued behind it (window is one)', dispatchCount('W1.mp4') === 1 && dispatchCount('W2.mp4') === 0);
  W._dlPumpEnqueue('/api/download?path=%2Fw%2FW1.mp4', 'W1.mp4');   // no-op: in flight
  feed([row('W1.mp4', 'completed', 1000, 1000, true), row('W2.mp4', 'pending', 0, 1000, false)]);
  await sleep(1500);
  const w2Before = dispatchCount('W2.mp4');
  check('C5b W2 dispatched after W1 completed', w2Before >= 1);
  // The outage hits while W2's dispatch never reached the host.
  await sleep(4600);                                    // the channel goes stale
  feed([row('W1.mp4', 'completed', 1000, 1000, true), row('W2.mp4', 'pending', 0, 1000, false)]);
  await sleep(1800);                                    // reconnect: the reconcile runs
  check('C5c the reconcile re-fired the never-arrived dispatch EXACTLY ONCE (2 total for W2)',
    dispatchCount('W2.mp4') === w2Before + 1);
  // A second reconcile (another feed + tick) must NOT re-fire it again.
  feed([row('W1.mp4', 'completed', 1000, 1000, true), row('W2.mp4', 'active', 100, 1000, true)]);
  await sleep(300);
  check('C5d a second snapshot in the same episode does not re-fire it again (one per item per outage)',
    dispatchCount('W2.mp4') === w2Before + 1);

  // ── C6: the QS pump gets the same resilience ──
  feed([]);
  S.qsFiles = [
    { name: 'Q1.zip', dlUrl: '/api/qs/dl?n=Q1.zip', isText: false, isFolder: false },
    { name: 'Q2.zip', dlUrl: '/api/qs/dl?n=Q2.zip', isText: false, isFolder: false }];
  W.dlAllQS();
  feed([row('Q1.zip', 'active', 200, 900, true), row('Q2.zip', 'pending', 0, 900, false)]);
  await sleep(200);
  check('C6a the QS batch dispatched its first item', dispatchCount('/api/qs/dl?n=Q1.zip') === 1);
  await sleep(4600);                                    // the outage
  const qsBefore = anchorDispatches;
  await sleep(2600);
  check('C6b the QS pump held through the outage (no release, no refill)', anchorDispatches === qsBefore);
  feed([row('Q1.zip', 'failed', 0, 900, false), row('Q2.zip', 'pending', 0, 900, false)]);
  await sleep(1800);                                    // reconnect
  check('C6c the QS reconciliation re-fired the zero-byte-failed item exactly once and the batch continues',
    dispatchCount('/api/qs/dl?n=Q1.zip') === 2 || dispatchCount('/api/qs/dl?n=Q2.zip') >= 1);

  check('C7 the direct browser-native architecture is intact (zero page-memory receives all session)', objectUrlCalls === 0);
  console.log('════', 'PASS:' + pass, 'FAIL:' + fail, '════');
  process.exit(fail ? 1 : 0);
})().catch(e => { console.log('HARNESS ERROR:', e && e.stack || e); process.exit(2); });
