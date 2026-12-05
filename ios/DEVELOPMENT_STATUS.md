# Dipash for iPhone and iPad — development status

## Stage 1 (0.1.0) — first TestFlight build

Built on Codemagic (`codemagic.yaml` at the repo root, workflow "Dipash iOS") and
delivered through TestFlight. Needs iOS 17 or later. Runs on iPhone and iPad.

### Written
- Home: Continue watching, Watchlist, popular films and series, all-time greats (Cinemeta).
- Search: films or series, searches as you type.
- Details: poster, description, cast, seasons and episodes with a watched tick and progress.
- Library: watchlist and continue watching, stored on the phone.
- Add-ons: paste a Stremio add-on URL, install, reorder, remove.
- TorBox (API key) and Real-Debrid (API token) sign-in. Keys are kept in the iOS Keychain
  (this device only, available after first unlock) and never written to logs.
- One-tap Play: asks every add-on at the same time and starts at once when an ideal source
  shows up (TorBox 1080p ≤10 GB, then TorBox 720p, then Real-Debrid 1080p ≤10 GB not WEB,
  then Real-Debrid 720p; never REMUX, never over 10 GB, never 4K). If nothing ideal comes
  within a few seconds it takes the best one, or shows the sources list.
- Sources button to choose a source yourself.
- Player (MobileVLCKit): play/pause, ±10 s, scrubbing, audio and subtitle track menus,
  resume where you stopped, keeps playing audio in the background.

### Tested
- The core logic (stream name parsing, the one-tap ranking, add-on manifests and streams,
  Cinemeta parsing, the library) is checked by `CoreTests/main.swift`: 42 of 42 checks pass
  on Linux with Swift 6.0.3.
- The screens and the player have **not** run yet: they can only be compiled on a Mac, so
  the first Codemagic builds may need small fixes.

### Not in Stage 1 (Android has these)
TMDB details, ratings, trailers, subtitles search, skip intro, Moments, Cast, TV, sync with
the Android app, AllDebrid, Premiumize, Jellyfin/Plex/WebDAV and the rest of the 2.x features.

### Building
1. Codemagic installs XcodeGen, runs `xcodegen generate` in `ios/`, then `pod install`.
2. Signing: `app-store-connect fetch-signing-files com.dipash.app --type IOS_APP_STORE --create`
   using the App Store Connect integration "Dipash ASC" and the secure variable
   `CERTIFICATE_PRIVATE_KEY` in the environment group `dipash_signing`.
3. `xcode-project build-ipa`, then the build goes to TestFlight.

Core tests on Linux:
`swiftc -swift-version 5 -o coretests Dipash/Core/*.swift CoreTests/main.swift && ./coretests`
