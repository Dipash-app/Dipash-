# Pip Studio for Android

The whole faceless-YouTube studio as one Android app, with everything done on the phone. There are two kinds of video:

- **Faceless video (Faceless Studio)**: your script and voice first. The app lays out a shot for every sentence, finds photos, clips, maps and archive pictures for each (Pexels, Pixabay, Unsplash, Wikimedia Commons, your phone, links), and gives you a storyboard and a timeline with motion, transitions, looks, text, captions and music that ducks under your voice. It keeps a source and licence record for every asset. See [EDITOR_PLAN.md](EDITOR_PLAN.md).
- **Animated with Pip**: the steps below.

1. **Script**: write it in the app, with lines like `Pip: Hello!`.
2. **Your voice**: pick an audio file (mp3, m4a, wav, a video's sound…) or record in the app.
3. **Caption sync**: the phone's own text-to-speech reads your script into a reference track, and the app matches it to your recording word by word. Works offline for English and Hindi when the phone has those voices.
4. **Characters**: Pip, Professor Max, Coco and Robo, plus a designer for your own. Mouths move with your words.
5. **Scenes**: places, props, camera moves and gestures are planned automatically. You can change and lock any scene.
6. **Video**: an MP4 (16:9 or 9:16 Short, 1080p or 720p) rendered with the phone's video encoder, captions burned in.
7. **Thumbnail**: three layouts; pick one.
8. **YouTube**: sign in with Google on the phone and upload with title, description, tags, privacy, schedule and made-for-kids.

What works and what's untested is in [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md).

## Install

Download `PipStudio.apk` from the latest **Pip Studio Android APK** run on GitHub Actions, or use the APK you were sent, then open it on the phone. Android asks to allow installs from that app (Chrome or Files) once.

Android 8.0 or newer.

## YouTube setup (once)

The app's Settings screen shows these steps, along with its package name and signing SHA-1 so you can copy them:

1. In Google Cloud Console, create a project and enable **YouTube Data API v3**.
2. Set up the OAuth consent screen as External and add your Google account as a test user.
3. Create an **OAuth client ID** of type **Android** with the package name `app.dipash.pipstudio` and the SHA-1 shown in Settings.
4. In the app, press **Sign in and check** in Settings.

You don't paste any key into the app. Google Play services handles the sign-in and keeps the tokens.

The SHA-1 depends on the key that signed the APK. Builds signed with the same key keep working; a build signed with a different key needs its SHA-1 added to the same OAuth client.

## Build

```sh
cd studio-android
./gradlew testDebugUnitTest assembleRelease
```

- **Signing**: release builds use a signing key if `PIP_SIGNING_STORE_FILE`, `PIP_SIGNING_STORE_PASSWORD`, `PIP_SIGNING_KEY_ALIAS` and `PIP_SIGNING_KEY_PASSWORD` are set. Otherwise they use the debug key.
- **CI**: `.github/workflows/studio-android.yml` builds on pushes that touch `studio-android/`. It reuses the repository's `SIGNING_*` secrets if they're present.
- **Tests**:
  - `CoreTest`: script parsing, captions and the scene planner.
  - `AlignerTest`: FFT and the estimate fallback. With `ALIGN_FIXTURE=<dir>` it also checks alignment accuracy on synthetic speech, using a fixture made by `studio/test/make_test_audio.py`.
  - `DrawTest`: draws frames, character sheets and thumbnails with real Skia through Robolectric. Set `PIP_TEST_OUT=<dir>` to save the PNGs.

## How it relates to the web studio

`studio/` is the web version, rendered with Remotion on a server. This app is a Kotlin port of the same data model, script parser, scene planner, puppet rig, backgrounds, props, captions and thumbnails. The projects' JSON uses the same field names.

These parts differ on the phone:
- **Reference voice**: the phone's text-to-speech instead of eSpeak.
- **Lip-sync**: mouth shapes from the words' letters plus loudness. Rhubarb doesn't run on Android.
- **Renderer**: MediaCodec instead of Chrome and ffmpeg.
