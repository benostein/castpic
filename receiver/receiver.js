// CastPic receiver: shows a photo and mirrors the phone's zoom/pan, or plays a video.
//
// Messages on NS (JSON):
//   {type:"load",  id, url, hiUrl, preload:[url...], dir}  show photo, reset to fit
//   {type:"chunk", id, i, n, dir, data:<base64>}           same, image sent in pieces over Cast
//   {type:"view",  id, scale, cx, cy, px, py}              scale relative to fit; centre in image fractions;
//                                                          pan position, 0 at the left/top edge to 1 at the right/bottom
//   {type:"video", id, url, poster, dir}                   play a video (poster shown while it buffers)
//   {type:"play" | "pause", id} / {type:"seek", id, t}     control the video; t in ms
//   {type:"hello"}                                         asks which video codecs the TV can decode
//   {type:"progress", id, p}                               phone is converting video id; p from 0 to 1, or -1 if it gave up
//   {type:"clear"}                                         nothing to show any more; back to the splash
// url is sized for a 1080p screen; hiUrl is full resolution, fetched only once zoomed in.
// dir: 1 = swiped to next item, -1 = previous, 0 = jumped. Drives the transition direction.
// Replies: {type:"loaded", id} / {type:"error", id}
//          {type:"status", id, t, d, playing}  video position/duration in ms, on changes and every second
//          {type:"caps", hevc, vp9, av1}       codecs beyond H.264 this device can decode
//
// Open index.html?debug in desktop Chrome to test without a Chromecast:
//   castpic.handle({type:"load", id:1, url:"https://picsum.photos/1920/1280", hiUrl:"https://picsum.photos/3840/2560"})
//   castpic.handle({type:"view", id:1, scale:3, cx:0.2, cy:0.3})
//   castpic.handle({type:"load", id:2, url:"https://picsum.photos/1280/1920", dir:1})
//   castpic.handle({type:"video", id:3, url:"https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/1080/Big_Buck_Bunny_1080_10s_1MB.mp4", dir:1})
//   castpic.handle({type:"seek", id:3, t:5000})
(() => {
  'use strict';

  const NS = 'urn:x-cast:com.castpic.view';
  const DEBUG = new URLSearchParams(location.search).has('debug') || typeof cast === 'undefined';
  const EASE_MS = 40;            // zoom/pan easing time constant; frame-rate independent
  const HI_RES_SCALE = 1.6;      // fetch the full-resolution image beyond this zoom
  const SHOW_PROGRESS_MS = 400;  // only show the loading line if a photo takes longer than this
  const TRANSITION_MS = 650;
  const STATUS_MS = 1000;        // how often a playing video reports its position

  const layers = ['a', 'b'].map((id) => ({ el: document.getElementById(id), img: null, blobUrl: null, freeTimer: 0 }));
  const splash = document.getElementById('splash');
  const progress = document.getElementById('progress');
  const progressBar = progress.querySelector('.bar');

  let front = 0;        // index of the visible layer
  let shownId = null;   // photo on screen
  let pendingId = null; // photo being loaded (equals shownId once loaded)
  let hiUrl = null;     // full-resolution URL for the shown photo, until fetched
  const target = { s: 1, cx: 0.5, cy: 0.5, px: 0.5, py: 0.5 };
  const cur = { ...target };
  let preloads = [];
  let chunks = null;
  let progressTimer = 0;
  let video = null;     // the playing <video>, if the item on screen is one
  let lastStatus = 0;
  let reply = (msg) => DEBUG && console.log('reply', msg);

  function resetView(v) {
    v.s = 1; v.cx = 0.5; v.cy = 0.5; v.px = 0.5; v.py = 0.5;
  }

  function handle(msg) {
    if (typeof msg === 'string') msg = JSON.parse(msg);
    switch (msg.type) {
      case 'load':
        chunks = null;
        load(msg.id, msg.url, { hiUrl: msg.hiUrl, preload: msg.preload || [], dir: msg.dir || 0 });
        break;
      case 'chunk':
        onChunk(msg);
        break;
      case 'video':
        chunks = null;
        loadVideo(msg.id, msg.url, { poster: msg.poster, dir: msg.dir || 0 });
        break;
      case 'play':
        if (video && msg.id === shownId) video.play().catch(() => sendStatus(video, msg.id));
        break;
      case 'pause':
        if (video && msg.id === shownId) video.pause();
        break;
      case 'seek':
        if (video && msg.id === shownId) video.currentTime = msg.t / 1000;
        break;
      case 'clear':
        clear();
        break;
      case 'hello':
        reply({ type: 'caps', ...videoCaps() });
        break;
      case 'progress':
        // The phone is converting this video into something the TV can decode.
        if (msg.id === pendingId && msg.p < 0) {
          stopProgress();
        } else if (msg.id === pendingId) {
          clearTimeout(progressTimer);
          progress.classList.remove('indeterminate');
          progress.classList.add('visible');
          setProgress(Math.max(0, Math.min(1, msg.p)));
        }
        break;
      case 'view':
        if (msg.id === pendingId) {
          target.s = Math.max(1, msg.scale);
          target.cx = msg.cx;
          target.cy = msg.cy;
          // Older apps only send the centre; layout falls back to it when these are null.
          target.px = msg.px ?? null;
          target.py = msg.py ?? null;
          maybeLoadHiRes();
          animate();
        }
        break;
    }
  }

  // Which video codecs beyond H.264 this device can decode. Older Chromecasts can't do HEVC,
  // which Pixel and many other phones record in, so the phone converts those first.
  function videoCaps() {
    const ctx = typeof cast !== 'undefined' && cast.framework && cast.framework.CastReceiverContext.getInstance();
    const can = (mime, codecs) => {
      try {
        if (ctx && ctx.canDisplayType) return ctx.canDisplayType(mime, codecs);
      } catch (e) { /* fall through to the browser's answer */ }
      return document.createElement('video').canPlayType(`${mime}; codecs="${codecs}"`) !== '';
    };
    return {
      hevc: can('video/mp4', 'hvc1.1.6.L120.90'),
      vp9: can('video/webm', 'vp9'),
      av1: can('video/mp4', 'av01.0.05M.08'),
    };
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
    // Stop the sliding animation too, or it keeps the compositor busy while invisible.
    setTimeout(() => { if (!progress.classList.contains('visible')) progress.classList.remove('indeterminate'); }, 300);
  }

  // ---- Photo loading and transitions --------------------------------------

  // Decode into a fresh <img> and only put it on screen once it's ready, so a layer that's
  // still visible (or fading out) never has its source swapped underneath it.
  function load(id, src, { hiUrl: hi = null, preload: next = [], dir = 0, isBlob = false } = {}) {
    pendingId = id;
    resetView(target);
    if (!isBlob) startProgress(false);
    const img = new Image();
    img.decoding = 'async';
    img.src = src;
    img.decode().then(() => {
      if (pendingId !== id) { if (isBlob) URL.revokeObjectURL(src); return; }
      stopProgress();
      swapTo(img, dir, isBlob ? src : null);
      shownId = id;
      hiUrl = hi;
      reply({ type: 'loaded', id });
      preload(next); // only once the photo you asked for is up
    }, (err) => {
      if (pendingId !== id) return;
      console.warn('Failed to load', src, err);
      stopProgress();
      if (isBlob) URL.revokeObjectURL(src);
      reply({ type: 'error', id });
    });
  }

  // Videos go on screen once their first frame is ready. They aren't zoomable: the phone
  // doesn't send views for them, and they're fitted by CSS rather than transformed.
  function loadVideo(id, src, { poster = null, dir = 0 } = {}) {
    pendingId = id;
    resetView(target);
    startProgress(false);
    const v = document.createElement('video');
    v.preload = 'auto';
    v.playsInline = true;
    if (poster) v.poster = poster;
    const ready = () => {
      v.removeEventListener('error', failed);
      if (pendingId !== id) { releaseMedia(v); return; }
      stopProgress();
      swapTo(v, dir, null);
      shownId = id;
      hiUrl = null;
      video = v;
      watch(v, id);
      reply({ type: 'loaded', id });
      v.play().catch((err) => { console.warn('Autoplay refused', err); sendStatus(v, id); });
    };
    const failed = () => {
      v.removeEventListener('loadeddata', ready);
      releaseMedia(v);
      if (pendingId !== id) return;
      console.warn('Failed to load video', src, v.error);
      stopProgress();
      reply({ type: 'error', id });
    };
    v.addEventListener('loadeddata', ready, { once: true });
    v.addEventListener('error', failed, { once: true });
    v.src = src;
  }

  // Report position to the phone on every change, and once a second while playing.
  function watch(v, id) {
    const now = () => sendStatus(v, id);
    ['play', 'pause', 'seeked', 'durationchange', 'ended'].forEach((e) => v.addEventListener(e, now));
    v.addEventListener('timeupdate', () => { if (performance.now() - lastStatus >= STATUS_MS) now(); });
    // Errors after the first frame (e.g. a network drop mid-play).
    v.addEventListener('error', () => { if (video === v) reply({ type: 'error', id }); });
  }

  function sendStatus(v, id) {
    if (video !== v) return;
    lastStatus = performance.now();
    const d = Number.isFinite(v.duration) ? Math.round(v.duration * 1000) : 0;
    reply({ type: 'status', id, t: Math.round(v.currentTime * 1000), d, playing: !v.paused && !v.ended });
  }

  // Stops a video and lets go of its decoder (the Chromecast only has so many).
  function releaseMedia(el) {
    if (!el || el.tagName !== 'VIDEO') return;
    el.pause();
    el.removeAttribute('src');
    el.removeAttribute('poster');
    el.load();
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

  function setLayerImage(layer, img, blobUrl) {
    clearTimeout(layer.freeTimer);
    if (layer.img !== img) releaseMedia(layer.img);
    if (layer.blobUrl && layer.blobUrl !== blobUrl) URL.revokeObjectURL(layer.blobUrl);
    layer.el.replaceChildren(img);
    layer.img = img;
    layer.blobUrl = blobUrl;
  }

  function swapTo(img, dir, blobUrl) {
    const incoming = layers[1 - front];
    const outgoing = layers[front];
    front = 1 - front;
    setLayerImage(incoming, img, blobUrl);
    if (img !== video) video = null;
    // An outgoing video falls silent at once rather than playing through the fade.
    if (outgoing.img && outgoing.img.tagName === 'VIDEO') outgoing.img.pause();

    // Snap straight to the target view for the new photo instead of easing from the old one.
    Object.assign(cur, target);
    layout(img, cur);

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
    freeWhenHidden(outgoing);

    hideSplash();
  }

  // Free a layer's image once it's off screen (cancelled if the layer is reused first).
  function freeWhenHidden(layer) {
    layer.freeTimer = setTimeout(() => {
      releaseMedia(layer.img);
      layer.el.replaceChildren();
      layer.img = null;
      if (layer.blobUrl) URL.revokeObjectURL(layer.blobUrl);
      layer.blobUrl = null;
    }, TRANSITION_MS);
  }

  // The phone stopped showing anything (e.g. a shared item was closed): fade out to the splash.
  function clear() {
    pendingId = null;
    shownId = null;
    hiUrl = null;
    chunks = null;
    stopProgress();
    if (video) video.pause();
    video = null;
    const layer = layers[front];
    layer.el.style.transform = exitTo(0);
    layer.el.style.opacity = '0';
    freeWhenHidden(layer);
    splash.style.display = '';
    splash.getBoundingClientRect(); // so the fade back in animates
    splash.classList.remove('hidden');
  }

  function hideSplash() {
    if (splash.classList.contains('hidden')) return;
    splash.classList.add('hidden');
    setTimeout(() => { if (splash.classList.contains('hidden')) splash.style.display = 'none'; }, 800);
  }

  // Swap in the full-resolution image once zoomed in enough to see the difference.
  function maybeLoadHiRes() {
    if (!hiUrl || target.s < HI_RES_SCALE || shownId !== pendingId) return;
    const id = shownId;
    const url = hiUrl;
    hiUrl = null;
    const img = new Image();
    img.decoding = 'async';
    img.src = url;
    img.decode().then(() => {
      const layer = layers[front];
      if (shownId !== id || !layer.img) return;
      setLayerImage(layer, img, null);
      layout(img, cur); // same view, as layout works in fractions of the image
    }, () => { /* keep the standard image */ });
  }

  function preload(urls) {
    // Warm the cache and decode ahead so the next swipe shows instantly.
    preloads = urls.map((u) => {
      const im = new Image();
      im.decoding = 'async';
      im.src = u;
      im.decode().catch(() => {});
      return im;
    });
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
      load(id, url, { dir, isBlob: true });
    }
  }

  // ---- Zoom/pan ------------------------------------------------------------

  // Place the image at the same zoom relative to "fit" and the same pan position as the phone,
  // without showing empty space past the edges. Pan position rather than centre, because the
  // TV shows a different amount of the photo than the phone: a portrait photo panned to its
  // bottom edge on the phone stays on its bottom edge here, instead of stopping short of it.
  function layout(img, v) {
    if (img.tagName !== 'IMG') return; // videos are fitted by CSS
    const W = window.innerWidth, H = window.innerHeight;
    const iw = img.naturalWidth, ih = img.naturalHeight;
    if (!iw || !ih) return;
    const k = Math.min(W / iw, H / ih) * v.s;
    const dw = iw * k, dh = ih * k;
    const x = place(W, dw, v.px, v.cx);
    const y = place(H, dh, v.py, v.cy);
    img.style.transform = `translate3d(${x}px, ${y}px, 0) scale(${k})`;
  }

  // Offset along one axis: centred if the image fits, else by pan position (or centre, clamped).
  function place(screen, size, pan, centre) {
    if (size <= screen) return (screen - size) / 2;
    if (pan != null) return (screen - size) * pan;
    return Math.min(0, Math.max(screen - size, screen / 2 - centre * size));
  }

  // The frame loop only runs while the view is moving; it stops once it settles.
  let running = false;
  let lastTime = 0;

  function animate() {
    if (running) return;
    running = true;
    lastTime = performance.now();
    requestAnimationFrame(tick);
  }

  function tick(now) {
    const dt = Math.min(100, Math.max(0, now - lastTime));
    lastTime = now;
    const a = 1 - Math.exp(-dt / EASE_MS);

    // Ease scale in log space so zooming feels even at every level.
    const ls = Math.log(cur.s) + (Math.log(target.s) - Math.log(cur.s)) * a;
    cur.s = Math.abs(ls - Math.log(target.s)) < 1e-4 ? target.s : Math.exp(ls);
    for (const k of ['cx', 'cy', 'px', 'py']) cur[k] = approach(cur[k], target[k], a);

    const img = layers[front].img;
    if (img && shownId === pendingId) layout(img, cur);

    if (['s', 'cx', 'cy', 'px', 'py'].every((k) => cur[k] === target[k])) {
      running = false;
      return;
    }
    requestAnimationFrame(tick);
  }

  // Eases a fraction towards its target, snapping once close. Null (no pan position) snaps at once.
  function approach(c, t, a) {
    if (c == null || t == null) return t;
    const n = c + (t - c) * a;
    return Math.abs(t - n) < 1e-5 ? t : n;
  }

  window.addEventListener('resize', () => {
    const img = layers[front].img;
    if (img) layout(img, cur);
  });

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
