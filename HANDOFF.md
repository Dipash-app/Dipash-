# Dipash: handoff note (6 Dec 2026)

## Where things are
- **Repo:** `Dipash-app/Dipash-` (moved from dipash-app/dipash-; pushes still work). In this session it is checked out at `/home/user/dipash-`, branch `main`.
  - `android/` is the Android app (current release line 2.x).
  - `ios/` is the iOS app: SwiftUI, iOS 17, MobileVLCKit 3.6 through CocoaPods, XcodeGen `project.yml`, built on Codemagic.
- **The owner's old add-on repository** (bytewatch-stremio-addon): don't touch.
- **iOS docs:**
  - `ios/DEVELOPMENT_STATUS.md` has an honest status for each version.
  - `ios/PARITY.md` is the full iOS-vs-Android checklist (444 features).
- **Last pushed:** iOS 0.5.0 (batch 2) plus the + button, commit after `8be0880`. Both Codemagic builds succeeded and went to TestFlight.

## Owner's rules (keep these)
- **Dipash's three mottos (owner, Dec 8), like "parampara, pratishtha, anushasan": Speed, Reliability, Battery.**
  Weigh every feature and change against them, in that spirit:
  - **Speed:** starts in seconds, instant play, nothing makes the user wait that doesn't have to.
  - **Reliability:** works every time; when something fails it recovers by itself or says plainly why. No guesses
    presented as facts.
  - **Battery:** no wasted work: no polling, no background jobs the user didn't ask for, reuse what's already running.
  When a feature costs one of them, say so before building it.
- Don't build until the owner says "Build". Never ask for secrets in chat; use the secure form.
- Never hardcode credentials or secrets, never log keys, and keep tokens in Keychain or Keystore.
- Follow provider terms: no scraping, no bypassing access controls, and never auto-download or auto-play without the user asking.
- No fake buttons or nonfunctional settings. Never claim something works if it's a placeholder. Keep DEVELOPMENT_STATUS.md honest.
- SOP: fast, instant play, beautiful UI, good on battery. Phones first; TV is paused.
- One-tap default order: TorBox 1080p ≤10 GB → TorBox 720p → Real-Debrid 1080p ≤10 GB (not WEB) → Real-Debrid 720p. No REMUX, nothing over 10 GB, no 4K. The order is now configurable in Settings on both apps.
- **Android builds (owner, Dec 6):** build the APK locally in the session (Android SDK at /opt/android-sdk; install it if missing) and send the APK plus a source zip to the scratchpad. Do NOT push Android changes to GitHub unless the owner asks; they go to GitHub about every 5 local builds. Any push to `main` that contains Android commits makes GitHub Actions build and publish an APK, so keep Android work on a local branch (`android-local`) and merge it into `main` only when it's time to publish. iOS pushes to `main` must not carry unpublished Android commits.
  - **Who builds the final Android APK (owner, Dec 7):** only the window that holds the permanent release key, "Video player app" (session_01LZ6EjLD5Ky2VKoh9Lvdxmb). Other windows write and test Android code on the local `android-local` branch, then send the change itself to that window as a patch (`git diff origin/main android-local -- android`) in a send_message, split over several messages if it is over ~60 KB, so it never goes to GitHub. Only if a patch is too big to send, push `android-local` instead (GitHub Actions only builds `main`, so that starts no build). Then ask that window to fetch `android-local`, build the signed release APK, check the cert (SHA-256 2adb059b…a108), and give the APK and a source zip to the owner there. `android-local` is merged into `main` about every 5 builds, or when the owner asks.
  - Signing: a local APK only installs over the phone's app if it is signed with the same key. The permanent key isn't in the repo; the owner uploads it into the session as a file when a local signed build is needed (never pasted in chat). Without it, say so plainly: the APK would need an uninstall first.
