# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

CastPic casts photos and videos from an Android gallery to a Chromecast, mirroring pinch-zoom and pan on the TV and relaying video play/pause/seek. See README.md for setup, usage and debugging detail.

## Commands

```
./gradlew installDebug                                        # build and install on a USB-connected phone
./gradlew test                                                # JVM unit tests
./gradlew test --tests com.castpic.cast.ViewportMapperTest    # single test class
adb logcat -s CastController PhotoServer                      # app logs
```

Receiver has no build step. To test it in a desktop browser: `cd receiver && python3 -m http.server`, open `http://localhost:8000/?debug`, then drive it from the console with `castpic.handle({...})` (examples at the top of `receiver/receiver.js`).

The Cast receiver App ID comes from `castpic.receiverAppId` in `gradle.properties` and is exposed as `BuildConfig.CAST_APP_ID` (falls back to Google's default receiver, which can't zoom).

## Architecture

Two halves that must stay in sync:

- `app/` - Android app (Kotlin, Jetpack Compose, minSdk 28 for `ImageDecoder`).
- `receiver/` - plain HTML/JS page the Chromecast loads, hosted on HTTPS.

The contract between them is the custom Cast channel `urn:x-cast:com.castpic.view`, defined in `app/.../cast/Protocol.kt` and handled in `receiver.js` `handle(msg)`. Messages are `hello`, `load`, `view`, `chunk`, `video`, `progress`, `play`, `pause`, `seek` and `clear`; the receiver replies `caps` (to `hello`: which codecs beyond H.264 it can decode), `loaded`, `error` and (for videos) `status`. Changing a message shape means changing both sides.

Flow when casting:

1. `server/PhotoServer.kt` (NanoHTTPD) runs while a session is active, serving each photo as a rotation-corrected JPEG behind a random URL token. `load` sends both a ~1080p `url` and a full-res `hiUrl` the TV fetches once zoomed in. Videos are streamed untouched with Range support (`HttpRange`); their JPEG is a still frame, used as the poster and as the fallback when the TV can't play them.
2. `cast/CastController.kt` (singleton) owns the Cast session, sends `load` / `view` messages and listens for receiver errors. If the TV can't fetch from the phone over HTTP, it switches to base64 `chunk` transfer over the Cast channel for the rest of the session (`Protocol.CHUNK_BYTES` keeps messages under Cast's 64KB limit).
3. `cast/ViewportMapper.kt` converts the phone's zoom state into a device-independent `Viewport {scale, cx, cy}`: scale relative to fit-to-screen, centre as a fraction of the image. This is what lets portrait phone and landscape TV show the same region. View updates are throttled to ~30/s; the receiver eases towards the latest each frame. Videos aren't zoomable.
4. Videos the TV can't decode (HEVC on older Chromecasts, going by `caps`) are converted to 1080p H.264 by `cast/TvTranscoder.kt` (Media3 Transformer) and cached; the TV shows the still with a `progress` line meanwhile. `CastController.remoteVideo` holds the TV's last reported playback state; `ui/VideoPage.kt` drives either that or a local Media3 ExoPlayer through the same controls.

`Protocol` builds JSON by hand (no `org.json`) so it can be unit tested on the JVM. Keep it that way. Unit tests cover the pure-Kotlin pieces: `Protocol`, `ViewportMapper`, `HttpRange` and `formatDuration`.

`store/` builds the Play Store screenshots and feature graphic from HTML mocks of the app (`npm run preview` / `npm run render` inside it; see `store/README.md`). When a visible part of the app UI changes, update the matching mock in `store/src/app-ui.js`.

`privacy/index.html` is the Play Store privacy policy, served by GitHub Pages and linked from the About sheet (`ui/AboutSheet.kt`). If the app starts accessing or sending anything new (permissions, network calls, SDKs), update it, and the Data safety answers in Play Console, to match.

UI lives in `ui/` (gallery grid, viewer using telephoto zoomable + Coil 3, video page, cast bar); `gallery/` wraps MediaStore queries (images and videos, both as `Photo` with `isVideo`) and thumbnails.
