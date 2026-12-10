# Dipash

Your personal cinema: a movie and TV app with a powerful player, for sources you connect yourself (your own files, network folders, media servers, direct links and debrid accounts). Dipash doesn't scrape streaming sites.

| Folder | What it is | Status |
|---|---|---|
| [`android/`](android/) | Android phone, tablet and TV app (Kotlin, Jetpack Compose, Media3) | Working. See [android/DEVELOPMENT_STATUS.md](android/DEVELOPMENT_STATUS.md) |
| [`studio/`](studio/) | Pip Studio: faceless-YouTube video maker (script + your audio → synced captions, animated characters, MP4, thumbnail, YouTube upload) | Phase 1 working. See [studio/DEVELOPMENT_STATUS.md](studio/DEVELOPMENT_STATUS.md) |
| [`studio-android/`](studio-android/) | Pip Studio for Android: the same studio as one app, everything on the phone (Kotlin, Compose, MediaCodec) | Built; on-phone testing pending. See [studio-android/DEVELOPMENT_STATUS.md](studio-android/DEVELOPMENT_STATUS.md) |
| `ios/` | iPhone and iPad app (Swift, SwiftUI, VLCKit) | Not started |

Every push that changes `android/` builds the APK on GitHub Actions. On the default branch it's published to the **Dipash for Android (latest build)** release.

Dipash was called Cinemora until version 1.9.0, when it moved here with its full history.