- **iOS:** needs a push to `main` for Codemagic. Claude starts and watches Codemagic builds and fixes failures itself.
- **Commit trailer:**
  ```
  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
  Claude-Session: https://claude.ai/code/session_01LZ6EjLD5Ky2VKoh9Lvdxmb
  ```
  (use the new session's link in a new session)

## Batch 3 (owner said "Build all batch 3"): ALL WORKERS DONE, committed f96cb59 and pushed to main; Codemagic build 6b150ce3cadd7bf8739e86e3 started (expect compile errors to fix)
Batch 3 is the 8-point plan at the end of PARITY.md's summary:
1. Bug fixes
2. Owner's items
3. Player parity
4. One-tap order setting
5. Home and title page rows
6. Discover and the sources list
7. Watch-tab sources
8. PiP test build

iOS version is already bumped to **0.6.0** in `ios/project.yml`.

**Done by the lead (uncommitted):**
- `UI/PlayFlow.swift`:
  - prefetch `PlayCoordinator.prefetch()` with shared `Lookup` objects kept 10 min;
  - one-tap waits 2.5 s after the tap, up to 25 s if nothing usable has arrived;
  - the cache check no longer blocks;
  - `PlayerItem.headers` field added;
  - the full-screen finding card is gone; a small bottom bar shows only when `showProgress` is set (torrent still downloading, or relinking).
- `Core/Settings.swift`:
  - `networkCachingMs` is now 1500 (8000 when large);
  - one-tap fields: `oneTapOrder`, `oneTapRemux`, `oneTap4K`, `oneTapWebOnRd`;
  - `SubColor.cream` added and colours matched to Android.
- `Core/StreamPicker.swift`: `Step`, `defaultOrder`, `order(from:)`, Prefs rules, and the new rank logic.
- `UI/SettingsView.swift`:
  - `OneTapOrderView`;
  - backup toggle "Include add-on addresses";
  - DNS fallback note;
  - sync note;
  - "Clear library" also clears favourites.
- `UI/AppModel.swift`:
  - `backupFile(includeAddresses:)` now writes Android's format through `PortableBackup.exportFull`;
  - old iOS backups merge into the library instead of replacing it;
  - `traktFailed()` updates the Trakt sign-in state when a call fails;
  - sync errors are shown instead of swallowed.
- `App/EncryptedDns.swift`: reachability check, falling back to the phone's own DNS.
- `UI/DevicesViews.swift`: remote uses the seek step and has ±10 min buttons.
- `UI/RootView.swift`: overlay shown only when `showProgress` is set.
- `Core/SyncFile.swift`: `syncIfDue` now throws.
- Tests: `CoreTests/Batch3LeadTests.swift`, registered in main.swift.
- Android:
  - `core/data/sync/Backup.kt`: restore keeps the existing subtitle font, box and height.
  - One-tap order setting (done by a worker): `feature/streams/StreamPicker.kt`, `SettingsRepository.kt`, `Streams.kt`, `Settings.kt`, `DipashNav.kt`, test `OneTapOrderTest.kt`. 297 Android tests pass.

**Workers still running when this note was written** (each one edits files directly in `/home/user/dipash-`; none commit):
- **player:** `UI/PlayerScreen.swift` and new `UI/Player*.swift`, `Core/PlayerLogic.swift`, `CoreTests/Batch3PlayerTests.swift`.
  - Scope: gestures, lock, subtitle and audio delay, picture modes, speed, Time Machine, A-B repeat, Frame Explorer, stats, Who's in this, age plate, Now Playing / remote commands, EQ presets and bass, next-episode at the credits, headers to VLC, removing the source label.
  - Google Cast only if it's clean; it may need Podfile and Info.plist changes.
- **media:** `UI/WatchView.swift`, `UI/MediaSourcesViews.swift`, `Core/IPTV.swift`, `Core/MediaServers.swift`, `Batch3MediaTests.swift`.
  - Scope: M3U/EPG, Jellyfin, Emby, Plex, WebDAV; SMB only if a pod works.
- **discover:** `UI/DiscoverView.swift`, `Core/Browse.swift`, `UI/SourcesList.swift`, `UI/AddonsViews.swift`, `Batch3DiscoverTests.swift`.
  - Scope: Discover filters, the sources sheet, add-on enable/disable, Real-Debrid device-code sign-in, "Use for torrents".
- **home:** `UI/HomeView.swift`, `UI/DetailsView.swift`, `UI/PersonView.swift`, `UI/LibraryView.swift`, `UI/Theme.swift`, plus Passport/Universe files, `Batch3HomeTests.swift`.
  - Scope: cast photo retry, coloured badges, ⓘ, portrait Continue watching, Home rows, title page extras, themes and accents, fonts (may need `UIAppFonts` in project.yml).
- The shared brief for workers is at `/tmp/claude-0/s/980522037972/scratchpad/batch3/BRIEF.md`.

**(Resolved: everything is committed and pushed.)** Earlier note: the uncommitted work existed only in this session's container. Before moving to a new session, either wait for the workers and then commit and push, or commit what is there now (`git add -A && git commit`) and push to `main`. A new session clones fresh and won't see anything uncommitted.

## Remaining steps for batch 3
1. When all workers report, read each report. Apply any project.yml or Podfile changes they list (fonts, Google Cast, SMB package).
2. Linux tests:
   ```
   export PATH=/root/swift/swift-6.0.3-RELEASE-ubuntu24.04/usr/bin:$PATH
   cd <scratchpad>/iospkg && swift build -c release && .build/release/CoreTests
   ```
   The package symlinks `ios/Dipash/Core` and `ios/CoreTests`. In a new session, recreate it: an executable SwiftPM package that depends on swift-crypto, with `-swift-version 5`. Core must not import UIKit, SwiftUI, Network or AVFoundation.
3. Write a 0.6.0 section in `ios/DEVELOPMENT_STATUS.md`. Be honest: what's done, what was left out and why, and that nothing has been tested on a device.
4. Commit and push to `main`. Start Codemagic:
   ```
   curl -s -X POST https://api.codemagic.io/builds -H "Content-Type: application/json" -d '{"appId":"6b148ee76bf05a5e456d2909","workflowId":"ios-testflight","branch":"main"}'
   ```
   Poll `https://api.codemagic.io/builds/<id>` until it finishes; the old helper is `<scratchpad>/cmwait.sh`. Expect UI compile errors from the large blind-written UI; fix them and rebuild until it's green.
5. **PiP test build (item 8):** VLCKit 4.0.0a26 is on CocoaPods (pod `VLCKit`, 4.x line). It has real PiP:
   - the player's drawable is a UIView that conforms to `VLCDrawable` and `VLCPictureInPictureDrawable`;
   - `mediaController` returns an object implementing `VLCPictureInPictureMediaControlling` (play, pause, `seekBy:completion:` in ms, `mediaLength`, `mediaTime`, `isMediaSeekable`, `isMediaPlaying`);
   - `pictureInPictureReady` gives a `VLCPictureInPictureWindowControlling` with `startPictureInPicture`, `stopPictureInPicture`, `invalidatePlaybackState` and `stateChangeEventHandler`;
   - the audio session must be `.playback`.

   The VLCKit 4 API differs from 3.6: state comes through a delegate argument, tracks are `audioTracks`/`textTracks` objects, and there's a new equaliser class. Do this on a separate branch with its own Codemagic build, after the player work is merged. Headers can be read with a sparse clone of github.com/videolan/vlckit (`Headers/Public`).
6. Android: build a release APK plus a source zip for the scratchpad when the owner wants an Android drop.
   - Changes so far: One-tap order and the restore fix.
   - Backup.kt doesn't yet include the new one-tap settings.

## Owner's open items noted for later
- PiP real (item 8 above).
- Handoff currently asks before playing; Android auto-starts after 4 s. Left as is.

## Status update
- All batch 3 work is in commit f96cb59 on main. The 0.6.0 section of ios/DEVELOPMENT_STATUS.md lists what's done and what isn't (SMB, Google Cast, real PiP, timeline previews).
- Next steps:
  1. Get the Codemagic build green. The UI was written without a compiler. Worker-flagged risky APIs: VLCKit 3.6 names in UI/VLCController.swift (gotoNextFrame, delays, videoAspectRatio/cropGeometry char*, tracksInformation, media stats), runtime font registration in Theme, nested Menus, .alert(presenting:).
  2. The PiP test build.
- Check with the owner which Real-Debrid client id works. Android uses X3UL5NL4I3OLA; iOS uses X245A4XAIBGVM, the id Real-Debrid lists for open-source apps.
- Jellyfin/Emby/Plex/WebDAV logins are put into the VLC address in memory (UI/PlayerModel.swift ~193), because VLC 3 only sends User-Agent and Referer.

## Latest (end of session 1)
- iOS 0.6.0 (batch 3) built on Codemagic and was published to TestFlight.
- PiP test build: branch `ios-pip-test`, version 0.6.90, commit bcdcc3a, Codemagic build `6b15118037b55e72f97cea99`.
  - RESULT: built successfully and published to TestFlight as 0.6.90. Next: owner tests PiP on a device; if it works, merge ios-pip-test into main (version back on the main line, e.g. 0.7.0).
- Scratchpad helpers from session 1 are gone in a new session: the cmwait.sh poller and the iospkg Linux test package. Recreate them as described above.

## Owner reports after 0.6.0 (to do next, after the owner says "Build")
1. **Encrypted DNS: OpenDNS can't be reached on the owner's network, and streams take about 30 s to start.**
   - Likely cause: `App/EncryptedDns.swift` turns encrypted DNS on *before* checking it. Every lookup stalls until the check fails: two tries at 6 s each, plus a 1.5 s pause. Requests started during that window may keep hanging.
   - Fix:
     - Check the resolver first, with the phone's DNS in use meanwhile, and only then turn encrypted DNS on.
     - If the chosen resolver fails, try Cloudflare, then Google, before falling back to the phone's DNS. Say in Settings which one is in use.
     - Remember the result for the rest of the session.
     - Consider making Cloudflare the default instead of OpenDNS.
   - Also measure where the remaining time goes before blaming DNS alone: add-on answers vs debrid resolve vs VLC start. Show it in Playback info.
2. **Download for offline viewing: requested.**
   - Neither Android nor iOS has it today.
   - Proposed:
     - A Download button on the title page and in the source list, which uses the stream one-tap would pick, or the one chosen.
     - iOS: a background URLSession download. Android: WorkManager or DownloadManager.
     - A Downloads section in Library with progress, pause/resume, delete and storage used.
     - Plays offline with resume.
     - Only when the user taps Download; nothing is ever downloaded automatically.
     - Wi-Fi-only option.
     - Debrid links expire, so a stopped download gets a fresh link.
   - Owner to confirm before building.

## Session 2 (6 Dec 2026)
- 0.6.90 showed no PiP on the owner's iPad. Fixed in 0.6.91 (VLC drawable is now a plain NSObject that adds VLC's view to a host UIView, like VLCKit's PiP example), plus: the encrypted DNS check now runs before switching (item 1 above, first point done; Cloudflare/Google auto-fallback and timing breakdown NOT done), title logo overlap, filmography year wrapping, dark band above title/person pages, iPad landscape width. Codemagic build `6b152053e75eb5f9dc28e46e`, TestFlight 0.6.91.
- **Owner confirmed PiP works on 0.6.91** and asked to merge. `ios-pip-test` is merged into `main` as **0.7.0** (test-only PiP report and VLC log capture removed). Not built yet: wait for "Build", then start Codemagic on `main`.
- Codemagic API: this session reached it after moving to the saved "Dipash" cloud environment (it holds the Codemagic token as a network secret; header `x-auth-token`). The default environment blocks api.codemagic.io.
- Open: offline downloads (item 2 above) waiting for the owner's go-ahead; the owner asked whether "Scene after the credits" spoils anything (it doesn't: it only says a scene exists; offered to hide it under Safe Story Mode).
- Owner then said "build 1,2,5,6": offline downloads (iOS: Core/Downloads.swift, UI/DownloadManager.swift, UI/DownloadsViews.swift), DNS fallback to Cloudflare/Google (EncryptedDns + DnsChoice.tryOrder), start-time breakdown (Core/StartTiming.swift, Playback info → Start), and the 0.7.0 build. Android downloads not started. Linux Core tests: 537 pass (package at <scratchpad>/iospkg, per-file symlinks; re-link new Core files).

