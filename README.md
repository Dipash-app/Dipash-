# Dipash

Your personal cinema: a movie and TV app with a powerful player, for sources you connect yourself (your own files, network folders, media servers, direct links and debrid accounts). Dipash doesn't scrape streaming sites.

**Copyright © 2026 the Dipash project. All rights reserved.** This code is public to view only. No permission is given to copy, modify, reuse or redistribute it. Third-party parts (VLCKit, FFmpeg, the fonts and the libraries the apps use) stay under their own licences: see [LICENSE](LICENSE).

| Folder | What it is | Status |
|---|---|---|
| [`android/`](android/) | Android phone, tablet and TV app (Kotlin, Jetpack Compose, Media3) | Working. See [android/DEVELOPMENT_STATUS.md](android/DEVELOPMENT_STATUS.md) |
| `ios/` | iPhone and iPad app (Swift, SwiftUI, VLCKit) | Not started |

Every push that changes `android/` builds the APK on GitHub Actions. On the default branch it's published to the **Dipash for Android (latest build)** release.

Dipash was called Cinemora until version 1.9.0, when it moved here with its full history.
