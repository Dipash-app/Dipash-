# Dipash for iPhone and iPad — development status

## Planned for batch 3 (not started)

From iPad/iPhone testing of 0.4.0–0.5.0:
- One-tap Play: no "looking for the best file" screen; no source name (TorBox, Real-Debrid…) in the player's top-left corner.
- iPhone streams start much slower than on Android: look up streams when a title page opens, start resolving the link early, and tune the player's network buffer.
- Real Picture in Picture for every file, not only the Apple player.
- Settings page to choose the one-tap order (services, quality, size limit, REMUX/4K rules), with the current order as the default.
- Cast photos are missing.
- IMDb, TMDB and other rating badges in colour, as on Android.
- Player controls to match Android.
- The Details button on Home's top banner shows only the ⓘ icon, as on Android.
- Continue watching on Home uses portrait posters like the other rows, with the progress bar and time left kept.
- Plus the batch 3 items already planned.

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
