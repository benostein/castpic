// Slide layouts. Each scene gets the slide's config and returns the art behind the headline.
// Canvas is 540 x 960 (phone slides) or 1024 x 500 (feature graphic), in CSS px.
// Positions are absolute so devices can overlap and bleed off the edges.

(function () {
  const { phone, tv, receiver, gallery, viewer, video, castControls, castPicker, photo, icon } = window.UI;
  const S = window.STORE;

  const at = (css, html) => `<div class="abs" style="${css}">${html}</div>`;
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

    // 1024 x 500: headline on the left, TV and phone on the right.
    feature: (s) => [
      at('left:548px; top:64px', tv(receiver.photo(photo(s.photo)), { width: 560, ...glowing(s) })),
      at('left:520px; top:150px', phone(gallery({ onTv: s.photo }), { width: 210, cls: 'shadow-lg' })),
    ].join(''),
  };
})();
