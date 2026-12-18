// CastPic receiver: shows a photo and mirrors the phone's zoom/pan.
//
// Messages on NS (JSON):
//   {type:"load",  id, url, preload:[url...]}    show photo, reset to fit
//   {type:"chunk", id, i, n, data:<base64>}      same, image sent in pieces over Cast
//   {type:"view",  id, scale, cx, cy}            scale relative to fit; centre in image fractions
// Replies: {type:"loaded", id} / {type:"error", id}
//
// Open index.html?debug in desktop Chrome to test without a Chromecast:
//   castpic.handle({type:"load", id:1, url:"https://picsum.photos/3000/2000"})
//   castpic.handle({type:"view", id:1, scale:3, cx:0.2, cy:0.3})
(() => {
  'use strict';

  const NS = 'urn:x-cast:com.castpic.view';
  const DEBUG = new URLSearchParams(location.search).has('debug') || typeof cast === 'undefined';
  const EASE = 0.35; // fraction of the remaining distance covered per frame

  const layers = [document.getElementById('a'), document.getElementById('b')];
  const splash = document.getElementById('splash');
  const status = document.getElementById('status');

  let front = 0;        // index of the visible layer
  let shownId = null;   // photo on screen
  let pendingId = null; // photo being loaded (equals shownId once loaded)
  const target = { s: 1, cx: 0.5, cy: 0.5 };
  const cur = { s: 1, cx: 0.5, cy: 0.5 };
  const blobUrls = [null, null];
  let preloads = [];
  let chunks = null;
  let reply = (msg) => DEBUG && console.log('reply', msg);

  function resetView(v) {
    v.s = 1; v.cx = 0.5; v.cy = 0.5;
  }

  function handle(msg) {
    if (typeof msg === 'string') msg = JSON.parse(msg);
    switch (msg.type) {
      case 'load':
        chunks = null;
        load(msg.id, msg.url, false);
        preload(msg.preload || []);
        break;
      case 'chunk':
        onChunk(msg);
        break;
      case 'view':
        if (msg.id === pendingId) {
          target.s = Math.max(1, msg.scale);
          target.cx = msg.cx;
          target.cy = msg.cy;
        }
        break;
    }
  }

  function load(id, src, isBlob) {
    pendingId = id;
    resetView(target);
    const backIndex = 1 - front;
    const back = layers[backIndex];
    back.src = src;
    back.decode().then(() => {
      if (pendingId !== id) return;
      // Snap straight to the target for the new photo instead of easing from the old one.
      Object.assign(cur, target);
      layout(back, cur);
      back.classList.add('visible');
      layers[front].classList.remove('visible');
      const oldIndex = front;
      front = backIndex;
      shownId = id;
      splash.classList.add('hidden');
      status.textContent = '';
      // Free the old image once the crossfade is done.
      setTimeout(() => {
        if (front === oldIndex) return;
        if (blobUrls[oldIndex]) URL.revokeObjectURL(blobUrls[oldIndex]);
        blobUrls[oldIndex] = null;
        layers[oldIndex].removeAttribute('src');
      }, 400);
      blobUrls[backIndex] = isBlob ? src : null;
      reply({ type: 'loaded', id });
    }, (err) => {
      if (pendingId !== id) return;
      console.warn('Failed to load', src, err);
      if (isBlob) URL.revokeObjectURL(src);
      reply({ type: 'error', id });
    });
  }

  function preload(urls) {
    // Warm the browser cache; keep references so they aren't collected mid-flight.
    preloads = urls.map((u) => { const im = new Image(); im.src = u; return im; });
  }

  function onChunk(m) {
    if (!chunks || chunks.id !== m.id) {
      chunks = { id: m.id, n: m.n, parts: new Array(m.n), got: 0 };
      pendingId = m.id;
      resetView(target);
    }
    if (chunks.parts[m.i] === undefined) {
      chunks.parts[m.i] = m.data;
      chunks.got++;
    }
    status.textContent = chunks.got < chunks.n ? `Receiving ${Math.round(100 * chunks.got / chunks.n)}%` : '';
    if (chunks.got === chunks.n) {
      const bytes = chunks.parts.map((b64) => {
        const bin = atob(b64);
        const arr = new Uint8Array(bin.length);
        for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
        return arr;
      });
      const url = URL.createObjectURL(new Blob(bytes, { type: 'image/jpeg' }));
      const id = chunks.id;
      chunks = null;
      load(id, url, true);
    }
  }

  // Place the image so the phone's visible centre is at the screen centre,
  // at the same zoom relative to "fit", without showing empty space past the edges.
  function layout(img, v) {
    const W = window.innerWidth, H = window.innerHeight;
    const iw = img.naturalWidth, ih = img.naturalHeight;
    if (!iw || !ih) return;
    const k = Math.min(W / iw, H / ih) * v.s;
    const dw = iw * k, dh = ih * k;
    let x = W / 2 - v.cx * dw;
    let y = H / 2 - v.cy * dh;
    x = dw <= W ? (W - dw) / 2 : Math.min(0, Math.max(W - dw, x));
    y = dh <= H ? (H - dh) / 2 : Math.min(0, Math.max(H - dh, y));
    img.style.transform = `translate3d(${x}px, ${y}px, 0) scale(${k})`;
  }

  let lastApplied = '';
  function tick() {
    // Ease scale in log space so zooming feels even at every level.
    const ls = Math.log(cur.s) + (Math.log(target.s) - Math.log(cur.s)) * EASE;
    cur.s = Math.abs(ls - Math.log(target.s)) < 1e-4 ? target.s : Math.exp(ls);
    cur.cx += (target.cx - cur.cx) * EASE;
    cur.cy += (target.cy - cur.cy) * EASE;
    if (Math.abs(target.cx - cur.cx) < 1e-5) cur.cx = target.cx;
    if (Math.abs(target.cy - cur.cy) < 1e-5) cur.cy = target.cy;

    const key = `${shownId}:${cur.s}:${cur.cx}:${cur.cy}:${window.innerWidth}x${window.innerHeight}`;
    if (shownId !== null && key !== lastApplied && shownId === pendingId) {
      layout(layers[front], cur);
      lastApplied = key;
    }
    requestAnimationFrame(tick);
  }
  requestAnimationFrame(tick);

  window.castpic = { handle };

  if (DEBUG) {
    console.log('CastPic receiver in debug mode. Use castpic.handle({...}).');
    return;
  }

  const context = cast.framework.CastReceiverContext.getInstance();
  const options = new cast.framework.CastReceiverOptions();
  options.disableIdleTimeout = true;
  options.skipPlayersLoad = true;
  options.customNamespaces = { [NS]: cast.framework.system.MessageType.JSON };
  context.addCustomMessageListener(NS, (event) => {
    try {
      handle(event.data);
    } catch (e) {
      console.error('Bad message', event.data, e);
    }
  });
  // Broadcast replies to all connected senders.
  reply = (msg) => context.sendCustomMessage(NS, undefined, msg);
  context.start(options);
})();
