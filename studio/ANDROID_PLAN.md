# Pip Studio for Android: plan

The owner's choice: **a native app that does everything on the phone**. No computer, no server.

## Where it lives

- New folder `studio-android/`: Kotlin, Jetpack Compose. Separate from `android/`, the Dipash cinema app, which isn't touched.
- Its own app id (`app.dipash.pipstudio`), so it installs next to Dipash.
- Its own GitHub Actions workflow builds an APK on this branch, to download from the run page. The existing Android workflow, which builds only on `main` plus `android/**`, isn't changed.

## How each part works on the phone

| Part | How | Honest limits |
|---|---|---|
| Script | Port of `studio/src/shared/script.ts` (`NAME:` lines, directions, paragraphs) | none |
| Your audio | Pick any file or record in the app; decoded with MediaExtractor/MediaCodec | none |
| Caption sync | Android's built-in text-to-speech reads the script into a reference track, then the same MFCC + DTW alignment as the web studio, ported to Kotlin | Needs an English or Hindi TTS voice on the phone (Google's is usually there). If it's missing, the app evens out the timing and you nudge lines yourself |
| Lip-sync | Mouth shapes from the aligned words' letters plus the loudness of your audio | Rhubarb doesn't run on Android; it could be compiled in later if this isn't good enough |
| Characters | The SVG puppet rig (Pip, Max, Coco, Robo plus the designer) redrawn with Android Canvas paths | none |
| Scenes | Port of the scene planner (backgrounds, props, camera, gestures); you can edit and lock scenes | Claude planning is optional (key stored in Android Keystore) |
| Video | Each frame drawn onto the encoder's surface (hardware H.264), your audio as AAC, written with MediaMuxer. Runs as a foreground service you start, with a progress notification | Expect about 1–3× the video length at 1080p on a mid-range phone. 720p is faster; renders use battery |
| Thumbnails | 3 layouts drawn to 1280x720 JPGs | none |
| YouTube | Google sign-in on the phone, then the YouTube Data API resumable upload, the thumbnail, and scheduling | You create an Android OAuth client in Google Cloud (package name plus signing SHA-1). Unaudited projects upload as private |

## Build order (one app, one APK; each step adds to the same app)

1. Projects, script, audio import or recording, caption sync, caption preview, SRT export
2. Puppets, scenes, preview, MP4 render, save to gallery or share
3. Thumbnails and YouTube upload
4. Character designer, 9:16 Shorts, Hindi captions font, caption styles

The web studio stays as it is; both share the same design (navy, violet, cyan, coral).
