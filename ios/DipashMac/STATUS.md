# Mac test version (not built yet)

Branch `mac-test` only. Nothing here has been signed, uploaded or put on TestFlight. "Not built yet" means not built
for the owner's Mac: the only builds are unsigned ones on GitHub's Macs (`mac-check.yml`).

## What it is

A native macOS app (target `DipashMac`, not Catalyst) for watching films on a Mac. macOS 13 or later, one universal
binary for Intel (x86_64) and Apple silicon (arm64). Bundle id `com.dipash.app`, the same as the iPhone/iPad and Apple
TV apps, so the existing App Store record can carry it later (see step 3).

It uses the same code as the iPhone where it can:

- **Core** (`ios/Dipash/Core`, all of it): add-ons, the debrid services, Cinemeta, one-tap's stream picking, resume
  places, backups (Portable), the Send my setup protocol, Keychain storage, player error rules.
- **Shared iPhone files, compiled for the Mac:** `UI/AppModel.swift` (add-ons, accounts, library, settings),
  `UI/PlayFlow.swift` (one-tap Play, the source list's data, fresh links, the start watchdog),
  `UI/ConnectService.swift` (receiving Send my setup), `UI/DownloadManager.swift` (compiled only; no Mac screen uses
  it), `UI/CrashLog.swift`, `App/EncryptedDns.swift`, and the bundled fonts.
- **Changes to shared files (iPhone and Apple TV behave as before):** `ConnectService.swift` imports UIKit only where it
  exists and takes the Mac's name from System Settings → Sharing on the Mac; `DownloadManager.swift` puts the iOS app
  delegate class behind `#if canImport(UIKit)`. New pure Mac rules are in `Core/DesktopPlayer.swift`.
- **Mac-only files** (`ios/DipashMac`): `MacApp.swift` (window, sidebar, search, continue watching), `MacBrowse.swift`
  (film and series pages, the source list), `MacSetup.swift` (set up, accounts, add-ons, settings), `MacPlayer.swift`
  (the VLC player window), `MacTheme.swift` (Dipash's signature charcoal-and-champagne colours and fonts).

## What works (as far as it could be checked without a real Mac)

- **Set up:** import a backup file (the same Portable format as iPhone/Android, through the standard Open panel);
  receive Send my setup from the iPhone/iPad (shows a code, the shared ConnectService over the local network); add an
  add-on by its link (typed into a hidden field because links can carry keys; only add-on names are shown); connect
  TorBox, Real-Debrid (code in the browser or token), AllDebrid (PIN or key) or Premiumize. Keys go to the Keychain
  through the same Core classes as the iPhone; never to logs or UserDefaults.
- **Search** (Cinemeta), **film and series pages** with seasons and episodes, **Continue watching** with the shared
  resume places, **the source list** (all add-ons, likely matches first).
- **One-tap Play** starts only when Play is clicked. On this Mac it picks 1080p (or 720p) by default: "Allow 4K on
  this Mac" in Settings switches one-tap's existing 4K rule (`oneTap4K`). The choice is kept on the Mac, so a backup
  or setup from an iPhone that allows 4K doesn't change it.
- **Player** (VLCKit 4.0.0a26, the same pod as the iPhone and Apple TV apps, macOS slice): its own resizable window
  with full screen; play/pause, skip, timeline, volume (up to 200 %), sound track and subtitle track menus; keys Space,
  Left/Right (the apps' seek step, 10 s), Up/Down volume, F full screen, Esc leaves full screen, double-click full
  screen. Starts at the saved place, saves every 10 s, on pause, on close and at the end (the shared library, so the
  iPhone gets it through backups/setup). Sound is VLC's own decoding (AC3/E-AC3 included); hardware decoding is VLC's
  default (VideoToolbox). The display stays awake only while playing; the controls hide after 3 s of playing and
  nothing moves while idle. When VLC gives up, the link is checked once and the shared rules decide: retry, a fresh
  link from the source, or the problem panel with the apps' words (Try again, Other sources, Close).
- **Settings:** one-tap on/off, 4K on this Mac, resume, bigger buffer, subtitle size, encrypted DNS, the accounts and
  add-ons.

## What was tested, and how

- **Compiled:** `mac-check.yml` on GitHub's macos-15 runner (Apple silicon), newest Xcode: Release build, unsigned,
  `ARCHS="x86_64 arm64"`. `lipo -info` shows `x86_64 arm64` for the app and for VLCKit.framework; `vtool` shows
  `minos 13.0` for both slices. The iPhone/iPad and Apple TV apps still compile (`ios-check.yml` on this branch).
- **Run:** the same workflow builds Debug, ad-hoc signs it, opens it and takes screenshots: Set up, Settings, Search and
  the player with a public test video (Blender's Sintel trailer, CC BY). The first run's video link was dead (404),
  which showed the problem panel working ("The link has expired"). With a live link, VLC played it on the runner:
  the clock moved, VLC reported its video output on, 854×480, one sound track, and its own video view filling the
  window; pause, the controls and full screen showed in the screenshots.
- **The picture (found and fixed on the runner):** at first the picture was black in every screenshot. VLC's own log
  showed why: it was asked for the "macosx" video output, which this VLCKit 4 build doesn't include ("no vout display
  modules matched with name macosx", "video output display creation failed"), so nothing was drawn; VLC's own frame
  snapshot failed too. The Mac player now asks for VLC 4's macOS outputs (`--vout=samplebufferdisplay,caopengllayer,any`).
  VLC then used "samplebufferdisplay" (an AVSampleBufferDisplayLayer inside the window) with VideoToolbox hardware
  decoding, and the Sintel trailer shows in the window, in full screen and in VLC's own snapshot. So it was a real
  problem, not the runner's screen capture. (The iPhone and Apple TV apps don't set this option; this change is Mac
  only.)
- **Resume start:** with VLC 4's `:start-time` option the Mac's VLC counted time and length from the start point
  (started 20 s in: 5 s of 32 s instead of 25 s of 52 s), which would save wrong places. The Mac player now seeks to the
  saved place once playback has started (confirmed on the runner: 24.5 s of 52.2 s). A stream that stops before that
  seek counts as a failure (retry or problem panel), never as the end (`DesktopStop`), so a dead link on a resumed
  title can't mark it finished or close the window silently. (The iPhone and Apple TV fix is on its own branch.)
- **Quitting and closing:** Cmd-Q saves the place and stops VLC (`applicationWillTerminate`); the player window is
  driven from an object that lives as long as the app, so it still closes at the end of a film when the main window
  was closed. Neither was exercised on the runner beyond compiling.
- **Search, title page, source list:** screenshots with real Cinemeta results for "Sintel", Sintel's page, and its
  source list with only Cinemeta (a catalog add-on) installed, which says no add-on gives streams.
- **Core tests on Linux:** `Core/DesktopPlayer.swift` (keys, volume, the 4K rule, save timing, window title, end or failure when VLC stops) in
  `CoreTests/DesktopPlayerTests.swift`, with all the existing Core tests.
- **Not tried at all:** a real Intel Mac, and macOS 13 itself (the runner is macOS 15 on Apple silicon; Intel only
  compiles and links). A debrid account, a real add-on, AC3/E-AC3 sound, subtitles, Send my setup between real devices,
  importing a real backup, and the App Sandbox (CI runs it unsigned, so without the sandbox; the entitlements are only
  in the file).

## What was left out (not in this test version)

Home rows, Discover, Library pages (watchlist and favourites are kept but have no page), the Cinema Journal and the
other looks, TMDB and Trakt, the Watch tab's own sources (Jellyfin, Plex, M3U, files, links), downloads, saved
moments, pairing and handoff, the sync file, next-episode autoplay, online subtitle search, picture settings,
equaliser, speed, Chromecast, picture in picture, the app icon (no Mac icon set yet), a menu bar Playback menu.

## Notes

- Entitlements (App Sandbox): outgoing network (client), **incoming network (server)**, and user-selected read-only
  files. The server entitlement is needed because receiving Send my setup means this Mac listens on the local network
  (Bonjour `_dipash._tcp`); without it the sandbox blocks the listener. `NSLocalNetworkUsageDescription` and
  `NSBonjourServices` are in Info.plist for macOS 15's local network prompt.
- Screenshot hooks (`-mac-page`, `-mac-play`) exist only in Debug builds.

## Step 3: what shipping a Mac build needs

Marked **[checked]** where it was confirmed from Apple's documentation in this session, **[assumption]** otherwise.

1. **Two ways to ship.**
   - **TestFlight for Mac / Mac App Store.** TestFlight testers need macOS 12 or later, so macOS 13 is fine
     **[checked: Apple's TestFlight tester page]**. Builds must come from Xcode 13 or later **[checked]**. Same route as
     the iPhone builds today, and the build reaches the owner through the TestFlight app on the Mac.
   - **Developer ID download (outside the App Store):** sign with a *Developer ID Application* certificate, enable
     the hardened runtime, notarize with `notarytool` and staple; then a zip or dmg can be opened on any Mac. No
     review, no TestFlight. **[assumption: from Apple's notarization process as generally documented; not re-checked
     here]**. Recommended for the owner only if TestFlight for Mac causes trouble.
2. **Same App Store record.** App Store Connect can add a macOS platform to an existing app ("Add Platform"), with the
   same bundle id, so the Mac app becomes a universal purchase with the iPhone/iPad/Apple TV app; this works for a
   native AppKit/SwiftUI app as well as Catalyst. Once two platform versions are approved it can't be separated again.
   **[checked: App Store Connect Help "Add platforms", Apple's universal purchase page, an Apple DTS answer on the
   forums]**. The App ID `com.dipash.app` must allow macOS **[assumption: explicit App IDs cover all Apple platforms
   since universal purchase; check in Certificates, Identifiers & Profiles]**.
3. **Signing for the App Store / TestFlight.**
   - Provisioning profile type **MAC_APP_STORE** for `com.dipash.app` **[assumption: the App Store Connect API's
     profile type name; not re-checked]**.
   - Certificates: **Apple Distribution** (signs the app; the same type as for iOS/tvOS) and **Mac Installer
     Distribution** (signs the .pkg that is uploaded) **[assumption]**. A Mac upload is a signed .pkg made by
     `xcodebuild -exportArchive` with method `app-store` (or `app-store-connect`).
   - App Sandbox is required on the Mac App Store and TestFlight for Mac **[assumption, but long-standing Apple rule]**;
     the entitlements file is already in place (sandbox, network client, network server, user-selected read-only).
     Keychain items work inside the sandbox.
   - `ITSAppUsesNonExemptEncryption = false` is already in the Mac Info.plist, as on the other apps.
   - A Mac app icon (an `AppIcon` set with Mac sizes) is needed before upload **[assumption: App Store validation
     rejects a Mac app without one]**.
4. **Only the owner can do:** add the macOS platform to the app in App Store Connect; create (or allow the workflow to
   create) the Mac App Store profile and the Mac Installer Distribution certificate; check the App ID allows macOS;
   add themselves as a Mac tester; install the TestFlight app on the Mac (macOS 13 is enough); then start the build.
   A workflow that signs and uploads (like `ios-testflight.yml`) has not been written: it needs the owner's go-ahead,
   and the signing name and team id must stay out of the public logs.
5. **Unknowns to settle on the real Mac first:** VLCKit 4.0.0a26 (pre-release) on an Intel Mac with macOS 13 (it
   says minos 11.0, but has only been run on Apple silicon), AC3/E-AC3 sound, and the App Sandbox with VLC's network
   access.
