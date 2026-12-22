# Play Console text

Copy for the Play Store listing and Play Console forms. Paste the text inside each code block. If the app gains or loses a feature, update the full description. If it starts accessing or sending anything new, update the Data safety answers and `privacy/index.html` to match.

## Short description

Limit 80 characters (this is 76).

```
Cast photos and videos to your TV. Zoom in on your phone and the TV follows.
```

## Full description

Limit 4,000 characters. Written for what people do with the app, not how it works. Most section headings match the screenshot headlines in `config.js`.

```
Show your photos and videos on the TV instead of passing your phone round. Pick your Chromecast or Google TV, tap a photo, and everyone can see it.

Zoom in and the TV zooms too
Zoom in on your phone and the TV follows, so you can point out the faces in a group shot or the view from the top. It stays sharp however close you get.

Play videos on the TV
Tap a video and it plays on the TV. Pause, skip back and turn it up from your phone.

Your whole gallery
Everything on your phone is there, sorted by month, with your albums a tap away. Swipe to the next photo and the TV keeps up.

Cast from other apps
Someone sent a photo on WhatsApp? Share it to CastPic and it's on the TV.

Stays on your Wi-Fi
Your photos go straight from your phone to the TV. Nothing is uploaded and there's no account to make.

No ads and nothing to unlock.

Needs Android 9 or later and a Chromecast or Google TV on the same Wi-Fi.
```

## Photo and video permissions declaration

For `READ_MEDIA_IMAGES` and `READ_MEDIA_VIDEO`. If the box has a tighter limit, drop the last paragraph first.

```
CastPic is a gallery app for showing photos and videos on a TV. Its main screen is the whole photo and video library, grouped by month, with an album picker.

The core feature is casting while browsing. Users open a photo, it appears on their Chromecast, and each swipe to the next photo or video changes what the TV shows. Zooming on the phone zooms the TV too. From the viewer, users can also see a photo's details, share it or move it to the bin.

This needs ongoing access to the whole library. The Android photo picker only returns the items chosen at that moment, so users couldn't browse albums, swipe on to the next photo or come back to the gallery later without picking everything again.

Photos and videos are only read on the device and sent to the user's own TV over their local network. CastPic never uploads them. Users who only grant access to selected photos can still use the app with those.
```

## Release notes

### 1.0

Limit 500 characters per language. Play Console adds the language tags itself.

```
First release. Cast photos and videos from your gallery to a Chromecast or Google TV, and zoom in on your phone to zoom the TV.
```

## Data safety answers

- Collects or shares required user data: Yes
- All user data encrypted in transit: Yes
- Users can request deletion: No (no accounts, and the Cast SDK doesn't support deletion)

| Data type | Collected | Shared | Ephemeral | Required | Purpose |
| --- | --- | --- | --- | --- | --- |
| App activity > App interactions | Yes | No | No | Required | Analytics |
| App info and performance > Diagnostics | Yes | No | No | Required | Analytics |

Both rows are the Google Cast SDK, per [Google's Cast SDK data disclosure](https://developers.google.com/cast/docs/android_sender/data_disclosure).

Not declared:

- Photos and videos only go to the user's own TV on their local network, never to us or a third party.
- Location isn't declared. The info sheet's place name comes from Android's system geocoder, not from CastPic sending the coordinates anywhere. The privacy policy still describes the lookup.

## Other Play Console answers

- Category: Photography
- Ads: none
- Target audience: 18+
- Content rating: "No" throughout
- Government, financial, health and news: No
- Contact email: apps@benostein.com
