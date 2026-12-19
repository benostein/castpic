// CastPic Play Store images. Copy, colours, photos and slide order all live here.
// Edit, then `npm run preview` to look, `npm run render` to export. See README.md.

window.STORE = {
  // Brand tokens, mirrored from app/.../ui/Theme.kt. Used by the page backgrounds and the app mocks.
  theme: {
    accent: '#ED1849',
    pink: '#F68BA4',
    ink: '#1A0A10',
    cream: '#FBF3EE',
    blush: '#FBE0E5',
  },

  // Slide backgrounds. `bg` is any CSS background; `text`, `sub` and `em` colour the headline,
  // subline and *emphasised* words.
  looks: {
    night: {
      bg: 'radial-gradient(120% 70% at 50% 62%, #3A0B1B 0%, #22080F 60%, #19070C 100%)',
      text: '#FFFFFF', sub: 'rgba(255,255,255,0.72)', em: '#F68BA4',
    },
    cream: { bg: '#FBF3EE', text: '#1A0A10', sub: 'rgba(26,10,16,0.66)', em: '#ED1849' },
    blush: { bg: 'linear-gradient(180deg, #FCE4E9 0%, #FAD8DF 100%)', text: '#1A0A10', sub: 'rgba(26,10,16,0.66)', em: '#ED1849' },
    red: {
      bg: 'radial-gradient(110% 60% at 50% 75%, #F42D5C 0%, #ED1849 50%, #DD1342 100%)',
      text: '#FFFFFF', sub: 'rgba(255,255,255,0.85)', em: '#1A0A10',
    },
  },

  // Names shown inside the mock app.
  tvName: 'Living Room TV',
  otherDevices: [
    { name: 'Bedroom TV', type: 'tv', note: '' },
    { name: 'Kitchen display', type: 'tv', note: '' },
  ],
  clock: '9:30',

  // Photos used in the mocks (Unsplash licence, see photos/CREDITS.csv). Swap for your own.
  // w/h are the file's pixel size: the zoom maths needs the aspect ratio.
  // Anything shown full-screen on a TV is 16:9, so the TV has no black bars.
  photos: {
    canoe: { src: 'photos/1011-w.jpg', w: 2400, h: 1350 },
    village: { src: 'photos/397-w.jpg', w: 2400, h: 1350 },
    fawn: { src: 'photos/1003-w.jpg', w: 1181, h: 664 },
    pugVideo: { src: 'photos/1025-w.jpg', w: 2400, h: 1350 },
    castle: { src: 'photos/castle-hi.jpg', w: 3600, h: 2402 }, // full res: the zoom slide goes in close
    castleWide: { src: 'photos/castle-w.jpg', w: 3600, h: 2025 }, // 16:9 crop for the README GIF, so the TV has no bars at fit
    pug: { src: 'photos/1025-p.jpg', w: 1600, h: 2400 },
    stag: { src: 'photos/943-p.jpg', w: 1600, h: 2400 },
  },

  // Gallery grid, in order. Big photos by key, otherwise an id from photos/grid/.
  // Prefix with "v:" to show a video badge, e.g. "v:fawn".
  gallery: [
    { month: 'December 2026', items: ['canoe', 'v:fawn', 'village', 'stag', 'pug', '1043', '237', '29', '1036', 'v:1062', '360', '683'] },
    { month: 'November 2026', items: ['castle', '1080', '937', '1016', '652', 'v:951', '1069', '64', '718', '1018', '433', '978', '274', '1084', '883', '488'] },
  ],

  // Phone screenshots, in store order. `look` picks a background above.
  // Wrap words in *asterisks* to colour them; \n forces a line break.
  // `scene` picks a layout from scenes.js; everything else is passed to it.
  // `statusBar: true` shows the phone's clock and icons (off by default: it's clutter at this size).
  slides: [
    {
      id: '01-big-screen',
      look: 'night',
      title: 'Your photos,\n*on the big screen*',
      sub: 'Cast your gallery to Chromecast and Google TV.',
      scene: 'hero',
      photo: 'canoe',
      statusBar: true,
    },
    {
      id: '02-zoom',
      look: 'cream',
      title: 'Zoom in and\n*the TV zooms too*',
      sub: 'Everyone sees the same part of the photo.',
      scene: 'zoom',
      photo: 'castle',
      view: { scale: 5, cx: 0.41, cy: 0.55 },
    },
    {
      id: '03-no-ads',
      look: 'red',
      title: '*No ads* and\nnothing to unlock',
      sub: 'Every feature works from the first tap.',
      scene: 'plain',
      photo: 'canoe',
      chips: [
        { icon: 'check', text: 'No ads' },
        { icon: 'check', text: 'No subscriptions' },
        { icon: 'check', text: 'No sign-up' },
      ],
    },
    {
      id: '04-video',
      look: 'blush',
      title: 'Play videos\n*on the TV*',
      sub: 'Pause and skip ahead from your phone.',
      scene: 'video',
      photo: 'fawn',
      position: '0:42',
      duration: '1:27',
    },
    {
      id: '05-remote',
      look: 'night',
      title: 'Your phone is\n*the remote*',
      sub: 'Pause or turn the volume up from your phone.',
      scene: 'remote',
      photo: 'pugVideo',
      volume: 0.62,
    },
    {
      id: '06-gallery',
      look: 'red',
      title: 'Your whole gallery,\n*ready to cast*',
      sub: 'Swipe and the TV shows the next one.',
      scene: 'gallery',
      photo: 'stag',
    },
    {
      id: '07-wifi',
      look: 'cream',
      title: 'Stays on\n*your Wi-Fi*',
      sub: 'Photos go straight from your phone to your TV.',
      scene: 'wifi',
      chips: [
        { icon: 'lock', text: 'Local network only' },
        { icon: 'check', text: 'Nothing uploaded' },
      ],
    },
  ],

  // Feature graphic (1024 x 500), shown at the top of the listing.
  feature: {
    id: 'feature-graphic',
    look: 'night',
    title: 'Your photos,\n*on the big screen*',
    scene: 'feature',
    photo: 'canoe',
  },

  // Play icon (512 x 512): src/logo.svg, full-bleed. Play applies the rounded mask.
  icon: { id: 'play-icon' },

  // GitHub README images, rendered to ../docs/images/ by `npm run render:readme`.
  readme: {
    // Top of the README, and the repo's social preview (Settings > Social preview).
    banner: {
      id: 'readme-banner',
      look: 'night',
      title: 'Your photos,\n*on the big screen*',
      sub: 'Cast from your Android gallery to Chromecast. Zoom in on your phone and the TV follows.',
      scene: 'banner',
      photo: 'canoe',
    },
    // Store slides side by side, on a transparent background so it suits light and dark mode.
    strip: { id: 'readme-screenshots', slides: ['01-big-screen', '02-zoom', '04-video', '05-remote'], shrink: 0.6, gap: 24, scale: 1.25 },
    // Looping GIF: zoom in on the phone, the TV follows a beat behind (as the receiver eases), then back out.
    zoom: {
      id: 'readme-zoom',
      look: 'night',
      background: '#1D0810', // flat: gradients band in a GIF's 256 colours
      photo: 'castleWide',
      view: { scale: 5, cx: 0.41, cy: 0.5 },
      seconds: 5,
      fps: 15,
    },
  },

  // Output sizes. `scale` multiplies the CSS canvas: 540 x 960 at 2 gives Play's 1080 x 1920.
  sizes: {
    phone: { width: 540, height: 960, scale: 2 },
    feature: { width: 1024, height: 500, scale: 1 },
    icon: { width: 512, height: 512, scale: 1 },
    banner: { width: 1280, height: 640, scale: 1 },
    zoomGif: { width: 760, height: 400, scale: 0.84 },
  },
};
