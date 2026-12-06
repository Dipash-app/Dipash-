# Dipash for iPhone and iPad — development status

## PiP test build (branch ios-pip-test)

### 0.6.91: fix attempt after device test
- Owner's test of 0.6.90 on a device: no PiP at all (no PiP button, and leaving the app didn't start PiP). That means VLC never handed the app its PiP window. The cause isn't known yet: the code matched VLC's design when read side by side with VLC's source.
- Change: the drawable given to VLC is now a plain object that puts VLC's video view into the player's view, the same shape as VLCKit's own PiP example and VLC for iOS (0.6.90 gave VLC the SwiftUI-hosted view itself).
- Diagnostic (test build only): the PiP button is always shown on the VLC player. When VLC hasn't set PiP up, tapping it shows a report (device PiP support, whether VLC added its video view, and VLC's log lines about the video output it picked) with "Copy report", plus "Open in Apple player" when that player can play the file. VLC logs at debug level only for the first 90 seconds of a video, then warnings only.
- Encrypted DNS fix (owner saw "OpenDNS couldn't be reached" and ~30 s stream starts): before, encrypted DNS was switched on first and then checked, so for up to ~14 s every add-on, debrid and artwork lookup waited on a resolver that wasn't answering. Now the phone's own DNS stays on while the resolver is asked a real DNS question, and encrypted DNS is switched on only once it answers. The check runs again when the network changes. Whether this removes all of the 30 s isn't known: VLCKit 4 (alpha) and slow add-ons may add to it. This fix should also go to main.
- Title logo fix (owner's screenshot: the title text showed through the logo on the title page): the text name is the logo's stand-in while it loads, and it stayed under the see-through logo afterwards. It now goes away once the logo has loaded (title page and Home banner). Should also go to main.
- Owner's screenshots: on the person page the filmography years wrapped ("202" / "6"); the year column is now one line and as wide as "2026"/"Soon" at the current text size, so the rows line up. Title and person pages had a dark band at the top: the top bar is now see-through there (and iOS 26's edge blur is off), and the title page's backdrop reaches up under the status bar and back button. Should also go to main.
- iPad landscape: title and person pages stayed portrait-width (a centred column with dark sides) after rotating. Their width is now measured from the screen and follows rotation. Should also go to main.
- Not tested on a device.

A separate test build with real Picture in Picture for every file VLC plays (MKV included), not only the links Apple's player can open. Not for the App Store build yet; not tested on a device.

