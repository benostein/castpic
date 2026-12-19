# Play Store images

Phone screenshots (1080 x 1920), the feature graphic (1024 x 500) and the Play icon (512 x 512) for the CastPic listing, built from HTML so the copy, colours and photos are easy to change and re-export.

The app screens are HTML mocks of the real Compose UI, not device screenshots. That way they can show states that are fiddly to capture (connected to a TV, zoomed in, mid-video) and the TV can show exactly what the receiver would.

```
npm install          # once; uses your installed Google Chrome, no browser download
npm run preview      # http://localhost:4321/store/ shows every image side by side
npm run render       # writes out/phone/*.png, out/feature-graphic.png and out/play-icon.png
npm run render 02    # just the slides whose id contains "02"
npm run render:readme  # the GitHub README images, into ../docs/images/ (committed; needs ffmpeg)
```

Output PNGs are opaque RGB, which is what Play wants.

## What to edit

| To change | Edit |
| --- | --- |
| Headlines, sublines, slide order, which photo a slide uses | `config.js` > `slides` |
| Brand colours, slide backgrounds | `config.js` > `theme`, `looks` |
| TV name, other devices, clock | `config.js` |
| Photos in the gallery grid | `config.js` > `gallery`, files in `photos/` |
| Where the phone and TV sit on a slide | `src/scenes.js` |
| How an app screen looks (after a UI change in the app) | `src/app-ui.js`, `src/style.css` |
| README banner, screenshot strip, zoom GIF | `config.js` > `readme` |

In headlines, `*words in asterisks*` get the highlight colour and `\n` forces a line break.

Other things worth knowing:

- `statusBar: true` on a slide shows the phone's clock and icons. It's off by default.
- Slides with chips (no ads, Wi-Fi) take their labels from `chips`.
- Photos shown full-screen on a TV should be 16:9, or the TV shows black bars, just like the real receiver would.
- Scenes can turn the phone sideways with `landscape: true`. The video slide does this.
- The feature graphic and Play icon use `src/logo.svg`. It's the receiver logo made square, with the symbol scaled up because no launcher mask crops it. Play rounds the icon's corners itself, and the feature graphic rounds them in CSS.

A new slide is a new entry in `slides`. It can reuse an existing `scene` with a different photo or copy, or point at a new scene added to `src/scenes.js`.

## Photos

Demo photos are from Unsplash via Picsum (free for commercial use, credits in `photos/CREDITS.csv`). To use your own, drop them in `photos/` and reference them in `config.js` > `photos` with their pixel size (`w`, `h`). The zoom maths needs the aspect ratio. Avoid recognisable people unless you have their permission.

## Keeping it honest

The mocks copy sizes and colours from `app/src/main/java/com/castpic/ui/`, and the TV uses the same `{scale, cx, cy}` layout as `receiver/receiver.js`, so a zoom shown on a slide is what the TV would really show. If the app UI changes, update the matching function in `src/app-ui.js` so the listing doesn't drift.

Play's rules: 2 to 8 phone screenshots, each side 320 to 3840 px, 9:16 or 16:9 for the 1080p promo slots. Feature graphic exactly 1024 x 500. To export bigger, raise `sizes.phone.scale` in `config.js`.

## README images

`npm run render:readme` writes three images to `docs/images/`, which the top-level README uses:

- `banner.png` (1280 x 640): also upload it as the repo's social preview (GitHub > Settings > Social preview).
- `screenshots.png`: the store slides listed in `readme.strip`, on a transparent background so it works in light and dark mode.
- `zoom.gif`: the zoom slide animated. The page draws each frame with `window.frame(t)` and ffmpeg stitches them. The overview page plays it live, so timing can be tuned without rendering. Keep it under about 4MB; lower `sizes.zoomGif.scale` or `fps` if it grows.

Unlike `out/`, these are committed, so re-run it after changing anything they show.
