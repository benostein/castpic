// HTML mocks of the CastPic app and the TV receiver, plus phone and TV frames.
// Screens are laid out in dp at 412 x 915 (a typical phone), using the sizes in app/.../ui/*.kt,
// then scaled into the phone frame. Screens also take `dp: {w, h}` for other screen sizes (foldables):
// they reflow the way the Compose layouts do. If the app's UI changes, update the matching function here.

(function () {
  const S = window.STORE;
  const T = S.theme;

  // ---- Icons (paths from app/src/main/res/drawable and Material) ----------
  const PATHS = {
    cast: 'M21,3L3,3c-1.1,0 -2,0.9 -2,2v3h2L3,5h18v14h-7v2h7c1.1,0 2,-0.9 2,-2L23,5c0,-1.1 -0.9,-2 -2,-2zM1,18v3h3c0,-1.66 -1.34,-3 -3,-3zM1,14v2c2.76,0 5,2.24 5,5h2c0,-3.87 -3.13,-7 -7,-7zM1,10v2c4.97,0 9,4.03 9,9h2c0,-6.08 -4.93,-11 -11,-11z',
    castConnected: 'M1,18v3h3c0,-1.66 -1.34,-3 -3,-3zM1,14v2c2.76,0 5,2.24 5,5h2c0,-3.87 -3.13,-7 -7,-7zM19,7L5,7v1.63c3.96,1.28 7.09,4.41 8.37,8.37L19,17L19,7zM1,10v2c4.97,0 9,4.03 9,9h2c0,-6.08 -4.93,-11 -11,-11zM21,3L3,3c-1.1,0 -2,0.9 -2,2v3h2L3,5h18v14h-7v2h7c1.1,0 2,-0.9 2,-2L23,5c0,-1.1 -0.9,-2 -2,-2z',
    play: 'M8,5.14v13.72c0,0.79 0.87,1.27 1.54,0.84l10.78,-6.86c0.62,-0.39 0.62,-1.29 0,-1.69L9.54,4.3C8.87,3.87 8,4.35 8,5.14z',
    pause: 'M8,19c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2s-2,0.9 -2,2v10c0,1.1 0.9,2 2,2zM14,7v10c0,1.1 0.9,2 2,2s2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2s-2,0.9 -2,2z',
    volume: 'M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z',
    tv: 'M21,3H3c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h5v2h8v-2h5c1.1,0 1.99,-0.9 1.99,-2L23,5c0,-1.1 -0.9,-2 -2,-2zM21,17H3V5h18v12z',
    close: 'M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z',
    back: 'M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z',
    dropDown: 'M7 10l5 5 5-5z',
    wifi: 'M12 21l11.5-14.3C23.1 6.4 18.6 2.7 12 2.7S.9 6.4.5 6.7L12 21z',
    signal: 'M2 22h20V2z',
    lock: 'M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zM9 8V6c0-1.66 1.34-3 3-3s3 1.34 3 3v2H9z',
    check: 'M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z',
    share: 'M18,16.08c-0.76,0 -1.44,0.3 -1.96,0.77L8.91,12.7c0.05,-0.23 0.09,-0.46 0.09,-0.7s-0.04,-0.47 -0.09,-0.7l7.05,-4.11c0.54,0.5 1.25,0.81 2.04,0.81 1.66,0 3,-1.34 3,-3s-1.34,-3 -3,-3 -3,1.34 -3,3c0,0.24 0.04,0.47 0.09,0.7L8.04,9.81C7.5,9.31 6.79,9 6,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3c0.79,0 1.5,-0.31 2.04,-0.81l7.12,4.16c-0.05,0.21 -0.08,0.43 -0.08,0.65 0,1.61 1.31,2.92 2.92,2.92 1.61,0 2.92,-1.31 2.92,-2.92s-1.31,-2.92 -2.92,-2.92z',
    info: 'M11,7h2v2h-2zM11,11h2v6h-2zM12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,20c-4.41,0 -8,-3.59 -8,-8s3.59,-8 8,-8 8,3.59 8,8 -3.59,8 -8,8z',
    delete: 'M16,9v10H8V9h8m-1.5,-6h-5l-1,1H5v2h14V4h-3.5l-1,-1zM18,7H6v12c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7z',
  };
  const icon = (name, size, color = 'currentColor', style = '') =>
    `<svg viewBox="0 0 24 24" width="${size}" height="${size}" style="fill:${color};flex:none;${style}"><path d="${PATHS[name]}"/></svg>`;

  // ---- Photos -----------------------------------------------------------------

  // "v:fawn" -> {src, w, h, video:true}. Bare numbers are square thumbs in photos/grid/.
  function photo(ref) {
    const video = ref.startsWith('v:');
    const key = video ? ref.slice(2) : ref;
    const p = S.photos[key] || { src: `photos/grid/${key}.jpg`, w: 360, h: 360 };
    return { ...p, key, video };
  }

  // The receiver's layout(): zoom relative to fit, centre as image fractions, no empty space
  // past the edges. Same maths as receiver/receiver.js, so phone and TV match the real thing.
  function placed(p, W, H, view = { scale: 1, cx: 0.5, cy: 0.5 }) {
    const k = Math.min(W / p.w, H / p.h) * view.scale;
    const dw = p.w * k, dh = p.h * k;
    let x = W / 2 - view.cx * dw;
    let y = H / 2 - view.cy * dh;
    x = dw <= W ? (W - dw) / 2 : Math.min(0, Math.max(W - dw, x));
    y = dh <= H ? (H - dh) / 2 : Math.min(0, Math.max(H - dh, y));
    return `<img src="${p.src}" style="position:absolute;left:${x}px;top:${y}px;width:${dw}px;height:${dh}px;max-width:none">`;
  }

  // ---- Devices ----------------------------------------------------------------

  const DP_W = 412, DP_H = 915;
  const PHONE_DP = { w: DP_W, h: DP_H };
  // Foldable screens in dp, roughly a Galaxy Z Fold: near-square inner screen, tall narrow outer one.
  const FOLD_DP = { inner: { w: 792, h: 820 }, outer: { w: 368, h: 905 } };

  /** A phone of `width` canvas px showing `screen` (HTML laid out at 412 x 915 dp). */
  function phone(screen, { width = 240, cls = '', style = '', landscape = false } = {}) {
    // `width` is always the short side, so a landscape phone is the same size, just turned.
    const bezel = width * 0.028;
    const k = (width - 2 * bezel) / DP_W;
    const long = DP_H * k + 2 * bezel;
    const [w, h, dpW, dpH] = landscape ? [long, width, DP_H, DP_W] : [width, long, DP_W, DP_H];
    return `
      <div class="phone ${landscape ? 'landscape' : ''} ${cls}" style="width:${w}px;height:${h}px;padding:${bezel}px;border-radius:${width * 0.15}px;${style}">
        <div class="glass" style="border-radius:${width * 0.125}px">
          <div class="dp" style="width:${dpW}px;height:${dpH}px;transform:scale(${k})">${screen}</div>
        </div>
      </div>`;
  }

  /**
   * A foldable of `width` canvas px. Unfolded: the near-square inner screen, with the crease down the
   * middle and the hinge splitting the frame. Folded: the narrow outer screen, hinge side on the left.
   * `screen` is laid out at FOLD_DP.inner or FOLD_DP.outer; pass the same `dp` to the screen function.
   */
  function foldable(screen, { width = 480, folded = false, cls = '', style = '' } = {}) {
    const dp = folded ? FOLD_DP.outer : FOLD_DP.inner;
    if (folded) {
      // Plain body; the hinge side (left) has a slightly thicker frame and tighter corners, like the real thing.
      const bezel = width * 0.03;
      const hinge = bezel * 1.5;
      const k = (width - bezel - hinge) / dp.w;
      const h = dp.h * k + 2 * bezel;
      const r = width * 0.13;
      return `
        <div class="fold folded ${cls}" style="width:${width}px;height:${h}px;padding:${bezel}px ${bezel}px ${bezel}px ${hinge}px;border-radius:${r * 0.6}px ${r}px ${r}px ${r * 0.6}px;--hinge:${hinge}px;${style}">
          <div class="glass" style="border-radius:${r * 0.45}px ${r * 0.8}px ${r * 0.8}px ${r * 0.45}px">
            <div class="dp" style="width:${dp.w}px;height:${dp.h}px;transform:scale(${k})">${screen}</div>
          </div>
        </div>`;
    }
    const bezel = width * 0.024;
    const k = (width - 2 * bezel) / dp.w;
    const h = dp.h * k + 2 * bezel;
    return `
      <div class="fold unfolded ${cls}" style="width:${width}px;height:${h}px;padding:${bezel}px;border-radius:${width * 0.055}px;--bezel:${bezel}px;${style}">
        <div class="glass" style="border-radius:${width * 0.034}px">
          <div class="dp" style="width:${dp.w}px;height:${dp.h}px;transform:scale(${k})">${screen}</div>
          <div class="crease"></div>
        </div>
        <i class="hinge top"></i><i class="hinge bottom"></i><i class="cam"></i>
      </div>`;
  }

  /** A TV of `width` canvas px showing `content` (HTML laid out at 960 x 540). */
  function tv(content, { width = 480, cls = '', style = '', stand = true, glow = null } = {}) {
    const bezel = Math.max(3, width * 0.012);
    const k = (width - 2 * bezel) / 960;
    return `
      <div class="tv ${cls}" style="width:${width}px;${style}">
        ${glow ? `<div class="tv-glow" style="background-image:url(${glow})"></div>` : ''}
        <div class="tv-panel" style="padding:${bezel}px;border-radius:${bezel * 1.6}px">
          <div class="tv-screen" style="height:${540 * k}px">
            <div class="dp" style="width:960px;height:540px;transform:scale(${k})">${content}</div>
          </div>
        </div>
        ${stand ? `<div class="tv-feet"><i></i><i></i></div>` : ''}
      </div>`;
  }

  // ---- Receiver (what the TV shows) --------------------------------------------

  const receiver = {
    photo: (p, view) => `<div class="rx">${placed(p, 960, 540, view)}</div>`,
    video: (p) => `<div class="rx">${placed(p, 960, 540)}</div>`,
    splash: () => `
      <div class="rx rx-splash">
        <img src="../receiver/logo.svg" width="96" height="96">
        <div class="t">CastPic</div><div class="h">Open a photo or video on your phone</div>
      </div>`,
  };

  // ---- App screens (412 x 915 dp) ----------------------------------------------

  // Off by default: at store-thumbnail size the clock and icons are clutter.
  const statusBar = (show) => !show ? '' : `
    <div class="status overlay">
      <span>${S.clock}</span>
      <span class="status-icons">${icon('wifi', 15, '#fff')}${icon('signal', 14, '#fff')}<i class="battery"><b></b></i></span>
    </div>`;
  const navPill = () => `<div class="nav-pill"></div>`;

  function castBar(p, sub) {
    return `
      <div class="castbar">
        <div class="castbar-thumb">${p ? `<img src="${p.src}">` : icon('castConnected', 26, T.accent)}</div>
        <div class="castbar-text"><div class="t">${S.tvName}</div><div class="s">${sub}</div></div>
        <div class="castbar-btn">${icon('close', 24, '#fff')}</div>
      </div>`;
  }

  /** Gallery grid. `onTv` is the key of the photo being cast (gets the red outline). */
  function gallery({ onTv = null, scrollY = 0, statusBar: status = false, dp = PHONE_DP } = {}) {
    const cells = (items) => items.map((ref) => {
      const p = photo(ref);
      const tvd = p.key === onTv;
      return `
        <div class="cell">
          <img src="${p.src}">
          ${p.video ? `<span class="vbadge">${icon('play', 14, '#fff')}0:${String(10 + (p.key.length * 7) % 49).padStart(2, '0')}</span>` : ''}
          ${tvd ? `<span class="ontv-ring"></span><span class="ontv-dot">${icon('cast', 14, '#fff')}</span>` : ''}
        </div>`;
    }).join('');
    // GridCells.Adaptive(minSize = 88.dp) with 2dp gaps: as many columns as fit, so 4 on a phone.
    const cols = Math.floor((dp.w + 2) / (88 + 2));
    const body = S.gallery.map((g) => `<div class="month">${g.month}</div><div class="grid" style="grid-template-columns:repeat(${cols}, 1fr)">${cells(g.items)}</div>`).join('');
    const tvPhoto = onTv ? photo(onTv) : null;
    return `
      <div class="screen gallery">
        <div class="gallery-scroll" style="transform:translateY(${-scrollY}px)">${body}</div>
        <div class="topbar">${statusBar(status)}<div class="album">Photos ${icon('dropDown', 24, '#fff')}</div><div class="about">${icon('info', 24, '#fff')}</div></div>
        <div class="scroller"></div>
        ${onTv ? castBar(tvPhoto, tvPhoto.video ? 'Playing on TV' : 'Showing on TV') : `<div class="castfab">${icon('cast', 24, '#fff')}</div>`}
        ${navPill()}
      </div>`;
  }

  // Viewer top bar: back; share, info and delete in a pill (ViewerActions.kt); then Cast.
  const topButtons = (show) => !show ? '' :
    `<div class="chip-btn left">${icon('back', 24, '#fff')}</div>` +
    `<div class="chip-pill">${['share', 'info', 'delete'].map((n) => `<i>${icon(n, 22, '#fff')}</i>`).join('')}</div>` +
    `<div class="chip-btn right">${icon('castConnected', 24, '#fff')}</div>`;

  /**
   * Two fingertips with arrows: spreading apart, or with `inward` pinching together. `pinch` is [[x, y], [x, y]] in dp.
   * Not part of the app: it's there so a still image reads as "pinching".
   */
  function pinchMarks([[ax, ay], [bx, by]], inward = false, alpha = 1) {
    const angle = (Math.atan2(by - ay, bx - ax) * 180) / Math.PI + (inward ? 180 : 0);
    const arrow = `<svg viewBox="0 0 24 24" width="40" height="40"><path d="M6 12h11M12 6l6 6-6 6" fill="none" stroke="#fff" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/></svg>`;
    const touch = (x, y, deg) => `
      <div class="touch" style="left:${x}px;top:${y}px"><i style="transform:scale(${0.6 + 0.4 * alpha})"></i>
        <span class="touch-arrow" style="transform:rotate(${deg}deg) translateX(62px)">${arrow}</span></div>`;
    return `<div class="pinch" style="opacity:${alpha}">${touch(ax, ay, angle + 180)}${touch(bx, by, angle)}</div>`;
  }

  /** Full-screen photo viewer, optionally zoomed. */
  function viewer({ photo: ref, view, chrome = true, statusBar: status = false, pinch = null, pinchIn = false, pinchAlpha = 1, dp = PHONE_DP }) {
    const p = photo(ref);
    return `
      <div class="screen viewer">
        ${placed(p, dp.w, dp.h, view)}
        ${statusBar(status)}
        ${topButtons(chrome)}
        ${pinch ? pinchMarks(pinch, pinchIn, pinchAlpha) : ''}
        ${navPill()}
      </div>`;
  }

  /** Video page with its controls showing. `progress` is 0..1. */
  function video({ photo: ref, position = '0:42', duration = '1:27', progress = 0.48, playing = true, chrome = true, statusBar: status = false, landscape = false, dp = PHONE_DP }) {
    const p = photo(ref);
    return `
      <div class="screen viewer">
        ${landscape ? placed(p, dp.h, dp.w) : placed(p, dp.w, dp.h)}
        ${statusBar(status)}
        ${topButtons(chrome)}
        <div class="vplay">${icon(playing ? 'pause' : 'play', 36, '#fff')}</div>
        <div class="vcontrols">
          <span>${position}</span>
          <div class="slider" style="--p:${progress}"><i></i><b></b></div>
          <span>${duration}</span>
        </div>
        ${navPill()}
      </div>`;
  }

  const sheet = (under, inner) => `
    <div class="screen">${under}<div class="scrim"></div>
      <div class="sheet"><div class="handle"></div>${inner}${navPill()}</div>
    </div>`;

  /** "Casting to" sheet: TV volume and Stop casting, over another screen. */
  function castControls({ under, volume = 0.6 }) {
    return sheet(under, `
      <div class="row">${icon('castConnected', 28, T.accent)}
        <div class="sheet-text"><div class="t semi">${S.tvName}</div><div class="s">Casting</div></div></div>
      <div class="row vol">${icon('volume', 24, '#fff')}<div class="slider" style="--p:${volume}"><i></i><b></b></div></div>
      <div class="stop">Stop casting</div>`);
  }

  /** Device picker: "Cast to" with the TVs on this Wi-Fi. */
  function castPicker({ under }) {
    const devices = [{ name: S.tvName, type: 'tv' }, ...S.otherDevices];
    return sheet(under, `
      <div class="sheet-title">Cast to</div>
      ${devices.map((d) => `
        <div class="row device">${icon('tv', 24, '#fff')}
          <div class="sheet-text"><div class="t">${d.name}</div>${d.note ? `<div class="s">${d.note}</div>` : ''}</div></div>`).join('')}`);
  }

  window.UI = { icon, photo, placed, phone, foldable, FOLD_DP, tv, receiver, gallery, viewer, video, castControls, castPicker };
})();
