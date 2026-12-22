// Slide layouts. Each scene gets the slide's config and returns the art behind the headline.
// Canvas is 540 x 960 (phone slides) or 1024 x 500 (feature graphic), in CSS px.
// Positions are absolute so devices can overlap and bleed off the edges.

(function () {
  const { phone, foldable, FOLD_DP, tv, receiver, gallery, viewer, video, castControls, castPicker, photo, icon } = window.UI;
  const S = window.STORE;

  const at = (css, html) => `<div class="abs" style="${css}">${html}</div>`;
  const bigChip = (c) => `<div class="chip big">${icon(c.icon, 24, S.theme.accent)}${c.text}</div>`;
  const chip = (c) => `<div class="chip">${icon(c.icon, 18, S.theme.accent)}${c.text}</div>`;
  const PHONE = 290; // phone width on a slide; big enough to read at store thumbnail size
  const glowing = (s) => ({ glow: photo(s.photo).src });

  window.SCENES = {
    // TV showing the photo; phone in front with that photo highlighted in the gallery.
    hero: (s) => [
      at('left:56px; top:262px', tv(receiver.photo(photo(s.photo)), { width: 600, ...glowing(s) })),
      at('left:30px; top:338px', phone(gallery({ onTv: s.photo, statusBar: s.statusBar }), { width: 272, cls: 'shadow-lg' })),
    ].join(''),

    // The same zoomed region on phone and TV, with fingertips pinching on the phone.
    zoom: (s) => [
      at('left:22px; top:250px', tv(receiver.photo(photo(s.photo), s.view), { width: 496 })),
      at('right:22px; top:452px', phone(viewer({
        photo: s.photo, view: s.view, chrome: false, statusBar: s.statusBar,
        pinch: [[110, 300], [300, 640]],
      }), { width: PHONE, cls: 'shadow-lg' })),
    ].join(''),

    // Video on the TV; phone turned sideways with the scrubber, as you'd hold it for a video.
    video: (s) => [
      at('right:-50px; top:300px', tv(receiver.video(photo(s.photo)), { width: 540, ...glowing(s) })),
      at('left:-14px; top:618px; transform:rotate(-4deg)', phone(video({
        photo: s.photo, position: s.position, duration: s.duration, chrome: false, statusBar: s.statusBar, landscape: true,
      }), { width: 246, landscape: true, cls: 'shadow-lg' })),
    ].join(''),

    // Two tilted phones: the grid, and the photo open.
    gallery: (s) => [
      at('left:16px; top:292px; transform:rotate(-6deg)', phone(gallery({ onTv: s.photo, statusBar: s.statusBar }), { width: PHONE, cls: 'shadow-lg' })),
      at('left:258px; top:334px; transform:rotate(5deg)', phone(viewer({ photo: s.photo, chrome: false, statusBar: s.statusBar }), { width: PHONE, cls: 'shadow-lg' })),
    ].join(''),

    // A video playing on the TV; the phone shows the cast controls over the video page.
    remote: (s) => [
      at('left:-60px; top:262px', tv(receiver.video(photo(s.photo)), { width: 520, ...glowing(s) })),
      at('right:30px; top:330px', phone(castControls({
        under: video({ photo: s.photo, chrome: false, statusBar: s.statusBar, position: '0:18', duration: '0:46', progress: 0.39 }),
        volume: s.volume,
      }), { width: 272, cls: 'shadow-lg' })),
    ].join(''),

    // One big tilted phone with the gallery, and chips for what the app doesn't do.
    plain: (s) => {
      const spots = ['left:22px; top:400px', 'right:22px; top:500px', 'left:30px; top:600px'];
      return [
        at('left:50%; top:300px; margin-left:-160px; transform:rotate(4deg)', phone(gallery({ onTv: s.photo, statusBar: s.statusBar }), { width: 320, cls: 'shadow-lg' })),
        ...(s.chips || []).map((c, i) => at(spots[i % spots.length], chip(c))),
      ].join('');
    },

    // Device picker, with chips from the slide's config.
    wifi: (s) => {
      const spots = ['left:20px; top:420px', 'right:20px; top:500px', 'left:28px; top:580px'];
      return [
        at('left:50%; top:282px; margin-left:-160px', phone(castPicker({ under: gallery({ statusBar: s.statusBar }) }), { width: 320, cls: 'shadow-lg' })),
        ...(s.chips || []).map((c, i) => at(spots[i % spots.length], chip(c))),
      ].join('');
    },

    // ---- Foldables (canvas 1024 x 1024, 1024 x 768 or 600 x 960) ----

    // 1:1. Like `hero`: TV showing the photo, unfolded foldable in front with the wider gallery grid.
    foldHero: (s) => [
      at('left:118px; top:318px', tv(receiver.photo(photo(s.photo)), { width: 860, ...glowing(s) })),
      at('left:46px; top:470px', foldable(gallery({ onTv: s.photo, statusBar: s.statusBar, dp: FOLD_DP.inner }), { width: 520, cls: 'shadow-lg' })),
    ].join(''),

    // 4:3. Like `zoom`: the same zoomed region on the TV and the unfolded screen, fingertips pinching.
    foldZoom: (s) => [
      at('left:34px; top:286px', tv(receiver.photo(photo(s.photo), s.view), { width: 580 })),
      at('right:40px; top:334px', foldable(viewer({
        photo: s.photo, view: s.view, chrome: false, statusBar: s.statusBar, dp: FOLD_DP.inner,
        pinch: [[250, 300], [540, 560]],
      }), { width: 430, cls: 'shadow-lg' })),
    ].join(''),

    // 10:16. Like `remote`, on the outer screen with the device folded shut.
    foldRemote: (s) => [
      at('left:-50px; top:276px', tv(receiver.video(photo(s.photo)), { width: 560, ...glowing(s) })),
      at('right:44px; top:340px', foldable(castControls({
        under: video({ photo: s.photo, chrome: false, statusBar: s.statusBar, position: '0:18', duration: '0:46', progress: 0.39, dp: FOLD_DP.outer }),
        volume: s.volume,
      }), { width: 262, folded: true, cls: 'shadow-lg' })),
    ].join(''),

    // 3:4. Like `plain`: one big tilted unfolded device with the gallery, and chips.
    foldPlain: (s) => {
      const spots = ['left:26px; top:420px', 'right:24px; top:560px', 'left:34px; top:700px'];
      return [
        at('left:50%; top:330px; margin-left:-290px; transform:rotate(4deg)', foldable(gallery({ onTv: s.photo, statusBar: s.statusBar, dp: FOLD_DP.inner }), { width: 580, cls: 'shadow-lg' })),
        ...(s.chips || []).map((c, i) => at(spots[i % spots.length], bigChip(c))),
      ].join('');
    },

    // 16:10, headline on the left. Like `video`: the video on the TV, the video page on the unfolded screen.
    foldVideo: (s) => [
      at('left:452px; top:74px', tv(receiver.video(photo(s.photo)), { width: 560, ...glowing(s) })),
      at('left:404px; top:232px; transform:rotate(-3deg)', foldable(video({
        photo: s.photo, position: s.position, duration: s.duration, chrome: false, statusBar: s.statusBar, dp: FOLD_DP.inner,
      }), { width: 330, cls: 'shadow-lg' })),
    ].join(''),

    // 4:3. Like `gallery`: the grid unfolded, and the photo open on the outer screen of a folded one.
    foldGallery: (s) => [
      at('left:70px; top:300px; transform:rotate(-5deg)', foldable(gallery({ onTv: s.photo, statusBar: s.statusBar, dp: FOLD_DP.inner }), { width: 520, cls: 'shadow-lg' })),
      at('right:90px; top:300px; transform:rotate(5deg)', foldable(viewer({ photo: s.photo, chrome: false, statusBar: s.statusBar, dp: FOLD_DP.outer }), { width: 230, folded: true, cls: 'shadow-lg' })),
    ].join(''),

    // 1:1. Like `wifi`: the device picker (centred, 640 dp wide) on the unfolded screen, with chips.
    foldWifi: (s) => {
      const spots = ['left:40px; top:470px', 'right:40px; top:600px', 'left:52px; top:730px'];
      return [
        at('left:50%; top:330px; margin-left:-310px', foldable(castPicker({ under: gallery({ statusBar: s.statusBar, dp: FOLD_DP.inner }) }), { width: 620, cls: 'shadow-lg' })),
        ...(s.chips || []).map((c, i) => at(spots[i % spots.length], bigChip(c))),
      ].join('');
    },

    // 1280 x 640 README banner and GitHub social preview: like the feature graphic, with room for a subline.
    banner: (s) => [
      at('left:690px; top:88px', tv(receiver.photo(photo(s.photo)), { width: 700, ...glowing(s) })),
      at('left:628px; top:196px', phone(gallery({ onTv: s.photo }), { width: 250, cls: 'shadow-lg' })),
    ].join(''),

    // One frame of the README zoom GIF, `t` from 0 to 1 across the loop. TV left, phone right.
    zoomLoop: (s, t) => {
      const { scale, cx, cy } = s.view;
      // Hold at fit, zoom in, hold, zoom out, hold. Returns 0 (fit) to 1 (zoomed) and the pinch direction.
      const phase = (u) => {
        const ease = (x) => (x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2);
        const clamp = (x) => Math.min(1, Math.max(0, x));
        if (u < 0.12) return { z: 0 };
        if (u < 0.48) return { z: ease(clamp((u - 0.12) / 0.36)), moving: 'out' };
        if (u < 0.68) return { z: 1 };
        if (u < 0.92) return { z: 1 - ease(clamp((u - 0.68) / 0.24)), moving: 'in' };
        return { z: 0 };
      };
      // Fingertips land just before each zoom and lift just after: 0 (gone) to 1 (pressed), and which way they move.
      const touchAt = (u) => {
        const pad = 0.05;
        const smooth = (x) => x * x * (3 - 2 * x);
        for (const [start, end, dir] of [[0.12, 0.48, 'out'], [0.68, 0.92, 'in']]) {
          if (u >= start - pad && u <= end + pad) return { a: smooth(Math.min(1, (u - start + pad) / pad, (end + pad - u) / pad)), dir };
        }
        return { a: 0 };
      };
      // Zoom evenly in log space, like the receiver does.
      const viewAt = (z) => ({ scale: Math.exp(Math.log(scale) * z), cx: 0.5 + (cx - 0.5) * z, cy: 0.5 + (cy - 0.5) * z });
      const now = phase(t);
      const tvLag = phase((t - 0.02 + 1) % 1); // ~100ms: the receiver eases towards the phone, so it trails slightly
      const touch = touchAt(t);
      const spread = 70 + 120 * now.z;
      const pinch = touch.a > 0 ? [[206 - spread * 0.6, 458 - spread], [206 + spread * 0.6, 458 + spread]] : null;
      return [
        at('left:30px; top:46px', tv(receiver.photo(photo(s.photo), viewAt(tvLag.z)), { width: 500 })),
        at('right:30px; top:17px', phone(viewer({ photo: s.photo, view: viewAt(now.z), chrome: false, pinch, pinchIn: touch.dir === 'in', pinchAlpha: touch.a }), { width: 170, cls: 'shadow-lg' })),
      ].join('');
    },

    // 1024 x 500: headline on the left, TV and phone on the right.
    feature: (s) => [
      at('left:548px; top:64px', tv(receiver.photo(photo(s.photo)), { width: 560, ...glowing(s) })),
      at('left:520px; top:150px', phone(gallery({ onTv: s.photo }), { width: 210, cls: 'shadow-lg' })),
    ].join(''),
  };
})();