## Session 2, later (iOS 0.7.2 + Android 2.3.0)
- Android builds itself: GitHub Actions (.github/workflows/android.yml) builds an APK on every push touching android/ and posts it to the "android-latest" release. No local SDK or key needed for the owner's APK; a local SDK only helps run tests (install to /opt/android-sdk, `sdk.dir` in android/local.properties).
- Built and published: iOS 0.7.2 (Codemagic 6b154e94b36823251235d68f) and Android 2.3.0 (Actions run #7).
  - Both: coloured wash from the cover behind Home and title pages; title page restyled after the owner's example app (wide white Play + ⋯, labelled actions, bold facts, director, Show more, slim logo bar when scrolled); one-tap settings in backups.
  - iOS: Home banner at the lower left on iPad and under the tab bar; DIPASH on the tab-bar row; no after-credits badge.
  - Android: offline downloads (WorkManager), DNS check-first with Cloudflare/Google fallback, start-time breakdown.
- Untested on devices: everything above, especially Android downloads in the background and after restart.
- Open: Real-Debrid client id on Android (X3UL5NL4I3OLA vs iOS X245A4XAIBGVM); Android Download item on episode rows; Android Wi-Fi-only setting isn't in backups; `Playable.creditScenes` isn't put in the player intent on Android (TMDB fallback covers it).

## TV (owner said "Build both", 8 Dec 2026)
- **Android 2.4.0:** the 10-foot TV pass, built and signed by the key window from android-local 1130fa5 (348 tests).
- **Apple TV:** new XcodeGen target `DipashTV` (tvOS 17, same bundle id com.dipash.app). It shares Core and the model and player files, with its own screens in `ios/DipashTV/`. Details are in ios/DEVELOPMENT_STATUS.md.
- **Codemagic workflows:**
  - `tvos-check`: simulator compile with no signing. Start it on any branch to test a change.
  - `tvos-testflight`: signs with a TVOS_APP_STORE profile and uploads.
- **Owner action:** TestFlight needs the Apple TV platform added to the Dipash app in App Store Connect.
- **Codemagic minutes:** builds can sit in "waiting" for a while, so start only the builds that are needed.

## Android TV emulator look moved to GitHub (12 Dec 2026, owner)
- It used ~150 of the 500 free Codemagic Mac minutes in early December. Now `.github/workflows/androidtv-look.yml`
  (Linux + KVM, free for this public repo), started by hand only: Actions → "Dipash Android TV (emulator look)" →
  Run workflow (branch input, default `android-local`), or
  `gh api -X POST repos/Dipash-app/Dipash-/actions/workflows/androidtv-look.yml/dispatches -f ref=main -f inputs[branch]=android-local`.
  Results: the run's `atv-look` artifact. Same script (android/scripts/androidtv-look.sh, on android-local).
- Codemagic keeps only the Mac jobs: ios-testflight, tvos-testflight, tvos-look, tvos-check.
