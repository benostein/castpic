<img src="docs/images/banner.png" alt="CastPic: your photos, on the big screen" width="100%">

# CastPic

Cast photos and videos from your Android gallery to a Chromecast. Pinch-zoom and pan on the phone and the TV follows along; play, pause and scrub videos from the phone.

<p align="center"><img src="docs/images/zoom.gif" alt="Zooming into a photo on the phone, and the TV zooming into the same spot" width="638"></p>

There are no ads and no account. Photos go straight from your phone to the TV over your Wi-Fi.

<img src="docs/images/screenshots.png" alt="Screenshots: casting from the gallery, mirrored zoom, video playback and the cast controls" width="100%">

## In this repo

- `app/` - the Android app (Kotlin, Jetpack Compose)
- `receiver/` - the page the Chromecast loads (plain HTML/JS, no build step)
- `store/` - builds the Play Store images and the images in this README (see [store/README.md](store/README.md))

## One-off setup

Zoom mirroring needs your own Cast receiver. Google's default one can only show the whole photo.

1. **Host the receiver.** Put the `receiver/` folder somewhere on HTTPS. GitHub Pages works: push this repo to GitHub, turn on Pages, and the receiver lives at `https://<you>.github.io/<repo>/receiver/`.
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
- The app tells the receiver which photo to load over a custom Cast channel (`urn:x-cast:com.castpic.view`), then streams the view as `{scale, cx, cy}`: zoom relative to "fit to screen" plus the visible centre as a fraction of the image. That's why a portrait phone and a landscape TV still show the same part of the photo.
- Videos are streamed from the phone as-is (no transcoding), with HTTP Range support so the TV can seek. The receiver reports position back about once a second so the phone's scrubber follows. If the TV can't decode a video (older Chromecasts and HEVC, say), it shows a still frame instead and the phone says so.
- View updates go out at up to 30 a second. The receiver eases towards the latest one each frame, so Wi-Fi jitter doesn't show as stutter.
- **Fallback:** if the Chromecast won't load images from the phone over plain HTTP (an HTTPS page fetching from a LAN address can be blocked), the receiver reports an error and the app switches to sending the JPEG in ~45KB chunks over the Cast channel for the rest of the session. This is slower (2560px cap, "Receiving n%" on screen) but works anyway. Videos are too big for this, so in this mode the TV shows a still frame of them.

## Debugging

- **Receiver in a desktop browser:** serve `receiver/` locally (`python3 -m http.server` inside it), open `http://localhost:8000/?debug`, then in the console:
  ```js
  castpic.handle({type: "load", id: 1, url: "https://picsum.photos/3000/2000"})
  castpic.handle({type: "view", id: 1, scale: 3, cx: 0.2, cy: 0.3})
  castpic.handle({type: "video", id: 2, url: "<some .mp4 or .webm>"})
  ```
  Desktop Chromium may refuse to autoplay with sound until you click the page. Seeking needs a server that supports Range requests, which `python3 -m http.server` doesn't.
- **Receiver on the TV:** once the Chromecast is registered, open `chrome://inspect` in desktop Chrome and add `<chromecast-ip>:9222` to see its console.
- **App logs:** `adb logcat -s CastController PhotoServer`. Look for "switching to Cast channel transfer" to tell which image path is in use.