What changed:
- Player library: MobileVLCKit 3.6 → VLCKit 4.0.0a26 (Podfile `pod 'VLCKit', '4.0.0a26'`, `import VLCKit`). VLCKit 4 is pre-release (alpha): expect rough edges, and check playback, subtitles and sound before trusting it.
- The video view is VLC's picture-in-picture drawable. Once the first frame is on screen, the PiP button in the player starts VLC's own PiP (tap again to bring it back); the Apple player hand-off is only offered while VLC's PiP isn't ready. Leaving the app while a video plays moves it into PiP by itself (VLC turns on iOS's automatic PiP; the view asks for it too). PiP has play/pause, ±skip and a timeline.
- Player code ported to VLCKit 4: tracks are VLC 4 track objects (picked by position in the list, language added to the name when VLC's name doesn't say it), the equaliser is VLC 4's equaliser object, Fill uses VLC 4's "fit the larger side" instead of a crop string, Playback info reads the selected tracks and VLC 4's statistics, and the end of a file is detected from VLC 4's Stopped state (VLC 4 has no Ended state). Subtitle size moved from the removed relative font size to VLC 4's subtitle text scale (same four sizes).

Dropped or changed:
- Nothing user-visible is removed. Frame capture is skipped when there is no picture (VLCKit 4 would otherwise crash).
- Core (the Linux-tested logic) is unchanged.

## 0.6.0 — batch 3: parity with Android (bug fixes, player, Home and title pages, Discover, sources, Watch tab)

Built from the iOS-vs-Android checklist (ios/PARITY.md). Not yet tested on a real device. Core logic is covered by 509 Linux tests; the screens are only checked by the Codemagic build.

Fixes:
- Cast photos: images retry (1.5 s up to 15 s) and survive page redraws; initials show underneath.
- Faster start: streams are looked up when a title page opens (kept 10 minutes); one-tap decides 2.5 s after the tap; the TorBox ready-check no longer holds up other add-ons; the player starts with 1.5 s buffered (8 s on Large).
- Add-on request headers reach the player (VLC sends User-Agent and Referer only; Playback info lists any it couldn't send).
- Backups use Android's format, so either app restores them; add-on addresses only when you choose; restoring merges instead of replacing.
- Cream subtitle colour added and kept when settings move between devices.
- Encrypted DNS falls back to the phone's DNS when the resolver can't be reached.
- Trakt shows signed out when Trakt signs you out; sync-file errors are shown.
- Discover no longer goes empty when a filter changes mid-load; add-on addresses with ?query install correctly; switched-off add-ons are listed and can be turned on; debrid account pages show errors with Try again.
- Clear library includes favourites; the remote uses your seek step and has ±10 min.

Your items:
- No "finding the best file" screen (the Play button spins; a small bar shows only while a torrent downloads or a link is replaced); no source name in the player's title.
- Coloured rating badges (IMDb and TMDB without an MDBList key); icon-only ⓘ on Home; portrait Continue watching with S/E tag and time left.
- One-tap order in Settings → Play button → Order: your own order of services and qualities, and switches for REMUX, 4K and WEB on Real-Debrid. Never over 10 GB. Dolby Vision-only files are never picked (VLC can't show their colours).

Player: gestures (swipe to seek, hold for 2×, brightness/volume, pinch zoom, double-tap, two- and three-finger taps, swipe-down action), screen lock, subtitle and audio timing, picture modes, speed presets/slider/remember, Cinema Tools (Time Machine, A-B repeat, Frame Explorer, chapters, stats), Who's in this, age plate, Invisible Assistant, lock-screen/Control Centre/headphone controls, pause when headphones disconnect, equaliser presets and bass, next-episode at the credits (countdown off by default).

Home and title pages: hero with series and TMDB trending, Continue Series, Tonight's pick, Because you watched, Picked for you, New This Year, All-Time Greats, add-on catalog rows, loading placeholders; title page logo, meta line, visible favourite, trailer (YouTube), season info, TMDB episode details, Universe Navigator, makers row; Person page facts, Known for, dated filmography; Cinema passport; themes (Obsidian, Midnight, Lumière, Auto) and six accents; Manrope and DM Serif Display fonts; Safe Story Mode hides spoiler pictures.

Discover and sources: streaming services by region, moods, decades, languages, New this year, Best of the year/decade, genre with year; sources list with add-on chips, coloured badges, debrid banner, inline progress and errors; add-on logos, descriptions, on/off; Real-Debrid sign-in with a code; Use for torrents.

Watch tab: M3U playlists with TV guide, Jellyfin (with Quick Connect), Emby, Plex, WebDAV, with progress reported to the server and server intro/credits markers.

Not done, and why:
- SMB: iOS has no SMB client; the available library has a licence that's a problem for the App Store.
- Google Cast: not added yet; it needs Google's SDK and can't be checked without building.
- Real Picture in Picture for every file: needs the newer player library (VLCKit 4, pre-release); planned as a separate test build.
- Server logins for Jellyfin/Emby/Plex/WebDAV are put in the video address for VLC (it can't send other headers); they stay in memory only.
- Timeline preview pictures, colour adjustment and live subtitle restyling are not on iOS yet.
- The poster zoom transition needs iOS 18.

## 0.5.0 — batch 2: Trakt, your devices, remote and Handoff, subtitles, sound, sleep timer, Moments, favourites, recommendations

Not yet tested on a real device. Core logic is covered by 204 Linux tests; the screens are checked only by the Codemagic build.

Done:
- **Trakt**: sign in with a device code, using your own Trakt app (client ID and secret, kept in the Keychain). Playback scrobbles start, pause and stop. Watchlist changes and "Mark watched" go up to Trakt; Trakt's watchlist and watched history come down on demand and every 6 hours while the app is open. Tokens refresh a day before they expire.
- **Your devices** (Settings → Sync & backup): Connect on/off, paired devices with Sync now, Remote and Forget, nearby devices to pair with a code, and a page to let another device pair with this one. Paired devices sync every 15 minutes while the app is open. Works only on the same Wi-Fi, with Connect turned on and the app open on both devices.
- **Phone as remote**: play/pause, ±10 s, a seek bar and Stop for what a paired device is playing.
- **Handoff**: "Continue on another device" in the player moves playback to a paired device at the same position; the other device asks before it plays.
- **Subtitles**: search online (OpenSubtitles with your own API key, plus subtitle add-ons), ranked by language and how well the release matches. Font, edge (outline, shadow, box, none) and position settings. Line spacing is not offered: the player cannot change it.
- **Sound**: Dialogue Focus (an equaliser that lifts voices) and Surround for headphones. The headphone effect only changes surround tracks; stereo sounds the same.
- **Sleep timer**: 15–90 minutes, at the credits, or at the end of the video; the sound fades over the last 30 seconds.
- **Moments**: save the current frame and position from the player, add a note, and play from it again in Library.
- **Library**: Favourites alongside the watchlist, an All / Films / Series filter. Favourites sync with backups and paired devices.
- **Recommendations**: "Recommended" and "More like this" rows on title pages (from TMDB).
- A + button (✓ once added) on Home's top banner and on title pages adds the title to your library.
- Fixes from 0.4.0 testing: the black strip at the top of Home (the Dipash name now shows over the picture); genre tags on title pages open a list of popular titles in that genre; title pages no longer run wider than the screen on iPad.

Still limited:
- Picture in Picture only works with the Apple player, as in 0.4.0.
- Trakt, devices and remote need setup by you; nothing is turned on by default.

## 0.4.0 — batch 1: encrypted DNS, AllDebrid and Premiumize, PiP and AirPlay, skip intro, ratings

- **Encrypted DNS** (Settings → Network): OpenDNS (default, as on Android), Cloudflare, Google or the phone's own.
  Applied app-wide with iOS's privacy context (`requireEncryptedNameResolution` with a DNS-over-HTTPS fallback
  resolver and its fixed addresses), so add-ons, debrid services, TMDB, MDBList and artwork are looked up over HTTPS.
  Limits, stated plainly: if the iPhone already has an encrypted DNS profile, iOS keeps using that one; and the video
  player (VLC) makes its own connections, which may still use the phone's DNS for the video itself.
- **AllDebrid** (API key, or sign in with a PIN approved on alldebrid.com) and **Premiumize** (API key), in
  Settings → Streaming, kept in the Keychain under the same names as Android (`ad_key`, `pm_key`). Torrents go
  TorBox → Real-Debrid → AllDebrid → Premiumize; streams an add-on labels [AD]/[PM] use that service. Premiumize
  answers which torrents it already holds, so it counts for "ready now" when TorBox isn't connected. Diagnostics checks
  both. One-tap Play's order is unchanged (TorBox, then Real-Debrid; never REMUX, 4K or over 10 GB).
- **AirPlay**: an AirPlay button in the player sends the sound to AirPlay speakers and TVs.
- **Picture-in-picture**: VLC 3 (MobileVLCKit) has no picture-in-picture, so for links Apple's player can open
  (MP4, MOV, M4V, HLS) the player shows a PiP button that continues the video in Apple's player at the same spot,
  with picture-in-picture (also when you leave the app) and full AirPlay video. Closing it hands the spot back to
  VLC. MKV and AVI files can't be opened by Apple's player, so the button isn't shown for them.
- **Skip intro / recap / credits / preview**: read from the video file's own chapter names (Intro, Opening, OP,
  Recap, Credits, Ending, Preview…), only where they make sense (intros near the start, credits near the end).
  Files without such chapters show no button: nothing is guessed. (Android also reads Jellyfin and Plex markers;
  those servers aren't on iPhone yet.)
- **After-credits alert**: with a TMDB key, films TMDB marks with a scene during or after the credits show
  "★ Stay · scene after the credits" near the end (at a "Credits" chapter, else 6 % before the end, 3–9 minutes),
  and the title page says so too.
- **MDBList ratings** (Settings → Metadata → MDBList, your own key): IMDb, TMDB, Rotten Tomatoes, Audience,
  Metacritic, Letterboxd, Trakt and MyAnimeList scores in a row on title pages, formatted as on Android. Scores (never
  the request, which carries the key) are kept on the iPhone for 7 days; the key is never shown in errors.
- **Age ratings** with a TMDB key: India first, then the US, then the UK (films prefer the theatrical rating), with
  the board's reasons, borrowed from another country when the chosen board lists none. Fetched in the same TMDB
  request as the cast, so no extra request.
- Checks: core tests 148 of 148 on Linux (MDBList parsing and formats, age-rating choice, after-credits keywords and
  timing, chapter-based skip segments, which links Apple's player can open, DNS setting defaults, AllDebrid's file
  tree). Not yet tried on a real iPhone: the DNS switch, the AllDebrid PIN, the Apple player hand-off, AirPlay, VLC's
  chapter list.

## 0.3.0 — set up from another device, key vault, Directors & makers / Cast

- **Dipash Connect on iPhone and iPad**, compatible with Dipash for Android: the same pairing (6-digit code, P-256,
  HKDF, AES-GCM with counters), frames and requests, using Network.framework (Bonjour `_dipash._tcp`) and CryptoKit.
- **Set up from another device** (Settings → Sync & backup): shows a code; a device that's already set up (Android,
  iPhone or iPad) sends keys and logins, add-ons, settings, library and history. **Send my setup to another device**
  does the reverse. Accepted only while the screen is open (10 minutes). Keys the iPhone doesn't use yet (Trakt, Plex,
  Jellyfin, …) are kept in the Keychain and passed on later. Paired Android devices can also sync library and history.
- **Sync file and key vault**: the same encrypted file as Android (PBKDF2 210,000 rounds, AES-256-GCM) in a WebDAV or
  Nextcloud folder or the user's own Dropbox app folder; optional "Include keys" for keys, add-ons and settings,
  newest change wins. Syncs when the app opens, at most every 15 minutes.
- Key names now match Android (`rd_access`, `tmdb_key`; older names are moved over on first start). A Real-Debrid
  sign-in from Android (device sign-in with a refresh token) is renewed by itself when its token runs out.
- Backups from Dipash for Android restore here (library, history, settings, add-ons).
- Details: **Directors & makers** in one row, **Cast** in another.
- Checks: core tests 111 of 111 on Linux with swift-crypto, including byte-for-byte vectors made by Android's crypto
  (key agreement, code, keys, a sealed message, PBKDF2, a sync file). Interop: Android's real Connect code and this
  code paired and sent setups both ways over TCP. Not yet tried on a real iPhone: Bonjour discovery, the Local Network
  permission prompt, the Dropbox sign-in.
- Export compliance stays "no non-exempt encryption": only Apple's CryptoKit is used, to protect the user's own data.

## 0.2.1 — refused links

- When a stream from an add-on or debrid service fails to play, Dipash fetches a fresh link for the same source
  (add-ons are asked again, which matters for AIOStreams), and if that fails, plays the next good source by itself.
  Failed sources aren't picked again for that video; when none is left the sources list opens. VLC doesn't report
  the server's answer, so this applies to any failed link, not only 400. Core checks: 63 of 63.

## 0.2.0 — Android layout, Discover, Watch, TMDB, all settings sections

### Changed after testing 0.1.0 on iPad
- Pictures can no longer widen the page: the Home page was cut on the left and titles were off-centre.
- Home: the top is now a carousel of 8 films that slides every 7 seconds (Settings → Appearance can turn sliding
  off) and can be swiped. It pauses while a film plays or the app is in the background.
- When a film has no wide background picture, its poster is used (Continue watching showed a grey box).
- Details: the tab bar hides, the picture is anchored at the top so faces aren't cut.

### New
- Five tabs like Android: Home, Discover, Watch, Library, Settings.
- Discover: a poster grid straight away; menus for Films/Series, list (Popular, Top rated and the catalogs of installed
  add-ons), genre and year; more loads as you scroll. Search finds films and series, and people with a TMDB key.
- Watch: open a video from Files, play a link, Recently played with where you stopped.
- Episodes: a Sources button on every episode (long-press also offers it).
- Cast & crew as boxes. With your TMDB key (Settings → Metadata, kept in the Keychain) they have photos and open a
  person page with biography and filmography; films there open their details.
- Player: speed menu, double-tap left/right to seek, seek step from Settings, next episode button and an 8-second
  "Up next" countdown, audio and subtitles chosen by your languages, remembered per film or series.
- Settings sections like Android: Appearance (Safe Story Mode, carousel), Streaming (add-ons, TorBox, Real-Debrid,
  One-tap Play on/off, largest file 5/8/10 GB), Language (audio, dubbed fallback, subtitles, turn on automatically),
  Subtitles (size, colour, box, bold, with a preview), Sound (loudness boost, night mode, remember tracks), Player
  (seek step, double-tap, resume, next episode countdown, buffer), Metadata (TMDB), Sync & backup (backup file and
  restore on this device; keys never included), Privacy (clear history, watchlist, tracks, cache), Diagnostics
  (checks the catalog, each add-on and service), This device.

### Not on iPhone yet (Android has them)
Network/DNS, Sync with the Android app and Trakt, Dipash Connect, OpenSubtitles search, equaliser and Dialogue
Focus, picture-in-picture, gestures for brightness/volume, AllDebrid, Premiumize, Jellyfin/Plex/Emby/WebDAV/SMB and
playlists in Watch, TV, Cast, Moments and the other 2.x features, TMDB service/region filters in Discover.

### Tested
- Core logic: 61 of 61 checks pass on Linux (settings defaults, the 10 GB cap, track language matching, one-tap
  language and size preferences, add-on catalogs, Discover addresses, TMDB credits and person parsing, recent videos).
- Screens and the player are compiled and checked on Codemagic and on the user's iPad; they can't run on Linux.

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
   using the App Store Connect integration "CODEMAGIC" and the secure variable
   `CERTIFICATE_PRIVATE_KEY` in the environment group `dipash_signing`.
3. `xcode-project build-ipa`, then the build goes to TestFlight.

Core tests on Linux:
`swiftc -swift-version 5 -o coretests Dipash/Core/*.swift CoreTests/main.swift && ./coretests`
