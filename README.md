<img src="docs/images/banner.png" alt="CastPic: your photos, on the big screen" width="100%">

# CastPic

Cast photos and videos from your Android gallery to a Chromecast. Pinch-zoom and pan on the phone and the TV follows along. Videos play on the TV, and you control them from the phone.

<p align="center"><img src="docs/images/zoom.gif" alt="Zooming into a photo on the phone, and the TV zooming into the same spot" width="638"></p>

<img src="docs/images/screenshots.png" alt="Screenshots: casting from the gallery, mirrored zoom, video playback and the cast controls" width="100%">

## Features

- **Zoom the TV follows.** Pinch, double-tap or drag on the phone and the TV shows the same part of the photo, even though the phone is portrait and the TV is landscape. Once you zoom in, the TV switches to the full-resolution photo so detail stays sharp.
- **Videos.** They stream from the phone as they are and start on the TV straight away. Pause and seek from the phone.
- **Your whole gallery.** Photos and videos grouped by month, with an album picker and a fast scroller for big libraries. Swipe in the viewer and the TV moves to the next one.
- **Share from any app.** Share photos or videos to CastPic from Google Photos, Files, WhatsApp and the like, or pick it under "Open with". They open straight in the viewer, and on the TV if you're already casting.
- **The phone is the remote.** While you're casting, the volume buttons change the TV's volume.
- **Nothing leaves your Wi-Fi.** The phone serves photos to the TV directly. There are no ads, no account and no analytics.
- **Works on fussy networks.** If the TV can't fetch from the phone, CastPic sends photos over the Cast connection instead. It's slower, but it works.

Needs Android 9 or later, and a Chromecast or Google TV on the same Wi-Fi.

## In this repo

- `app/` - the Android app (Kotlin, Jetpack Compose)
- `receiver/` - the page the Chromecast loads (plain HTML/JS, no build step)
- `store/` - builds the Play Store images and the images in this README (see [store/README.md](store/README.md))

## One-off setup

Zoom mirroring needs your own Cast receiver. Google's default one can only show the whole photo.

1. **Host the receiver.** Put the `receiver/` folder somewhere on HTTPS. GitHub Pages works. Push this repo to GitHub, turn on Pages, and the receiver lives at `https://<you>.github.io/<repo>/receiver/`.
2. **Register it.** At https://cast.google.com/publish (one-off US$5 fee), choose *Add new application* > *Custom Receiver*, and paste in the URL from step 1. Copy the App ID it gives you.
3. **Register your Chromecast as a test device.** In the same console, go to *Add new device* and enter its serial number (Google TV: Settings > System > About; older dongles: printed on the device or box). Wait about 15 minutes, then reboot the Chromecast. Unpublished receivers only run on registered devices.
4. **Put the App ID in the app.** Edit `gradle.properties`:
   ```
   castpic.receiverAppId=ABCD1234
   ```

## Build and install

```
./gradlew installDebug      # phone connected over USB with USB debugging on
./gradlew test              # unit tests
```

Or open the folder in Android Studio and press Run.

The phone and Chromecast need to be on the same Wi-Fi. Guest networks often isolate devices from each other, which breaks this.

## Using it

Tap the Cast icon and pick your TV, then open a photo or video. Swipe for the next one, pinch or double-tap to zoom, drag to pan. Videos start playing on the TV straight away; tap the screen for play/pause and the scrubber. To stop, tap the Cast icon again.

## How it works

- The phone runs a small HTTP server while casting and serves each photo as a JPEG (rotation fixed, long edge capped at 3840px). The URL contains a random token.
- The app tells the receiver which photo to load over a custom Cast channel (`urn:x-cast:com.castpic.view`), then streams the view as `{scale, cx, cy, px, py}`: zoom relative to "fit to screen", the visible centre as a fraction of the image, and how far it's panned between the edges (0 at the left/top, 1 at the right/bottom). The TV matches zoom and pan position, which is why a portrait phone and a landscape TV still show the same part of the photo, edges included.
- Videos are streamed from the phone as they are, with HTTP Range support so the TV can seek. The receiver reports position back about once a second so the phone's scrubber follows. Older Chromecasts can't decode HEVC, which Pixel and many other phones record in, so the receiver says which codecs it handles and the phone converts anything else to 1080p H.264 first (a few seconds for a short clip, cached after that). If even that fails, the TV shows a still frame and the phone says so.
- View updates go out at up to 30 a second. The receiver eases towards the latest one each frame, so Wi-Fi jitter doesn't show as stutter.
- **When HTTP is blocked.** If the Chromecast won't load images from the phone over plain HTTP (an HTTPS page fetching from a LAN address can be blocked), the receiver reports an error and the app switches to sending the JPEG in ~45KB chunks over the Cast channel for the rest of the session. This is slower (2560px cap, "Receiving n%" on screen) but works anyway. Videos are too big for this, so in this mode the TV shows a still frame of them.

## Debugging

- **Receiver in a desktop browser.** Serve `receiver/` locally (`python3 -m http.server` inside it), open `http://localhost:8000/?debug`, then in the console:
  ```js
  castpic.handle({type: "load", id: 1, url: "https://picsum.photos/3000/2000"})
  castpic.handle({type: "view", id: 1, scale: 3, cx: 0.2, cy: 0.3, px: 0.1, py: 0.2})
  castpic.handle({type: "video", id: 2, url: "<some .mp4 or .webm>"})
  ```
  Desktop Chromium may refuse to autoplay with sound until you click the page. Seeking needs a server that supports Range requests, which `python3 -m http.server` doesn't.
- **Receiver on the TV.** Once the Chromecast is registered, open `chrome://inspect` in desktop Chrome and add `<chromecast-ip>:9222` to see its console.
- **App logs.** `adb logcat -s CastController PhotoServer`. Look for "switching to Cast channel transfer" to tell which image path is in use.
