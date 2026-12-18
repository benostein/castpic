// CastPic receiver: shows a photo and mirrors the phone's zoom/pan.
//
// Messages on NS (JSON):
//   {type:"load",  id, url, preload:[url...], dir}    show photo, reset to fit
//   {type:"chunk", id, i, n, dir, data:<base64>}      same, image sent in pieces over Cast
//   {type:"view",  id, scale, cx, cy}                 scale relative to fit; centre in image fractions
// dir: 1 = swiped to next photo, -1 = previous, 0 = jumped. Drives the transition direction.
// Replies: {type:"loaded", id} / {type:"error", id}
//
// Open index.html?debug in desktop Chrome to test without a Chromecast:
//   castpic.handle({type:"load", id:1, url:"https://picsum.photos/3000/2000"})
//   castpic.handle({type:"view", id:1, scale:3, cx:0.2, cy:0.3})
//   castpic.handle({type:"load", id:2, url:"https://picsum.photos/2000/3000", dir:1})
(() => {
  'use strict';

  const NS = 'urn:x-cast:com.castpic.view';
  const DEBUG = new URLSearchParams(location.search).has('debug') || typeof cast === 'undefined';
  const EASE = 0.35;          // fraction of the remaining zoom/pan distance covered per frame
  const SHOW_PROGRESS_MS = 400; // only show the loading line if a photo takes longer than this
  const TRANSITION_MS = 650;

  const layers = ['a', 'b'].map((id) => {
    const el = document.getElementById(id);
    return { el, img: el.querySelector('img'), blobUrl: null };
  });
  const splash = document.getElementById('splash');
  const progress = document.getElementById('progress');
  const progressBar = progress.querySelector('.bar');

  let front = 0;        // index of the visible layer
  let shownId = null;   // photo on screen
  let pendingId = null; // photo being loaded (equals shownId once loaded)
  const target = { s: 1, cx: 0.5, cy: 0.5 };
  const cur = { s: 1, cx: 0.5, cy: 0.5 };
  let preloads = [];
  let chunks = null;
  let progressTimer = null;
  let reply = (msg) => DEBUG && console.log('reply', msg);

  function resetView(v) {
    v.s = 1; v.cx = 0.5; v.cy = 0.5;
  }

  function handle(msg) {
    if (typeof msg === 'string') msg = JSON.parse(msg);
    switch (msg.type) {
      case 'load':
        chunks = null;
        load(msg.id, msg.url, false, msg.dir || 0);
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

  // ---- Loading indicator -------------------------------------------------

  function startProgress(determinate) {
    clearTimeout(progressTimer);
    progress.classList.toggle('indeterminate', !determinate);
    if (determinate) progressBar.style.transform = 'scaleX(0)';
    progressTimer = setTimeout(() => progress.classList.add('visible'), SHOW_PROGRESS_MS);
  }

  function setProgress(fraction) {
    progressBar.style.transform = `scaleX(${fraction})`;
  }

  function stopProgress() {
    clearTimeout(progressTimer);
    progress.classList.remove('visible');
  }

  // ---- Photo loading and transitions --------------------------------------

  function load(id, src, isBlob, dir) {
    pendingId = id;
    resetView(target);
    if (!isBlob) startProgress(false);
    const incoming = layers[1 - front];
    incoming.img.src = src;
    incoming.img.decode().then(() => {
      if (pendingId !== id) return;
      stopProgress();
      swapTo(incoming, dir);
      if (incoming.blobUrl) URL.revokeObjectURL(incoming.blobUrl);
      incoming.blobUrl = isBlob ? src : null;
      shownId = id;
      reply({ type: 'loaded', id });
    }, (err) => {
      if (pendingId !== id) return;
      console.warn('Failed to load', src, err);
      stopProgress();
      if (isBlob) URL.revokeObjectURL(src);
      reply({ type: 'error', id });
    });
  }

  // Swiping to the next photo slides it in from the right (like the phone), previous
  // from the left. Jumps (dir 0) settle in with a gentle zoom instead.
  function enterFrom(dir) {
    if (dir > 0) return 'translate3d(12vw, 0, 0)';
    if (dir < 0) return 'translate3d(-12vw, 0, 0)';
    return 'scale(1.04)';
  }

  function exitTo(dir) {
    if (dir > 0) return 'translate3d(-12vw, 0, 0) scale(0.98)';
    if (dir < 0) return 'translate3d(12vw, 0, 0) scale(0.98)';
    return 'scale(0.98)';
  }

  function swapTo(incoming, dir) {
    const outgoing = layers[front];
    front = layers.indexOf(incoming);

    // Snap straight to the target view for the new photo instead of easing from the old one.
    Object.assign(cur, target);
    layout(incoming.img, cur);

    // Place the incoming layer at its start position without animating, then release it.
    incoming.el.style.transition = 'none';
    incoming.el.style.transform = enterFrom(dir);
    incoming.el.style.opacity = '0';
    incoming.el.getBoundingClientRect(); // force the start state to apply
    incoming.el.style.transition = '';
    incoming.el.style.transform = 'none';
    incoming.el.style.opacity = '1';
    incoming.el.style.zIndex = '2';

    outgoing.el.style.transform = exitTo(dir);
    outgoing.el.style.opacity = '0';
    outgoing.el.style.zIndex = '1';

    splash.classList.add('hidden');

    // Free the old image once it's off screen.
    setTimeout(() => {
      if (layers[front] === outgoing) return;
      outgoing.img.removeAttribute('src');
      if (outgoing.blobUrl) URL.revokeObjectURL(outgoing.blobUrl);
      outgoing.blobUrl = null;
    }, TRANSITION_MS);
  }

  function preload(urls) {
    // Warm the browser cache; keep references so they aren't collected mid-flight.
    preloads = urls.map((u) => { const im = new Image(); im.src = u; return im; });
  }

  function onChunk(m) {
    if (!chunks || chunks.id !== m.id) {
      chunks = { id: m.id, n: m.n, dir: m.dir || 0, parts: new Array(m.n), got: 0 };
      pendingId = m.id;
      resetView(target);
      startProgress(true);
    }
    if (chunks.parts[m.i] === undefined) {
      chunks.parts[m.i] = m.data;
      chunks.got++;
    }
    setProgress(chunks.got / chunks.n);
    if (chunks.got === chunks.n) {
      const bytes = chunks.parts.map((b64) => {
        const bin = atob(b64);
        const arr = new Uint8Array(bin.length);
        for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
        return arr;
      });
      const url = URL.createObjectURL(new Blob(bytes, { type: 'image/jpeg' }));
      const { id, dir } = chunks;
      chunks = null;
      load(id, url, true, dir);
    }
  }

  // ---- Zoom/pan ------------------------------------------------------------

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
      layout(layers[front].img, cur);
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
