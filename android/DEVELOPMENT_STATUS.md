# Development status

_Last updated: 2.13.3 (TV side menu from every page). Newest sections are the version headings below; the summary lists further down are older._

## 2.13.21 (versionCode 78; owner said "Build with the magazine look on for new installs"): Cinema Journal on for new installs (phones and tablets)
Built from 0340ef0 by the key window (phone and -noai, permanent certificate): 1044 tests, 0 failures. The dice stays on Home as in 2.13.20. Tablets keep the classic look (the 600 dp limit stays, owner told). Not yet tried by the owner on a phone.
Owner: "Build with the magazine look on for new installs". No version bump yet (the key window makes it 2.13.21 / 78).
The theme dice stays on Home as in 2.13.20 (the fe05e72 removal was reverted at the owner's choice, eb08d12).
- **Who gets it**: a genuinely new install on a phone or tablet starts with the Journal on (its Ink colours). Anyone updating keeps
  exactly what they see: the `?: false` default is unchanged, so an updater who never touched the switch (key missing) stays classic,
  and on/off stay as they were. TVs are unchanged. Tablets get the key, but MainActivity still draws the Journal only below 600 dp
  smallest width (not offered on tablets, as before), so a tablet looks classic and a folded foldable shows the Journal.
- **How it's decided** (`core/data/settings/FirstStart.kt`, `SettingsRepository.decideFirstStart`): once, in the first settings read of
  the process, before the first value reaches the screen, off the main thread. If the settings store is empty and has no
  `first_start_decided` marker, and there's no sign of an earlier install (no look copy in `dipash_look`, and not "updated since
  install with a library database"), the Journal key is written as on (not on TVs). The marker is written on every device the first
  time, so the question is never asked again; turning the Journal off writes false and sticks across restarts and updates.
  Clear data counts as a new install. Android's Auto Backup is on (no `allowBackup`/`dataExtractionRules` in the manifest, so the
  default), so a reinstall it restored has the old settings back and the restored choice wins.
- **No flash, no slower start**: a returning user's first frame still comes from the look copy at once. With nothing copied yet (a new
  install's first start), `FirstLookGate` (MainActivity) draws nothing over the dark window background until the settings answer,
  which is the same first DataStore read Home needed anyway, now with the decision in front of it; no extra read and no disk work on
  the main thread.
- **Backups unchanged**: the Journal never travels in a backup, the sync file or Send my setup (this device only), so a restore keeps
  this device's own value and a file without it doesn't turn it on (tested).
- Preview: `NewInstallPreviewShotsTest`, the first Home a new phone user sees (no keys, no add-ons, no history, dark, 411x891 dp, real
  Home view model with sample catalogues) and the rest of the page a screen at a time (pictures only with recordRoborazziDebug).
- **Untested on a device** (fresh install, Clear data, Auto Backup restore, a foldable): only Robolectric tests.
- Tests: 1044, all passing (plain run; +12: `NewInstallJournalTest` 11, `NewInstallPreviewShotsTest` 1).

## 2.13.20 (versionCode 77; owner said "Build when dice is ready"): Theme dice on Home
Built from ca9fefd by the key window (phone and -noai, permanent certificate), together with the Daily Edition fix and the licence notice: 1032 tests, 0 failures. Not yet tried by the owner on a phone.
Owner: "Wait, the theme dice like Audioyam can be there on home screen". Phones only; the TV homes don't show it.
- **Where**: Journal Home, a small die in the accent colour at the end of the "Dipash." line beside the date; classic Home, top right
  beside the DIPASH wordmark, white on a soft dark disc so it reads over the brightest cover, below the status bar. 48 dp target; spoken
  as "Theme dice", "Roll a random theme", long-press "Back to the previous theme".
- **What**: the same dice as Settings → Appearance, now one shared piece (`core/design/components/ThemeDiceUi.kt`: `rememberThemeDice`,
  `ThemeDiceButton`, `ThemeDiceMessage`, `DiceIcon`) used by both. A tap rolls a random readable look at once and names it with Undo
  (about 6 s); Undo or a long-press brings back the look, accent and the exact Journal palette. With the Journal on, a roll switches it
  to "Your theme" so it shows (same `SettingsRepository.chooseLook` / `restoreLook` writes as Settings). The Settings row looks the same.
- On Home the message floats over the page above the bottom bar (and the system's bar), so nothing moves down.
- **Kept**: a roll only changes colours. MainActivity re-themes by recomposing (no recreate), the Journal/classic choice doesn't
  change, and `HomeViewModel`'s settings flow is `homeLayout` with `distinctUntilChanged`, so no reload, the same daily film and the
  same scroll position (tested on both Homes).
- Masthead: the date wraps to two lines (then ellipsis) instead of running into the name or the die (360 dp, 1.3x text, "Wednesday,
  30 September" tested). One quick turn of the die on a roll, none with the system's animations off; nothing moves while idle.
- **Untried on a device.** Previews: `HomeDiceShotsTest` (Journal and classic before/after a roll, a bright cover, 360 dp at 1.3x;
  pictures only with -Proborazzi.test.record=true).
- Tests: 1032, all passing (plain run; +17: `HomeThemeDiceTest` 10, `HomeDiceShotsTest` 7).

## 2.13.20 (versionCode 77; owner said "Build when dice is ready"): Daily Edition lead changes every day
Owner's report on 2.13.19: "The daily edition movie stays the same". Cause: Home shows the saved copy at once, and every fresh banner
then kept the slide on screen first (`HeroLogic.keepFirst`, there so nothing is swapped under the user). The result was saved again, so
the saved copy's first title led every day; it only changed once that film was finished or became tonight's film. The day-seeded pick
worked but its first title never reached slot one.
- **One lead per calendar day** (the phone's local date), the same all day across reopening and refreshes, another the next day.
- **No visible swap**: a saved copy from an earlier day gets the new lead before it is drawn, chosen from its other banner titles (then
  its popular rows); fresh rows keep it for the rest of the day. With no saved copy, the first fresh pick becomes the day's lead.
- **No repeats**: the last 14 days' leads (date and title id, a few hundred bytes in `files/home/leads.json`, this device only, never sent
  anywhere) are skipped while anything else can lead; finished films, tonight's film and titles without wide art never lead. If every
  candidate led recently, the one led longest ago leads.
- **Left open past midnight**: back in front on a new day, the lead, the masthead date and the edition number change together (the
  masthead now shows the banner's day, `HomeFeeds.day`, not the clock at drawing time), then rows reload quietly. Works offline (the new
  lead comes from what is on screen). A clock or time zone that goes back turns the page too; leads dated after today are dropped.
- Same feed for the classic Home banner and both TV homes. The classic phone banner goes back to its first slide when a new day's lead
  arrives; its other slides keep their order for the opening. The Journal's extra blocks are now asked for the banner's day.
- **Untried on a device**; no preview (nothing new is drawn).
- Tests: 1015, all passing (plain run; +8: `DailyLeadTest`. The first test, a saved copy from yesterday led by A with A among the
  fresh rows, failed on 2.13.19's code before the fix).

## 2.13.19 (versionCode 76; owner said "Build"): "Zoomed trailer" (opt-in; knowingly departs from YouTube's player rules at the owner's request)
The owner was asked "Should I add the 'Zoomed trailer' setting to the Android phone app, knowing it breaks YouTube's player rules?" and
answered "Yes". This one opt-in setting is that exception; the default (normal) mode below still follows YouTube's rules, and every other
provider rule still holds. It is a separate commit and can be reverted on its own.
- **Setting**: Settings → Appearance, under "Silent trailer on title pages", only while that isn't Off; off by default; phones only, this
  device only (not in backups or Send my setup), never on TV. Text: "Fills the top of the page and fades into it, like a cover. The sides
  are cut off and YouTube's controls are hidden. This goes against YouTube's rules for its player, so YouTube could stop trailers from
  playing. Turn it off if you see black strips."
- **What it does**: the cover shows for 5 s as usual. Then the video fills the whole tall header (status bar plus first item, the same
  height, so the title and Watch don't move) from the top edge, behind the status bar, centred both ways: a 16:9 frame 1.35 times the
  header's height, so the black bars YouTube draws for 2.39:1 and 1.85:1 trailers fall outside the window (411 x 891 dp with a 48 dp bar:
  an 853 x 480 dp frame in a 411 x 355 dp window, about 221 dp off each side and 62 dp top and bottom; about half the width shows). The
  first version made the frame exactly as tall as the header, which left about 45 dp of a scope trailer's black bar behind the clock.
  A plain black-to-transparent shade (45% at the top, gone 64 dp below the status bar) keeps the white clock, the back button and the
  label readable on bright scenes. Its bottom 32% fades into the glow. The back
  button stays top left, the mute button sits at the right just above the fade, and a "YouTube" label at the top right opens the trailer on
  YouTube, outside the app. A transparent shield over the video keeps taps from reaching YouTube's hidden controls (the page still scrolls).
  When the trailer ends or fails the player is destroyed and the cover returns.
- **What departs from YouTube's rules**: YouTube's controls hidden (`controls=0`, `disablekb=1`), the player's sides cropped, and our fade,
  buttons, label and shield over it.
- **What stays**: YouTube's official embedded player with the same page, id check, Referer and origin; no stream addresses, no other video
  source, no ad blocking or skipping. Muted start, once, starts only when more than half of the header is visible, Wi-Fi and battery-saver
  rules, stops on Watch, on leaving and in the background, destroyed afterwards.
- **Against black strips**: the WebView itself is larger than the header (negative left and top margins) and its FrameLayout clips it to
  the window with a plain `canvas.clipRect` in `dispatchDraw` (clipChildren alone clips a child to its own bounds), so nothing of the video
  draws outside the header; no outline or rounded clip, no
  CSS scaling, and no scale, alpha, graphicsLayer, offscreen or rounded clip, or shared transition on it or its parents. The fade is a
  sibling above it: the page's own glow painted again into a small picture with an opaque-to-transparent alpha ramp, drawn as is (no
  layer or blend mode), ending exactly in the glow behind, so no line shows. The glow holds still while the trailer plays.
- **Untried on a device**: all of it (YouTube can't be reached from here), including whether YouTube keeps playing it.
- Tests: 1007, all passing (plain run; +7 from 1000: setting default and visibility, zoomed player parameters, size, offsets and bars on
  five phone sizes, three zoomed previews and a scope-trailer preview (`zoomBars`); the normal-mode previews now also check that nothing is
  drawn over the player). Previews: `TrailerPreviewShotsTest` zoomed* and zoomBars.

## 2.13.19 (versionCode 76; owner said "Build"): the tall cover, with the trailer over its blurred self (phones)
Built from 8abf2a0 by the key window (full and -noai, permanent certificate), together with the "Zoomed trailer" setting and the System WebView guard below: 1007 tests, 0 failures. Not yet tried by the owner on a phone.
Owner on 2.13.18 (trailer plays, mute shows, no strips): "It need to be like the this merging seamlessly behind like the other app, not a
box..and initial 5 seconds van show the usual poster/cover of movie, then the trailer starts" and "The upper strip isnt needed either, it
can go behind the notification bar too". Replaces the 16:9 box of 7883c91.
- **Where**: phones held upright (`TallCover.applies`: not TV, width up to 600 dp, taller than wide), every title page, with or without a
  trailer, setting Off, mobile data: all pages match. Tablets, landscape and TV keep their headers. Classic and every Journal palette.
- **Cover**: from pixel 0, behind the status bar and the floating back button, full width, 1.08 times the width tall, fading into the glow
  with a cosine fade over 62% of its height (24 gradient stops, no line). It is a layer behind the list that scrolls with it (the list
  itself starts under the status bar, so nothing in it, the player included, ever goes under the clock). The title starts 80% down the
  cover (lower when the trailer's player and button row need it), on the end of the fade. Picture: a textless TMDB poster (language
  none or "xx"; it rides in the extras request via `append_to_response=images` with `include_image_language=xx,null`, so no extra
  request; it crossfades in only once loaded), else the backdrop cropped to fill, else the poster. Posters are cropped keeping more of their top.
- **Trailer**: the hidden player loads from 1.5 s (Play's prefetch first, as before) and waits, ready, until the cover has had 5 s in
  front (`SilentTrailer.SHOW_AFTER_MS`, new phase `Cued`). Then the back button fades out at the top left, and only after that (200 ms)
  is the player shown, directly under the real status bar inset, full width, 16:9. The cover behind eases (700 ms) into a blurred, 30%
  darker copy of itself (a 10-pixel copy stretched, smoothed once; no RenderEffect), so the status bar area and the space under the
  video show the cover's own colours. The row under the player holds the back button (left) and the mute button (right) on the blurred
  cover. When the trailer ends, fails or is stopped the player is destroyed, the back button returns to the top left and the cover eases back.
  The first item keeps one height in every state (checked in the previews), so the title and Watch never move.
- **YouTube's rules** (this normal mode, the default; the opt-in zoomed trailer in the section above departs from them): unchanged player (official IFrame player, Referer, origin, YouTube's controls). Nothing of ours over it: no fade,
  title, back or mute button; the back button is never over it, even mid-animation (it is gone before the player shows and fades in
  at the top only after the player is gone). No cropping or oversizing. The cover layers are siblings behind the list; the WebView and its
  ancestors have no alpha, graphicsLayer or mask (the easing and the fade mask are on the cover layer only). The more-than-half rule
  is measured on the player's own bounds. A missing System WebView keeps the cover (section below).
- **Checks**: the words on the fade (main and second text, the accent) read at 4.5:1 over the glow's strongest spots with the cover's own
  colours under the title, sharp and darker (`TallCover.guard`; where they wouldn't, the fade ends earlier, at the latest where the title
  starts; until checked it ends there). Status bar icons: light or dark from the cover's top under the bar (darker while the trailer
  plays), via `StatusBarArt.lightIcons`. Watch's bottom in the previews: 508 dp (classic) / 528 dp (Journal) on 411x891 with a 48 dp bar
  and with a 64 dp cutout bar; 464 dp on 360x640 with a 24 dp bar, so no scrolling needed on either.
- **Not tried on a device**: the look on real covers and real status bars, the textless poster choice on real TMDB data, the blur's
  look at full size, the status bar icon switch, and the 5 s timing with YouTube's real ready event.
- Previews: `TrailerPreviewShotsTest` (cover, trailer placeholder, after; classic, Noir, Paper; bright textless poster and dark backdrop;
  360x640; 64 dp cutout). Pure rules: `TallCoverTest`, `SilentTrailerTest`.
- Tests: 1000, all passing (plain run, after deleting probe files; 988 before, +9 `TallCoverTest`, previews 6 -> 9).

## 2.13.19 (versionCode 76; owner said "Build"): the trailer can't crash a page without System WebView
From the key window's review: `TrailerWebView` created `WebView(context)` unguarded, which throws when Android System WebView is
missing, disabled or updating. Creating and setting up the WebView now goes through `TrailerGuard.build`: any failure (not out of
memory) reports Failed, an empty view takes the player's place and the cover stays. Releasing it is guarded too.
Untested on a device (no phone without WebView here). Tests: 988 (+1, `SilentTrailerTest.aMissingWebViewFailsQuietly`).

## 2.13.18 (versionCode 75; owner said "Build for android only first"): silent trailer with a mute button (phones)
Built from 7883c91 by the key window (full and -noai, permanent certificate): 987 tests, 0 failures. Not yet tried by the owner: the trailer playing in YouTube's player, the mute button, whether the old black strips are gone, and the new glow on real covers.
Owner: "What happened to the trailer playing silently on movie page at top background." / "Silent trailor with a mute button, tapping that will give audio too".
- **Where**: phones only (never TV or tablets/landscape). With the trailer allowed, the title page (classic and Journal) puts the back
  button on its own row under the status bar, then a plain 16:9 box, then a row for the mute button; the title starts under that. The list
  stays below the status bar. The box shows the still picture first, so nothing moves when the player takes its place.
- **What plays**: only the studio's official trailer from TMDB (the Trailer button's rule; Cinemeta's trailer is not used), in YouTube's
  official IFrame player inside an Android WebView, muted, once. No stream addresses are read. The page is loaded with
  `loadDataWithBaseURL("https://com.dipash.app/")`, which sets the Referer YouTube asks for, with `enablejsapi=1` and
  `origin=https://com.dipash.app`. YouTube's own controls, links and branding stay (no `controls=0`); only `fs=0` (YouTube's own
  parameter) leaves out the full-screen button, which an embedded WebView can't honour. Links in the player open outside the app.
  Host: www.youtube.com (the documented host; youtube-nocookie.com is not used because the IFrame API pages read today don't document it
  and it couldn't be tried here). Third-party cookies stay off in the WebView (Android's default).
- **When**: about 1.5 s after the page is in front and settled (Play's source prefetch has already started), and only while more than half of
  the box is visible. The player is built hidden (laid out but INVISIBLE, nothing over it); when YouTube reports it ready the still goes, the
  player shows, and only then is it asked to play. So the still lasts until "ready" rather than "playing": YouTube forbids covering the
  player and forbids starting playback before it is visible, so the still can't stay on top until "playing". For the short buffering moment
  YouTube shows its own cover.
- **Stops**: at the end (the still returns and the WebView is destroyed), on any YouTube error (region block, embedding off, removed),
  if it isn't ready in 15 s or playing 10 s after that, if the WebView's renderer dies, when half or more of the box is scrolled out of
  view, when the page goes to the background or another screen opens on top, and when Watch is pressed. Stopped means destroyed, and it
  doesn't come back on that page (also not when coming back to it). Simple on purpose: no pause-and-resume on scroll.
- **Mute button**: under the player at the right edge, outside the box, only while it plays. Starts muted; tapping calls YouTube's
  `unMute()` / `mute()` and switches the icon and its label ("Turn trailer sound on" / "Turn trailer sound off"). Sound follows the phone's
  media volume. If YouTube's own mute control is used, the button follows it.
- **Setting**: Settings → Appearance → "Silent trailer on title pages": Off / Wi-Fi only / Always, default Wi-Fi only (Wi-Fi or
  Ethernet that isn't metered). Battery saver counts as Off. Read once as a page opens. Needs the TMDB key. Phones only, kept on this
  device only like the Journal switch (not in backups or Send my setup). Its text: "Plays the studio's official trailer once, without
  sound, at the top of a title page, in YouTube's own player. A button under it turns the sound on. When a trailer plays by itself, YouTube
  receives viewing data as the page opens. Never in battery saver. Wi-Fi only skips mobile data and hotspots. Kept on this phone only."
- **The old "strips"** (0.9-0.11 drew the WebView inside the shared-element box, faded it in with View alpha, put a gradient with a
  graphicsLayer over it and sized the YouTube frame larger than the view with a CSS scale): the likely cause is WebView content being drawn
  into offscreen layers. Now nothing is on or above the WebView: no alpha, graphicsLayer, fade mask, offscreen clip, shared-element
  transition or gradient, and the frame is exactly the WebView's size with no CSS transform. It is drawn by the window's normal hardware
  drawing with no extra view layer (`LAYER_TYPE_HARDWARE` is itself an offscreen buffer, so it was left off on purpose). The size is fixed.
  The moving glow holds still while the trailer plays.
- **Not tried on a device**: YouTube can't be reached from the build sandbox, so loading, the Referer check, ready/playing events, unmute,
  and whether the strips are gone are all untested. Also untested: whether YouTube reports "ready" for a WebView that is INVISIBLE while
  it loads (if not, the still simply stays).
- Previews: `TrailerPreviewShotsTest` (still in the box and playing with the mute button, classic and Journal, plus the setting row; the
  player area is a placeholder marked "preview only", previews only). Pure rules: `SilentTrailerTest`.
- Tests: 987, all passing (plain run; 968 before, +13 rules, +6 previews).

## 2.13.18 (versionCode 75; owner said "Build for android only first"): a brighter artwork glow
Owner: "In Dipash background glow color always look same faded, dull, and in other app bright glow trickles of the brightest color."
- **Colours by hue, not by average** (`GlowColours.kt`, `pickGlow`): the 24-pixel copy of the artwork votes by hue (24 bins; vivid,
  bright pixels count most; greys, near-blacks and skin tones little or nothing). The winning hue's own colour is the first glow colour;
  the strongest hue at least 45 degrees away is the second if it has a real share. A red, yellow and green cover no longer averages to brown.
  Pictures without colour (black and white films) keep the old average and now stay neutral (before, a grey turned into a reddish wash).
- **Rich shades** (`washTargets`): dark pages (Journal Ink, Noir, Your theme, classic) saturation 0.75-0.95, brightness 0.50-0.62 for the
  first colour, 0.70-0.95 / 0.32-0.46 for the second; light pages 0.70-0.90 / 0.70-0.85. The Journal's 80% / 68% lean toward the page is gone.
  Your theme still mixes in the theme's own colour (Forest and Violet stay apart).
- **Two clear pools** over a gradient: one at the top left under the picture, one at the right edge halfway down, each drifting slowly
  across and down on its own cycle. Battery rules unchanged: 10 fps; still while scrolling, after two minutes, in the background, with
  animations off; always still on TV.
- **Readability guard** (`glowGuard`): the glow is turned down in steps of 0.05 (on dark pages the first colour first, then the second)
  until the main text and the second text read at 4.5:1 on the brightest spots. Over a glow (`GlowInk`, on the title page, Journal home,
  Beyond the Frame and the classic home) the second text and the brass kickers lean 35% toward the text colour; brass buttons keep their colour.
  Rating numbers on light pages are checked against the glow's darkest spot.
- Previews: `GlowPreviewShotsTest` (five drawn covers in Ink, Paper and Noir; pictures only with -Proborazzi.test.record=true).
- **Untested**: on a phone (only rendered in the test sandbox); how real covers pick (only drawn covers and pixel tests); TV screens get
  the new colours and guard but not the leaning words, so their glow is turned down a little more. Brass kickers are leaned but not part of
  the guard: on the brightest spot they can sit near 4:1 on Ink.
- Tests: 968, all passing (plain run; 953 before, +12 glow colour tests, +3 preview pages).
- **Two builds of 2.6.0 (owner: "Build both").** The normal build has Ask the Movie. The build made with `./gradlew assembleRelease -PnoAsk` (version name "2.6.0-noai") leaves Ask the Movie and the whole ML Kit library out, so nothing is sent to Google; Find a line is in both. Same package and version code, so either installs over the other. The choice is in `app/src/ask` (real) and `app/src/noask` (no AI); the player only sees `AskStatus`.

## Build status
- `assembleRelease`: passes (JDK 21 locally, JDK 17 in CI)
- Unit and screen-render tests: 290, all passing (`recordRoborazziDebug`), plus an Android ↔ iPhone interop test
  (InteropTest, run together with the iOS CoreTests in interop mode; skipped in normal runs)
- Not yet tested on a physical device by the developer: the build sandbox has no emulator.

## Implemented (working, not placeholders)
- **Design system**: Obsidian Cinema tokens (three themes plus Auto, six accents), typography scale, spacing, shapes, adaptive phone/tablet spacing, components (Artwork with graceful fallback, PosterCard, BackdropCard, PosterRow, Pill, Segmented, EmptyState, ErrorState, Shimmer, SettingsCard)
- **Edge-to-edge** done properly: artwork goes under the status bar; text and controls respect system bar insets; status-bar icon colour follows the theme and screen
- **Bottom navigation**: Home, Discover, Watch, Library, Settings, with state kept per tab
- **Home**: auto-advancing cinematic hero (logo artwork, meta, Details, Watchlist), One film tonight (from 2.13.16, in Tonight's Pick's place: one unwatched film from the watchlist or favourites, kept for the evening), Your Watchlist, Trending Movies, Trending Series, New This Year, All-Time Greats; loading skeletons and an offline error state with retry
- **Discover**: debounced search (movies and series), Movies/Series switch, Mood Cinema (6 moods mapped to genre blends), Popular / Top Rated / New, genres, decades. Every entry opens a paginated grid.
- **Details**: backdrop, logo, meta, overview, genres (tap to browse), director, writers and cast, trailer (opens YouTube), watchlist and favourite toggles, seasons and episodes with thumbnails and air dates
- **Library**: Watchlist and Favourites with All/Movies/Series filters, stored in Room
- **Settings**: theme (Obsidian/Midnight/Lumière/Auto, shown as preview tiles) and accent, persisted with DataStore; metadata provider info; privacy statement; clear library (with confirmation); about; a read-only "Coming next" list
- **Metadata**: Cinemeta behind the `MetadataProvider` interface, with lenient parsing and HTTP caching

## Product rules (from the user)
- **Fast**: instant app, instant Play. **Beautiful UI**. **Good on battery.** Every change is checked against these three.

## Working rules (from the user)
- Build and test in the session; commit locally; send the APK and a source zip (with git history) after every build.
- Push to GitHub only once every 4–5 builds, so CI runs rarely. Focus is phones (Android, then iPhone); TV resumed in 2.4.0 at the owner's request ("Build both").
- Signing: from 1.9.2 every APK is signed with one permanent release key (certificate SHA-256 2adb059b…a108, alias
  dipash). The key and its passwords are kept outside the repository (the user has a copy; a new session needs it
  uploaded, then it goes in ~/.gradle/gradle.properties as SIGNING_*). CI uses it once the four SIGNING_* secrets
  are added to this repository; until then CI builds use a throwaway key and won't install over these.

## 2.13.17 (versionCode 74; owner said "Build"): TV, the top of a page comes back when you go up
Built by the key window from e39b3ac: 953 tests, 0 failures, 0 errors, 0 skipped. Both APKs (full and -noai) are signed with the permanent certificate, and the -noai APK has no ML Kit.

Not yet tried with a real remote: going down and back up on Beyond the Frame, Watch and the Collection shelf (the top should come back whole), and holding Down through a page's first row (it should not jump to the top).

- **Owner (Google TV, Journal on):** after scrolling down, the top cover couldn't be brought back; only what is under it showed.
- **Cause:** a page whose top (a cover picture or a heading) can't take the remote. Going up stopped at the first row of buttons, the page scrolled just enough to show them, and the top stayed above the screen. Seen on Beyond the Frame: its cover never came back once you had gone down the chapters.
- **Fix:** when the remote lands on a page's first row of buttons, the page goes back to its very top. That's Beyond the Frame's "In this issue" chapters, Watch's tiles, and the Collection shelf's filters. Journal Home and title pages already did this; tests now hold them to it too. The scroll waits a moment (40 ms) after the move and is called off if the remote has already moved on (a held button, or a slow TV taking two presses together), so the page never jumps to the top under a card further down. The title page's row-to-top moves work the same way: a newer move cancels one still waiting.
- Tests: `TvJournalPagesTest` (Beyond the Frame, a film's and a series' title page, and the called-off scroll) and `TvJournalTest` (Journal Home): down the page, back up, and the top is where it started.

## 2.13.16 (versionCode 73; owner said "Build"): Discovery
Built by the key window from bf7e8cc: 948 tests, 0 failures, 0 errors, 0 skipped. Both APKs (full and -noai) are signed with the permanent certificate, and the -noai APK has no ML Kit. Contents are in the three sections below: ready-made Home rows, One film tonight, and Popular films from your country.

Not yet tried on a real device:
- the nine Cinemeta ready-made rows with real data (that each list returns what its name says);
- TV focus with a real remote (rows changing under focus, One film tonight's Another, the country list);
- the country row with a real TMDB key;
- One film tonight across a real evening (kept after a restart, a new film after 5 am, Another's count).

## 2.13.16: Ready-made Home rows (Discovery a)
- **16 rows, all off by default** (the 16th is Popular films from your country, below), added and removed in Organise Home rows. Each has a one-line description and names its source. Once added, a row can be moved, renamed or hidden like any other, and is kept in backups and Send my setup (it's part of the Home layout). A new row goes at the end of Home.
- **No key needed (Cinemeta)**: Top-rated comedies, Popular thrillers, Top-rated animation, Top-rated science fiction, Top-rated documentaries, Popular horror, Popular family films, Popular crime series, Top-rated series. "Top-rated" is Cinemeta's IMDb-rating catalogue and "Popular" its popular list; a test holds each name to its catalogue. Neither this container nor the key window can reach Cinemeta, so **the nine Cinemeta rows need one check on a real device** (that each genre list returns what its name says).
- **With the user's TMDB key**: Under 90 minutes, Well loved, little seen, Best of the 1990s, Best of the 1980s, Based on a true story (TMDB keyword), Limited series. Without a key, the Add button reads "Add, needs key", and an added row says it needs a key on Home (with a way to Settings) instead of showing empty. Adding a key asks those rows again.
- **Speed**: a row loads only once its place on Home is composed (on or near the screen), and is kept on the phone for a day (`cache/ready-rows`, up to 60 titles; TMDB rows read three pages, so up to three calls a day each; if a later page fails, the row shows what the earlier pages gave and asks again next time instead of keeping a short row for the day). Rows that are hidden or not added are never asked for. Offline, a row shows what it kept; with nothing kept it says it couldn't load.
- **Trying again**: a row that couldn't load, or needed a key, is asked again when the network comes back (once the connection is confirmed to reach the internet, once per return), when a key is added, and on refresh, including while it is on screen. A row still loading keeps its one request.
- **No repeats**: a row leaves out titles Home already shows (banner, One film tonight, built-in and add-on rows, earlier ready rows, and the Journal's Unexpected Pick). Titles are matched by name and year, across Cinemeta and TMDB ids. A row left with fewer than 6 isn't shown and takes no space; Organise Home rows then says "Hidden for now: its titles are already on Home."
- **TV focus**: when the focused card goes away (a "Loading…" card replaced by posters, or a row hidden for repeats), the remote moves to the same place in that row, or to the next row, in both TV looks. It moves only if the rows held the focus at that moment: with the remote in the side menu, rows changing behind it leave the focus there.
- **Every look**: classic and Journal on the phone. On TV, the standard TV rows; a row that needs a key or couldn't load is a card the remote can reach (OK on the key card opens Settings). Nothing animates.
- Tests: `ReadyRowsTest` (37, shared with the country row) and `ReadyRowsShotsTest` (previews).

## 2.13.16: One film tonight (Discovery b; owner said "Replace")
- **It replaces Tonight's pick** in its row and place (same row id), so a user who moved, hid or renamed Tonight's pick keeps that. Organise Home rows names it "One film tonight". The old card, its top-rated series request, its saved copy and its code are gone. It's on TV too now (both TV Homes), as a row; on a TV with a saved layout it starts at the end of Home, where Organise can move it.
- **One film, films only, from the user's own lists**: the watchlist first, then favourites. Left out: films finished, marked watched by hand or imported from Trakt (the play history), films ever played to the end here even if started again since (the finishes record), and films part-watched in Continue watching. Films from TMDB ("tmdb:movie:…") count the same way; episodes never do. Marking a film not watched by hand makes it a candidate again (and takes its finishes out of Your Year in Film, as removing it from history already did). Known limit: a film saved from TMDB and watched under its IMDb id (or the other way round) isn't matched, because the app keeps no lasting link between the two ids. The reason shown is a fact the app holds: "On your watchlist, and not watched yet." or "One of your favourites, and not watched here yet." The app doesn't store when a film was added to the watchlist, so no date is claimed, and no director or other link is guessed.
- **A new user with nothing in the lists**: a highly rated film from Home's own All-Time Greats catalogue, said plainly: "Highly rated on IMDb, and not watched yet." With nothing at all (offline first run, or every candidate watched) there's no card, never an empty one.
- **The same all evening**, a restart included: the choice is kept in one small file on this device (`files/tonight.json`, not in backups or sync), and an evening runs until 5 am. A new evening is noticed whenever Home comes back to the front or is refreshed, so a TV left on overnight gets a new film in the morning. If the film is watched or taken off its list, the next of the evening's films takes its place. Once shown, a film stays for the evening even after the user starts it.
- **Another** gives at most 3 others in an evening, skipping any started since (in Continue watching); the button says how many are left ("Another (2 left)") and is gone when none are. On TV its card says truly what it gives ("another film from your lists", or "another highly rated film" for a new user). The buttons wrap onto a second line on a narrow phone or with large text.
- **Play** starts the film only when tapped, through the usual one-tap Play; **Details** (or the picture) opens its page. On TV the row has the film (OK opens its page), Play, and Another while any are left; when the last Another goes, the remote moves to Play.
- **Speed**: chosen from the lists on this device, with no network call; Home never waits for it. The runtime isn't shown: nothing on the device holds it, and fetching it would mean a call before Home draws.
- **No repeats**: the banner (and so the Journal's day feature) leaves it out: a banner built from fresh rows lets tonight's film be chosen first (a local read, at most 0.3 s, never before the saved Home draws), and a new choice skips the banner's films. A slide already on screen is never pulled away, so on the first open of an evening the saved banner can still show the film until Home next refreshes. Ready-made rows leave it out, and the Journal doesn't repeat it on the page. No plot is shown (nothing for Safe Story Mode to hide), and nothing moves on its own.
- **The Journal's day feature** is now the first banner title (it used to be Tonight's pick).
- TV fix found while testing: entering a row whose cards had just changed could aim the remote at a card that was already gone (a crash on Compose's side). The row now only aims at cards that are really on the page.
- Previews: `docs/previews/discovery/discovery_tonight_*` (phone dark, Paper, no Another, both TV looks). Tests: `TonightTest` (25), `TonightShotsTest` (previews).

## 2.13.16: Popular films from your country (Discovery c)
- **One more ready-made row, off by default**, added in Organise Home rows like the others; it needs the user's TMDB key.
- **Its country** comes from the phone's region setting (Settings → Languages & region). The app never reads the location and asks for no location permission (a test checks the manifest). In Organise, an added row shows "Country: India (this phone's region)" ("this TV's region" on TV) with Change, which opens a list: the device's own region first, then every country by name. With no region set it says "Country: United States (no region set on this phone)". On TV the remote opens it on the country in use and OK picks. A made-up code falls back to the phone's region; no region at all falls back to the United States. The pick is part of the Home layout, so it travels in backups and Send my setup.
- **The name says what TMDB gives**: "Popular films from India", with the line "Made in India, most popular on TMDB first." (on Home without the usual "From TMDB.", which would say it twice). It asks TMDB discover for films whose origin country is that country (at least 50 votes), sorted by TMDB popularity. Organise says plainly: "TMDB popularity is worldwide interest in a film, not what people in India are watching." TMDB has no "what people in a country watch" list, so the row doesn't claim to be one.
- Each country is kept apart in the cache. Changing the country loads the row again; an answer for the old country that arrives late is ignored and leaves the new country's row alone (tested: two requests, the new titles stay).
- Same as the other rows: phone, Journal, classic and both TV looks; offline and no-key states; one load per day; titles already on Home left out; no idle animation. It adds no story text, so Safe Story Mode has nothing to hide here.
- Previews: `docs/previews/discovery/discovery_ready_country_*` (phone, TV, Organise). Tests: in `ReadyRowsTest` (37 in all) and `HomeRowsTest` (the late answer).

## 2.13.15 (versionCode 72; owner said "Build and start Discovery"): Memories
Built by the key window from d75f6cb: 873 tests, 0 failures, 0 errors, 0 skipped. Both APKs (full and -noai) are signed with the permanent certificate, and the -noai APK has no ML Kit. Contents are in the three sections below: Moment cards, Your Year in Film, and saved moments in backups and Send my setup.

Not yet tried on a real device:
- the shared Moment card picture (drawn with View.draw on a software canvas) compared with the preview;
- sharing a card to real apps;
- Your Year in Film's cover tone on real artwork;
- the database update from version 3 to 4 on an installed app.

## 2.13.15: Moment cards (Memories 2)
- **Where**: Collection → Moments. A share icon on each moment opens its card, on the phone and on TV.
- **Preview first**: the card is shown before anything happens. Tall (9:16, for stories) or Square, with a switch "Include the line and your note". The picture is the moment's saved frame, else the title's poster. With neither (or offline), the time becomes the picture, so a card is never an empty frame.
- **Shared only when the user taps Share.** The card is drawn again from the preview at 1080 px wide and saved as a plain PNG under a fixed name (`moment-card.png`, in the app's cache). It goes out through a FileProvider with a temporary read grant, to the app the user picks. The share carries no text. Old cards are removed when the next one is made, when the sheet opens, and at startup (after an hour).
- **Never on a card or in the share**: the stream link, the file or release name, the add-on, or any account. A test checks the card, the file (no text chunks) and the share.
- **Safe Story Mode**: an episode's card names only "S1 E10", and the words start switched off (they can be switched on).
- **Titles**: for the user's own files and links (no IMDb id) the title is a file name, so the card shows a readable one: no folders, extension, dots or release tags ("Some.Film.2023.2160p.WEB-DL.mkv" → "Some Film", 2023).
- **Year**: from the moment itself, else the library entry already on the phone, else the file name. No new lookup.
- **Failures say so**: if the card can't be drawn or saved, or no app opens, the sheet shows "Couldn't make the card. Try again."
- **The file is exactly 1080 × 1920 or 1080 × 1080**, cropped inside the card's whole pixels so no edge of the sheet shows (tested on all four edges).
- **TV** shows the card with Close only; the remote starts on Tall and reaches Square, the switch and Close, and Back returns to the same moment. A phone with no app that takes a picture shows no Share button either.
- **To check on a real phone**: the card is drawn for sharing with `View.draw` onto a software canvas. That is tested only under Robolectric; check once on a device that the shared picture matches the preview (frame, fonts, gradient).
- Tests: `MomentCardShareTest` (19, with previews) and `MomentCardTvTest` (2).

## 2.13.15: Your Year in Film (Memories 3)
- **What it is**: a page for each year, worked out on the device from its own watch history. Opened from Collection (always: "Your Year in Film") and from a Home card in December (this year) and January (the year just ended). On TV, the card is a Home row (Open, Not now), and the entry is in Collection's side list.
- **What counts**: each time a film or episode was played to the end on this device. These are kept in their own small record of finishes (database table `finishes`, version 4). Watch history keeps only one row per title, and starting a title again or marking it rewrites that row. A title counts once a year: finished in December and started again in January, it stays in December's year; finished again in January, it is in both years. Marking watched by hand or a Trakt import never adds a finish. Removing a title from history, or clearing history, removes its finishes. Not counted: unfinished titles and local files.
- **Update**: the change to database version 4 keeps all history. It fills the record once from the finished history rows by the earlier rules (finished, dated, not "Marked watched"). One limit: a half-watched title that was marked watched by hand before this update looks played in old history, so it may be in that first fill.
- **Backups** carry the finishes ("finishes": title, moment, minutes; IMDb titles only, never links or files). Restoring merges them without duplicates. An older backup without them is read from its finished history entries that have a running time (marked-by-hand ones have none).
- **Year boundaries** use the device's time zone: 23:30 on 31 December is in that year, and 00:30 on 1 January is in the next.
- **Numbers stay honest**: hours are labelled "estimated" (worked out from running times). If the history starts during the year, the page says "which starts on 3 January 2026". A chapter shows only when it has real data: Bookends needs 6+ titles, the busiest month needs 6+ titles and 2+ in a month, genres need facts for most titles, people need a TMDB key and 2+ films, and The Long Haul needs a film of 2½ hours or more. A year with nothing finished says so ("Still to come").
- **Genres** come from Cinemeta (no key needed), looked up once per title when the page is opened. **Directors and actors** come from TMDB with the user's key. Both are kept in one small file (`files/year/facts.json`), so the page opens offline the next time. Offline the first time: no genres, and the page says they appear once it has been online. Without a key, the page says a key would add the directors and actors.
- **Titles and people are tappable** (title page, person page). Earlier years with history are listed at the end.
- **Home stays fast**: the card's check is one database query on a background thread, run when Home opens. The page is worked out on a background thread only when opened. Nothing animates while idle.
- **Home card**: "Not now" hides it for that year, and that choice survives restarts. The next December asks again. It's a row in Organise Home rows ("Your Year in Film"), so it can be moved or hidden. On a phone it sits under Your scenes by default. If you had already arranged your rows, it is added at the end of your list. The Journal Home always shows it near the top.
- **TV**: every block takes the remote's focus with a visible ring, so a long page scrolls to its end (tested with a 40-film year). Back returns to where you came from.
- **Cover**: the picture fills it. On a phone its upper 55% stays clear; on TV the right side does. A scrim of the page colour sits behind the type only. Its strength comes from the picture's brightness behind the type (read from a 48 px copy), and it is the lightest that keeps 4.5:1 contrast. Until the brightness is known, it uses the strong one.
- **Large text**: poster names and people's roles grow with the phone's text size and aren't cut off. At large sizes, people show three to a row.
- **Your history stays on this device.** Only the titles are looked up, for genres and people (Cinemeta, and TMDB with a key), as other pages already do. The page says so. While it looks them up, it says "Looking up genres…". Lookups are saved in groups of 8, so leaving the page part-way keeps what's done.
- Tests: `YearInFilmTest` (26), including rewatch, hand-marking, remove, clear, restore twice, an older backup and the update from version 3. Previews: `docs/previews/memories/memories_real_*`.

## 2.13.15: saved moments in backups and Send my setup (Memories 1)
- Before this, saved moments were in no backup: a lost or reset phone lost them all.
- **Backup file and Send my setup** now carry them as "moments": the film or episode, the place, length, note, the line on screen, the scene's words, the release name and year, and the frame picture.
- Never in the file: the stream link, the add-on's name, or moments of local files and playlists (their addresses can carry keys). A restored moment is played again from its title, like a fresh search.
- **Pictures are optional** in Settings → Back up to a file, with the size shown ("adds about 1.2 MB"). A picture is about 30 KB (480 px wide JPEG), so 40 KB in the file after base64: 50 moments add about 2 MB. Send my setup includes pictures up to 4 MB, newest first (one Connect message is at most 8 MB); moments past that come without theirs.
- **Restore merges**: a moment already here (same id, or the same title within two seconds of the same place) is kept as it is and only gains a picture it lacked. Nothing on the device is removed, and restoring twice adds nothing. Older backups without "moments" restore as before. A damaged or non-JPEG picture (over 1 MB, wrong format) is skipped, and a broken entry is skipped alone. The summary says "N saved moments".
- **Not in the sync file** or the key vault: pictures would make every sync heavy.
- After the key window's review:
  - A moment id from a file is used in a file name, so only letters, digits and "-" (up to 64) are kept; any other id gets a fresh one. picture() always stays inside the moments folder, whatever the id ("../x", "/x"), so a crafted backup or setup can't write or delete files elsewhere.
  - The Back up dialog says when moments are left out: "2 moments from your own files or playlists can't be included: their addresses can contain your keys."
  - Restore had no size limit. 200 moments with pictures (about 8 MB) restore fully (tested). A file over 64 MB is refused with "That file is over 64 MB, too large to be a Dipash backup.", so a wrong file can't fill memory.
- The iPhone app ignores the new key, so its backups and Android's still read each other.
- Tests: MomentsBackupTest (8: safe ids; 200 moments, about 8 MB, and the size cap; the left-out count; what travels and what never does; merge without duplicates or removals; old backups and damaged entries; optional pictures and their size, not in the sync file; Send my setup).

## 2.13.14 (versionCode 71; owner said "Build together"): subtitle fixes, Organise Home rows, Stream filters and Smaller file
Built by the key window from 1d2f1fa: 790 tests, 0 failures, 0 skipped. Both APKs are signed with the permanent certificate. The full APK is 13,240,310 bytes; the -noai APK is 12,978,115 bytes and has no ML Kit. Contents are in the four sections below: Stream filters and Smaller file, Organise Home rows, subtitle add-ons in the Subtitles panel, and the wrong film from a collection or sequel (with the subtitle sync fixes).

Not yet tried on a real device:
- how drawn (image) subtitles look;
- auto-sync with real film sound;
- Smaller file switching;
- Organise Home rows on TV.

## 2.13.14: Stream filters and Smaller file (phone and TV)

**Stream filters** (Settings → Streaming → Stream filters):
- Three settings: words to hide (CAM, HDTS), words to put first (Hindi, AMZN), and a largest file size (Any, 2, 4, 8 or 15 GB).
- Words match whole words, or phrases of whole words, in the release text (the add-on's name, description and file name). The film's or show's own title is taken out first, so hiding "Hindi" keeps "Hindi Medium". A word put first also matches a language the add-on lists (a flag or a code).
- Files with no size shown are kept.
- Applies to:
  - one-tap Play (hidden files are never picked; a put-first file beats the usual order, and a non-English file the user puts first isn't pushed down for it);
  - prepared links;
  - downloads;
  - the source list, which says "N sources hidden by your filters" with Show them / Hide them, and says so plainly when the filters hide every source found.
- One-tap's "why nothing played" line also names the filters when they removed everything.
- Kept on this device only. It isn't in backups, the sync file or Send my setup, so another device's setup never overwrites it. Restoring one leaves it alone.

**Smaller file** (player → Tools → Picture and sound, and a quiet prompt):
- When a stream starts, the app works out lighter files of the same film or episode, after the video has already been sent so the start isn't held up. They must:
  - be ready to play now;
  - be at least a quarter smaller than the file playing, with a known size (no offer when the current file's size is unknown);
  - name the title's own words and pass the title check (never another film; an unnamed file is never offered);
  - not be 4K or REMUX, and not be hidden by the filters;
  - use the same request headers.
- The same audio language comes first, then the largest of the lighter files (the least loss of quality); up to 3 are offered.
- Each row shows quality, size, source and service, plus the language when it differs from the file playing.
- Choosing one gets its link while the current file keeps playing, then switches at the same position. If the new file doesn't start, the player goes back to the old one where it had got to and says so. A file that failed isn't offered again.
- After several stalls (3 within 2 minutes, not counting seeks), a small "Keeps stopping to load · Smaller file?" prompt shows for 20 s, once per file. The remote can press it. It never switches by itself.
- After a switch, an added subtitle is checked again: a fix saved for the new file is used; otherwise the current timing stays as a first guess and auto-sync listens again (or the player suggests Sync now when auto-sync is off).
- The row appears only when there is something to offer (no empty button).

After the key window's code review:
- Home rows: a fetch cut short by a layout change, or one that failed, is no longer stored as empty (which had lost that row until a reload). Only successful fetches are kept; cancellation is passed on. Tested with a real add-on server.
- Smaller file: the choice is worked out again each time an add-on answers, even after the video has started, against the file playing now. A file that failed after a switch is never offered again.
- The buffering prompt counts as used only when it really shows.
- A switch that connects but never gets going goes back to the old file after 20 s.
- A film paused before a switch stays paused when it goes back.
- Season packs: a pack's size ("S01", "Season 2", "Complete", "S01-S03") is an upper bound for the episode. A pack-listed size within the limit being checked counts as within it. Only a pack-listed size over the limit (with no exact videoSize from the add-on) counts as unknown, so the limit never hides an episode for it. Smaller file stays strict: a pack-listed size is unknown there, because it shows and compares sizes. One-tap's "nothing over 10 GB" rule uses the same idea. A pack-listed episode shown at 2.5 GB is ranked and taken at once as before. One shown over 10 GB is no longer skipped, but comes after files known to be within the limit (even a lower step) and is never taken at once.

Tests: StreamFilterTest (7), LighterFileTest (7: the choice of files, filters, the stall rule, a failed switch keeping the film playing, the subtitle check after a switch), StreamFilterShotsTest (renders: Settings dark, light and Journal; the source list hidden and shown; the player prompt and page).

## 2.13.14: Organise Home rows (phone and TV)

- One screen, **Organise Home rows**, opened from Settings → Appearance and from the end of Home (phone classic and Journal: a link under the last row; TV: a last card, "Your Home", reached with the remote). It lists every row Home can show: the built-in rows, Picked for you, the "Because you watched" group, and each add-on catalogue (with "From <add-on>").
- Each row has Move up, Move down, Rename (inline, under the row; empty goes back to the row's own name, 40 characters at most) and Hide/Show. **Reset to default** clears it all. Only buttons, no dragging, so the remote does everything. The "Because you watched" rows are named after each film, so that group can be moved and hidden but not renamed.
- Hidden rows are not fetched: New This Year, All-Time Greats (unless One film tonight may need it for a user with empty lists), One film tonight, Picked for you / Because you watched, and add-on catalogues. Showing one again loads it then. Trending Movies and Series are always fetched, because the banner is built from them. Hiding New or Top also removes the Journal blocks built from them (the Fresh and Archive pages, the shelf).
- The add-on limit (12) counts **shown** rows in the user's order: hiding some makes room for others, and moving one up loads it first. The screen says when more are shown than load. Moving a row doesn't refetch it.
- Rows from add-ons installed later go at the end. Rows from a removed add-on vanish but keep their place, so they come back in the same spot if the add-on is reinstalled.
- One order per device, shared by its phone and TV rows (rows that only one form shows are ignored on the other). It travels in **backups and Send my setup** (as "homeRows", outside "settings"), but **not in the sync file**, which copies "settings" to every device automatically: a phone and a TV are used differently, so each keeps its own once set up. Older backups without it leave the device's order alone.
- Tests: HomeLayoutTest (4), HomeRowsTest (hidden rows not fetched and fetched when shown again; the add-on limit; backup, setup and not the sync file; TV rows follow the layout), OrganiseRowsShotsTest (the buttons, plus renders in dark, light, Journal and TV). TvAppTest now expects the Organise card last.

## 2.13.14: subtitle add-ons in the Subtitles panel

Owner: "It only supports stream add ons, open subtitles addon doesnt work". Subtitle add-ons did work, but only behind
Subtitles → Find online, failures read as "Nothing found", and Settings → Add-ons still said subtitles "come in a later
update".
- **Add-ons page:** the line now says add-ons give streams, catalogs, title details and subtitles (Subtitles → Online).
- **Subtitles panel → Online:** the user's subtitle add-ons (and OpenSubtitles with their key) are asked in the background
  1.5 s after the picture is up (or when the panel opens first), never before the start. Up to 3 per preferred language
  are listed, the rest behind "More". A file is downloaded only when picked. Same panel on Google TV.
- **Subtitles on by preference** (this title's last choice, else Settings) with no track in a preferred language: the best
  online one in that language is added once, quietly.
- **Plain reasons:** no subtitle add-on installed; "<add-on> didn't answer within 15 s" / "answered with an error (500)" /
  "sent an answer Dipash couldn't read"; "<add-on> has no subtitles for this title"; or the title has no IMDb id. "Ask
  again" retries.
- **Titles only TMDB knows** (tmdb:… ids) use their IMDb id from TMDB's external ids (Find online used to vanish).
- **The file name** is sent to the add-ons (`/subtitles/movie/tt…/filename=….json`) for release matching. The size isn't
  known in the player yet.
- **Downloads:** the subtitle is fetched by Dipash, unzipped when gzipped, decoded (UTF-8, UTF-16, Windows-1252), its
  format told from the content (links often have no extension). A failed download only shows a note and doesn't touch
  the video.
- **No reload when a subtitle is picked:** an added subtitle (online or a picked SRT/VTT/ASS file) is read once and drawn
  by Dipash over the picture (SideSubtitles), with the subtitle style, timing shift, auto-sync, Repeat last line, Find a
  line and the TV presentation. The video keeps its buffer; the player's own subtitles are turned off while it shows,
  and choosing one of them (or Off) ends it. The Subtitles button hides and shows it. Only TTML still goes to the player
  (a reload). Formatting inside the file (italics, positions) isn't kept.
- **OpenSubtitles v3's answer:** each row shows the release it was made for (movieReleaseName, else the file name or
  group), ranked: made for the playing release (its group named) first, whatever its frame-rate label says (those
  labels are often wrong); then half-film CD1/CD2 files and those labelled for another frame rate after the rest in
  that language. Changing the timing of an added subtitle no longer seeks the video (no sound flush, no stutter), and
  its drawing timer stops while the player is out of sight (not in picture-in-picture). 30 more language codes (Czech, Greek, Serbian, Romanian, Hebrew, Ukrainian…).
- Tests: SubtitleAddonTest (subtitles-only manifests with string and object resources, movie and episode paths with the
  file name, HTTP 500, empty, unreadable, timeout, nothing installed, preferred languages in the panel, extensionless,
  gzipped, Windows-1252 and UTF-16 files, TMDB-only ids, the real OpenSubtitles v3 answer shape, release and frame-rate
  ranking, SideSubtitles timing) and PlayerSideSubtitleTest (a picked subtitle shows and follows the position with no
  reload of the video). The real add-on was checked by the key window: manifest, answers and files as expected.
- **Auto-sync, speed included** (owner: "auto sync subtitle doesnt work"; key window measured half of the 14 English
  OpenSubtitles files for one film running 4.27% fast, 25 vs 23.976 fps, and "Obsession" releases 0, −9.5 and −24 s
  apart). For added subtitles Dipash draws, the whole file is known, so TimelineAlign tries seven speeds (as written,
  25↔23.976, 25↔24, 1.001 each way) with a shift of up to 45 s (the manual limit too), against every stretch of
  dialogue heard since the video opened: stretches before and after seeks count together.
  - Each candidate is scored on lines being up while people speak plus lines starting where speech starts, and
    accepted on (top − runner-up) × √frames ≥ 6, not a ratio (dense dialogue makes a high runner-up normal). Speeds
    0.1% apart can't be told apart in a few minutes: the usual one wins unless another is clearly better. An answer
    moves the subtitle only when a later check, with 20 s more heard, agrees ("Sync now" takes the first clear one).
  - The fix belongs to the subtitle and the video together: kept apart from the user's own timing, saved under the
    subtitle's link or file plus the video's release name (or a local file's name; never the debrid link, which
    changes) and put back when the same pair comes again ("Synced earlier · +1.2 s"), still checked quietly while it
    plays. Another subtitle, the file's own, or another copy of the film starts from the user's timing; a video that
    can't be told apart saves nothing. Undo puts the speed and shift back. "Moved −24.0 s · speed fixed (timed for 25 fps, film 23.976)".
  - Always ends: moved, "Checked: in step", "Not enough dialogue heard to tell", "Couldn't match it to the dialogue (it
    may be for another release)", or "Can't listen to this sound format · use Sync by ear" at once (sound passed to a
    TV or receiver, or not 16-bit) instead of 8 minutes of "Listening…". Progress shows in Subtitles ("Listening… 1:10
    of dialogue heard"). New **Sync now** row: answers now if there's enough, else says to keep playing.
  - Fixed the stuck "Listening…": an audio track or speed change cut the sound with no known start and nothing ever
    re-anchored it, and the time limit didn't count without one. Now the player's position re-anchors it within 10 s,
    and the limit always counts. The seek position now survives two cuts in a row (media3 cuts twice for one seek) and
    slow starts on large files, and a cut that reaches the meter before its position no longer loses the stretch.
  - Ranking: CD1/CD2 (half a film) after the rest; the same streaming service (AMZN, MA, NF…) and UHD Blu-ray count
    towards "same release".
  - Results on made-up films (no real film audio or real subtitle timings could be fetched here). RealisticFilm: dense
    talk, lines that join or split speech, 12% silent lines, 8% unsubtitled speech, music under 20% or 50% of it. The
    threshold was set on seeds 1000–1023 and checked on 2000–2023 (24 per row, best answer accepted at ≥ 6):
    light music 2/3/5/8 min right 4/8/13/18, wrong place 0, other film 0/0/1/0; heavy music right 2/1/6/8, wrong 0,
    other film 0. Plus the two-check rule. The key window ran it on real subtitle timings ("Obsession" 5 files, Chamber
    of Secrets 3, made-up loudness): 8 minutes 120/0/0 and 48/0/0 right/wrong/no answer, one file with other line
    splits 13/0/11, largest error 334 ms (one 718 ms at 5 minutes), another film's subtitle 0 of 192. Test realisticFilmsNeverWrong (seeds 3000+, 8 minutes, shifts −24 to
    +38 s, three speeds): 14 right, 2 no answer, 0 wrong, 0 other film. Heavy music under dialogue is the weak spot:
    often no answer (Sync by ear stays).
  - Tests: TimelineSyncTest, PlayerSideSubtitleTest (speed and shift move the drawn lines; Undo; the fix stays with its
    subtitle). Not tried on a phone. Subtitles added as TTML (the player draws those) keep the old shift-only auto-sync.

## 2.13.14: the wrong film from a collection or a sequel a year apart

Owner on 2.13.13: "Wrong results, infact it played wrong file only". Sorcerer's Stone (2001) was listed, unmarked, for
Chamber of Secrets (2002): a year off was allowed, and "harry" or "potter" alone passed the title check.
- **StreamMatch (films):** a different part or sequel number in the file's own title (Part 1 for Part 2, Vol. 2 for
  Vol. 1) is another title even a year apart. When the year isn't written exactly, a file whose own title (before the
  year or quality tags) lacks 2 or more (or half) of the title's distinguishing words and has other title words instead
  is "Probably another film". Collections (a year range, "1-8", "Complete Collection") aren't judged this way. The
  British title (Philosopher's Stone), "Harry.Potter.2.2002", "Harry Potter 2 Chamber of Secrets", a year off, and
  titles with their own numbers (2001: A Space Odyssey, Apollo 13, Toy Story 3, Malcolm X) still pass.
- **One-tap Play, Prepare links, downloads:** a stream that is clearly another title is never chosen any more, even when
  it is all there is. The source list opens with "Every file found looks like another title…". Files that only lack the
  title's words (a foreign or alternate name) can still be chosen when nothing else is, as before.
- **Collection torrents:** when the add-on names no file, the debrid services (TorBox, Real-Debrid, AllDebrid,
  Premiumize) now choose this film's file inside the pack instead of the largest file. If the pack doesn't have the film,
  nothing plays rather than another film.
- **Prepared links** are kept per title as well, so a link made for one film in a collection never plays for another.
- Tests: WrongFilmTest (the screenshot's file names, all eight Harry Potter films and the three Lord of the Rings films
  against each other with and without years, false alarms, a collection with and without a file index, prepared links).
- **Only large right files:** when the right title's files are all over 10 GB, 4K or REMUX (one-tap's limits), one-tap
  Play starts nothing and the list opens with "Only large files found for this film (over 10 GB, 4K or REMUX), so nothing
  played. Pick one below." (StreamPicker.whyNothing; the Chamber of Secrets page had only 4K REMUX files.)
- **Language chip:** a MULTI release with no language named shows "Multi audio" instead of one language guessed from a
  single flag (a French MULTI Deathly Hallows file showed "German").
- **Status bar on light pages:** on Home, the title page and Sources, the clock and icons stay light over the header
  picture and turn dark once it has scrolled away (StatusBarArt); the Journal Home, which has no header picture, gets
  dark icons on a light page.
- iPhone: the same wrong-film fix is in the pending iPhone update (iOS 667f1d6).

## 2.13.13 (versionCode 70; owner said "Build"): the "Save this moment" crash, Moment on the playing screen, themes in the Journal, readable scores
- **Crash fixed (owner, 2.13.12 phone):** "Save this moment" closed the app. Three subtitle-cleaning patterns had an unescaped closing brace, `\{[^}]*}`. The desktop JVM accepts it, but Android's regex engine (ICU) rejects it, so unit tests passed and phones crashed. Fixed in SceneText (moment words) and twice in DialogueIndex. The patterns are now compiled once.
  - DialogueIndex is behind a `runCatching` that returns no lines on failure. So on real phones, Find a line and the capsule's "Find the line" very likely found nothing, silently, for any subtitle. They should work after this fix. Not yet confirmed on a phone.
  - RegexBraceTest reads every Regex/Pattern/toRegex literal in the app's sources and fails on a brace ICU would reject. saveMoment now saves the moment without words if reading the subtitles fails.
  - iOS checked: its one such pattern already escapes the brace.
- **Moment on the playing screen (owner: "save the moment should be on playing screen somewhere else of no use"):** a labelled Moment action (bookmark icon) in the row under the timeline, always shown, on phone and TV. One tap saves the moment without pausing, with "Moment saved · time · in Library". The unlabelled bookmark in the top bar is gone, so there is one place. Time Machine → Save this moment stays.
  - All twelve actions fit with full labels on a 640 dp-wide phone held sideways (PlayerControlsTest). On TV the remote moves along the row as before, with the gold outline.
  - The hints in Library and the memory capsule now point to Moment.
- **Themes now change the Journal (owner: "Also themes doesnt chamge anything").** With the Journal on in Ink, Paper or Noir, its own colours replaced the theme, so every theme, accent, mode and dice roll was saved but nothing changed on screen. Now:
  - Picking a theme, accent or mode, or rolling the dice, also switches the Journal to "Your theme", in the same save, so nothing flashes in between.
  - Tapping Ink, Paper or Noir afterwards goes back to those colours, and the theme you picked is kept.
  - The dice's Undo and long-press bring back the Journal colours from before the roll.
  - Restoring a backup doesn't switch it. The choice is made in Settings' own actions (LookPick), not in the setters Backup uses.
  - While Ink, Paper or Noir shows, no theme, palette or accent tile looks selected. The caption says a pick switches the Journal.
  - TV Settings shares the same screen, so it behaves the same.
  - Tests: JournalFollowsThemeTest covers the stored rules and the Settings screen. JournalDesignTest previews Journal Home with the bottom menu in Forest, Violet and Blossom, and the title page and Beyond the Frame in Forest (dark) and Blossom (light). Each check fails if Ink's page colours are left on screen.
  - Seen in the previews: the IMDb score keeps IMDb's yellow, which is faint on light themes. Fixed below.
- **Dark themes show through the cover's glow (owner: "Fix those two first").** In the Journal with "Your theme", the dark wash was 80% the cover's colour, so Forest and Violet looked alike under the same cover. The wash's colour is now half the cover's and half the theme's own colour, in the same brightness range, so text reads as before and nothing extra is drawn. Ink, Paper and Noir are unchanged. This covers Journal Home, the title page, Beyond the Frame and the TV Journal's still tint, since they all draw the same wash (`washTargets` in Ambient.kt).
- **IMDb score readable on light themes.** The IMDb badge stays yellow. On light pages, the score beside it is darkened in the same hue until it reads at 4.5:1, measured against the page with the cover's tint at its strongest (45%). The same rule covers every other brand-coloured score (TMDB, Tomatoes, Audience, Metacritic, Letterboxd, Trakt, MAL), on the phone and TV title pages. Dark pages keep the brand colours. Cards and lists already show scores in the theme's text colour.
- GlowAndRatingInkTest:
  - With four different covers, Forest and Violet differ clearly (at least 3× more than before), the glow stays visible, text contrast holds, and Ink is unchanged.
  - Every brand colour reaches 4.5:1 on every light palette and on Journal Paper, with or without the cover's tint, and dark pages are unchanged.

## 2.13.12 (versionCode 69; owner said "Now build"): swipe, faster first launch, more themes
- **Swipe in the phone Journal (owner request).** Swiping left or right moves between Journal, Discover, Collection and Settings, and between Collection's tabs (`Modifier.journalSwipe`, navigation/JournalNav.kt). The classic look's bottom tabs do not swipe yet; that is waiting on the owner.
- **Faster first launch and covers.** Home shows the last loaded feeds at once (HomeFeedCache: catalogue data only, kept on this device, at most 14 days old). Rows appear as each catalogue arrives. TMDB trending loads in parallel and is skipped after 1.5 s. Parsing runs off the main thread. The prefetch no longer downloads covers the cards are already loading, and it starts after the first covers arrive. Covers already on the phone appear without a fade. The page glow reuses the banner's download. A cover that answers 404/410, or fails 4 times, is not retried until it next appears. The DNS check reuses its connection and looks up the main picture and catalogue hosts. The chosen theme is read at start (LookMirror), so the first frame has the right colours. StartupSpeedTest covers these.
  - Known limits: the very first launch after a sideloaded install stays slower until Android compiles the app's start-up code. WorkManager and ML Kit start-up were left as they are.
- **Themes like AudioHub, with the dice (owner: "we need more themes like audiohub", "Yes include dice too").** 20 more palettes and 21 more accents, and Light / Dark / Black / Auto. The dice in Settings → Appearance (phone) and TV Settings picks a random palette and accent; Undo is on the snackbar, and a long press goes back. Contrast is tested (ThemesTest). Backups keep the mode and both palettes; the old `theme` field still holds the nearest old value, so older builds restore something sensible.
- TV Home and TV Journal Home now wait for two drawn frames, not a fixed 50 ms, before focusing the first card.
- Unit and screen tests: 708, all passing (plain `./gradlew testDebugUnitTest`).

## 2.13.12 (versionCode 69), also: Cinema Journal on Google TV / Android TV
Owner: "can the new look with all features be built for TV too", then "start Google TV journal". The phone-only rule
now covers phones and TVs; tablets are still excluded. The switch is Settings → Appearance → Cinema Journal design and
Journal colours, now in TV Settings too, kept on this device only. Switch off: every TV screen is the classic one
(tests check each), with one exception: the Passport (below). Screenshots, Ink left and Paper right:
`docs/journal/tv_journal_{home,title,search,library_passport,person}.jpg`, `tv_beyond_the_frame.jpg`, `tv_rabbit_hole.jpg`.
- **How it works:** `LocalTvJournal` is on only on a TV with the switch on. `LocalJournal` stays off on TV, so phone
  layouts never appear there. The Journal palettes use TV-sized type with serif headings. The side menu shows JOURNAL /
  SEARCH / WATCH / LIBRARY / SETTINGS in small capitals with a brass marker. All five TV pages stay: Watch is its own
  page on TV, so the menu has no Collection.
- **Journal Home on TV:** the masthead, then the day's feature (WATCH FILM / SAVE / FULL STORY, which opens the title
  page), then the anniversary edition, Continue your story, The curator's shelf, Double Feature (with the director's
  page), From the archive, Unexpected Pick, Recently released, Three Reasons, Somewhere on Earth, then the remaining TV
  rows with no repeats. Every block takes the remote and hides when empty. Somewhere on Earth has no Maps or Wikipedia
  links; the photo and the places open their films.
- **Title page:** kicker, the title in the serif face, brass WATCH FILM / RESUME S1 E3 (the same play, sources and menu
  logic), the story as a pull quote with Full story, DIRECTED BY (opens person pages), Before You Watch, the Beyond the
  Frame entry (only with enough material), THE EPISODES heading, and "Down the rabbit hole" under the collection row.
- **Beyond the Frame on TV:** the same data and chapters as on phones. "In this issue" jumps to a chapter, each
  story's opening line shows large, and Full story opens a full-screen reader. Big numerals, Director's Signature, the
  timeline, After the Credits (locked until watched, then a warning, then REVEAL). People, films, studios, keywords and
  "biggest earners" open TV pages.
- **Rabbit Hole on TV:** the chain on the left, the doors on the right with their why. OK goes through a door, Back
  steps back, and OPEN goes to the film or person page.
- **Search, Library, Watch, person, Settings:** "Find your next obsession." with the TV's six existing moods as numbered
  lines; results as an editorial list (people first, then films and series with their first lines). Journal headings in
  Library and Watch, with "Finished, or stopped in the first 30 seconds" under Recently Played. The person page opens
  the biography with a pull quote, and FULL STORY opens the reader.
- **Passport on TV (both looks):** a TV layout at 10-foot sizes. Every total, stamp, collected stamp and line can be
  reached with the remote. Before, the phone page sat inside the TV page and the remote couldn't move through it.
- **Reading stops:** plain text, figures and photos on the Frame page and the Passport can take focus so the D-pad can
  reach them. Focus shows only a quiet brass edge line; there is no button look and no action.
- **Left out on TV:** all outside links (Wikipedia, YouTube making-of clips, Spotify, Apple Music, MusicBrainz, Open
  Library, maps); their credit lines stay. Also left out: the glow animation (a still tint instead), the reading-progress
  bar, "Three films. Three different worlds", the shelf's "Discover more", "Tonight deserves a good story." (the screen
  is too short), and Your scenes (the classic TV Home has none). Section labels written for the TV: "THE COLLECTION",
  "PREFERENCES", and on the Passport "MILESTONES", "YOUR TRAVELS", "WHERE THE FILMS WERE MADE", "ORIGINAL LANGUAGE",
  "WHEN THEY WERE MADE".
- **Network and battery:** the same once-a-day Journal loading as phones (JournalExtras now also loads on TV with the
  Journal on); Beyond the Frame and Before You Watch load for TV title pages with the Journal on, cached as on phones.
  Nothing animates, lists are lazy, nothing polls.
- **Tests:** plain `./gradlew testDebugUnitTest` passes, 668 tests (63 new: TvJournalTest, TvJournalPagesTest,
  TvJournalMoreTest). Not tried on a TV.

## 2.13.11 (versionCode 68; owner said "Build"): Cinema Journal phase 2 (Rabbit Hole, Home additions, stamps, Somewhere on Earth, anniversaries)
Owner: "Start phase 2", relayed by the key window. Android phones with the Journal on; TV, tablets and the classic look are
unchanged (the Passport's new stamps show in both looks). Screenshots, Ink left and Paper right: `docs/journal/phase2_*.jpg`.
In:
- The Rabbit Hole, part of the Universe Navigator: from a film, a chain of real connections you choose step by step,
  each saying why. Films lead to their director, composer, cinematographer and writers (TMDB credits), the author of the
  source work (Wikidata, when they have a TMDB id), the main subject (P921) and story setting (P840), the collection,
  and TMDB keywords (very common ones such as "duringcreditsstinger" left out). People lead to their best-known other
  work ("Also directed by …", "… plays …"); subjects and settings to other films about or set there (Wikidata, IMDb ids
  only); collections to their parts; keywords to the most-voted films with them. Tap an earlier step to go back. Opened
  from "Down the rabbit hole" under the Universe Navigator row on Journal title pages and at the end of Beyond the Frame.
  Without a TMDB key only subjects and settings lead on, and the page says so. Screenshot: `phase2_rabbit_hole.jpg`.
- Home, The Double Feature: two of your films (watched or listed) by the same director, in the order they were made,
  "Both directed by …"; with no such pair, the day's feature and another film its director made (TMDB credits).
  Screenshot: `phase2_double_feature.jpg`.
- Home, The Unexpected Pick: TMDB discover, average 7.3+ from 300 to 4,000 votes, best rated first, documentaries and TV
  films left out, never one you've watched or listed; it changes daily. Screenshot: `phase2_unexpected_pick.jpg`.
- Home, One Film, Three Reasons: a film from your list with three real facts, or nothing: awards won (Wikidata), its
  TMDB score with the number of votes (100+), and a crew link (its director made a film you've watched; else its source
  work; else its director), then its composer. Screenshot: `phase2_three_reasons.jpg`.
- Passport, collected stamps: the first film you finished from each country, decade and language, five films by one
  director, and ten films not in English, each naming the film and the date. Drawn as an ink entry stamp (double ring,
  slight angle), no badges. Screenshot: `phase2_passport_stamps.jpg`.
- Home, Somewhere on Earth: filming locations from your watched and listed films (Wikidata via Beyond the Frame), led by
  one with a Commons photo (it changes daily), with the film, Open in Maps and Wikipedia, and a few more places.
  Screenshot: `phase2_somewhere_on_earth.jpg`.
- Home, anniversary special edition: a film you've watched or listed that was released on this day (TMDB release date)
  in an earlier year gets a framed special edition at the top ("25 years ago today"); 29 February counts on 28 February.
  Screenshot: `phase2_anniversary.jpg`.
Data, network and battery:
- The Passport's per-title facts now also keep the release date, directors, TMDB score and votes and a backdrop (one
  TMDB call per film, with credits). Older copies are looked up again once, and every copy is refreshed after 60 days,
  so changed release dates come through.
- Journal Home builds its blocks once a day, in memory. It looks up at most 12 new films a day, one discover page, and
  the feature's director's credits only when you have no pair. It uses Beyond the Frame material already cached; it
  fetches it for at most three films a day (one for Three Reasons, two for places when none are known).
- The Beyond the Frame query adds story settings (P840), so copies cached before are fetched again once.
- The Rabbit Hole looks things up only when you tap: one film costs TMDB extras plus Beyond the Frame (cached); a person
  costs their credits (cached a week); a subject costs one Wikidata query (kept for the session).
- Nothing plays or downloads by itself; no user data is sent (only film and person ids).
Skipped, honestly:
- "Rare" keywords: TMDB doesn't say how rare a keyword is without a search for each, so the Rabbit Hole leaves out a list of very
  common ones instead of ranking by rarity.
- Story order for franchises: still release order (TMDB publishes no story order).
Fix found on the way: the director lookups added in phase 1 matched "Director of Photography" too; they now match the
Director job exactly.
Tests: plain `./gradlew testDebugUnitTest` (no flags) passes. New: TMDB facts and hidden gems parsing, the Passport file
versioning and 60-day refresh, collected stamps, anniversaries (including 29 February), Double Feature, Unexpected Pick,
Three Reasons, places, the Rabbit Hole's doors and the Wikidata films query, and UI tests that check each block opens
the real thing. Nothing was tried against the live services from the sandbox.

## 2.13.10 (versionCode 67; owner said "Build"): Cinema Journal phase 1 (Before You Watch, After the Credits, timeline, Director's Signature)
Owner's Cinema Journal concept, relayed by the key window; phase 1 only. Android phones with the Journal on; TV, tablets
and the classic look are unchanged. Screenshots, Ink above Paper side by side: `docs/journal/phase1_*.jpg`.
In:
- Before You Watch (Journal title page, films not yet watched; hidden once finished or 90% played). Facts only:
  running time and when it would be over if started now; certificate with the board's reasons; genres and TMDB keywords
  as mood words; the scores the page already shows; "Part 2 of 3 in …" with a link to the film it begins with; based on
  (Wikidata P144, with year and author) and main subject (P921); original language; the director line from Director's
  Signature ("Quinn's 4th film · mostly drama and mystery · since 2009"). A line with no real value is left out, and the
  card only shows with at least three lines. Screenshot: `phase1_before_you_watch.jpg`.
- After the Credits (Beyond the Frame). Shut until the film is watched in Dipash (finished or 90%), then opened only by a
  tap past a spoiler warning. It shows the Plot section's last two paragraphs, every Themes/Analysis/Interpretation
  section marked as interpretation, the Sequel/Future section, the films Wikidata says it follows / is followed by (P155/P156,
  opening their title page by TMDB id, else Wikipedia), and its place in the collection. All credited and linked.
  Interpretations now live only there (they can give the ending away). Once watched, the title page link reads "Now
  you've seen it: After the Credits". Screenshots: `phase1_after_the_credits_warning.jpg`, `phase1_after_the_credits.jpg`.
- Timeline (Beyond the Frame), real dated points only: source work published, filming start/end (P580/P582), the
  premiere (TMDB type 1 with its festival note), the first cinema release (TMDB), else Wikidata's first release with its
  place, soundtrack album year, awards by ceremony and year, the sequel's year. Hidden with fewer than three points. A
  point with a matching article passage or picture opens to show it; the rest are plain lines. Screenshot: `phase1_timeline.jpg`.
- Director's Signature (Beyond the Frame, with a TMDB key): counted from TMDB, not judged. Films as director (released
  ones), years active, average TMDB score (films with 50+ votes), genres as bars, keywords in two or more films,
  collaborators in two or more films (actors, music, camera, editing, writing; each opens their page), the filmography
  (each opens) and stills. Screenshot: `phase1_signature.jpg`.
- Design: chapter numbers ("04 / DIRECTOR'S SIGNATURE"); one full-screen photo moment per issue (a still with the
  article's own quoted words, credited and linked; the plain quote when there's no still); a thin brass reading line along
  the top of Beyond the Frame, drawn in the draw phase only so scrolling doesn't recompose the page. Screenshot: `phase1_photo_moment.jpg`.
Network and battery: the Wikidata query is still one query, with more parts; Beyond the Frame copies cached before this
are fetched again once (the cache file is versioned). Before You Watch adds one TMDB call (the director's credits, kept
for the session); Director's Signature adds up to 8 small TMDB calls when Beyond the Frame opens, kept for the session.
Nothing plays or downloads by itself, and no user data is sent.
Skipped, honestly:
- A dub in your preferred language: there is no reliable source for it (TMDB doesn't list dubs, and add-on streams vary), so the card says nothing about dubs.
- The ending only appears when Wikipedia's Plot section exists; interpretations only when the article has such a section.
Already in the app, not rebuilt: Scene Bookmarks / Moments, Film Passport, Smart Resume / Continue Watching, subtitle
styling, audio language, source switching, the day feature, Universe Navigator, Museum, Memory Capsules, Safe Story Mode.
Phase 2 (later): Rabbit Hole (by extending Universe Navigator), Home additions (Double Feature, Unexpected Pick, One Film
Three Reasons), Passport stamps, Somewhere on Earth, Anniversary special edition.
Not doable honestly, so not built: Scene Anatomy (only if Wikipedia has a scene passage, else hidden), Objects / Curious
Case, Interviews (only quotes already in Wikipedia), and no AI-written facts or IMDb trivia scraping.
Tests: 583 unit tests pass (parsing of the new Wikidata kinds and TMDB release dates, ending / interpretations / sequel,
dates, timeline order and the three-point rule, Before You Watch, the signature counts, the spoiler gate, links and
chapter numbers). Nothing was tried against the live services from the sandbox (Wikidata, Wikipedia and TMDB are unreachable here).

## 2.13.10 (versionCode 67), also: a visible artwork glow in every Journal palette
Owner on 2.13.9: "Dont see any color glow trickle" (a Journal title page in Paper under a strongly blue cover).
- Paper and other light palettes: the Journal glow is now a clear tint of the cover under the head of the page (about
  22% fading out by 80% of the height), with two large pools of its colours (28% / 22%) drifting over it. Before, it was
  the classic light pools (16% / 12%), which disappeared on warm paper.
- Ink, Noir and dark themes: the wash now leans 80% of the classic strength (was 40%), with light pools at 85%.
- Nothing opaque covers it on the title page: the picture fades out with a mask and the page has no fill. The drift runs
  when the page is idle, and the battery rules are unchanged.
- Tested with a saturated blue-teal cover: the page behind the story is measurably blue in Paper and Ink, and the same
  spot changes colour after six seconds idle. Screenshot: `docs/journal/glow_title_blue.jpg` (Ink left, Paper right).

## 2.13.9 (versionCode 66; owner said "Build"): Beyond the Frame composer photo and album links; the artwork glow in the Journal
Owner on 2.13.8 with the Journal on: "The trickling color in the background has gone? From the covers".
- The slow artwork-colour glow (AmbientGlow) is back behind Journal Home (from the day's feature), and is now also behind
  Beyond the Frame (from the film's still). The title page already had it, at full strength.
- Journal glow is "editorial": on dark palettes (Ink, Noir, dark app themes) it leans less than half way from the page
  colour toward the artwork's and its light pools are softer. On light palettes (Paper, Lumière) it's the pale pools
  the light themes already use. "Your theme" follows the app theme.
- The hero pictures now fade out with an alpha mask instead of a band of page colour, so the glow runs behind them
  with no seam. The battery rules are unchanged: 10 fps, still while scrolling, after two minutes, in the background or
  with animations off. Phones only, like the Journal. Screenshot: `docs/journal/journal_glow.jpg`.
Listen links, owner on 2.13.8: "Apple music opens … but doesnt land on the album page, youtube music opens the album page
alright..Spotify too doesnt open album page".
- Exact album pages first: MusicBrainz's own links for the soundtrack (its releases with url-rels, open, no key) give
  open.spotify.com/album/… and music.apple.com/…/album/…, which both apps open on the album.
- Apple Music without a MusicBrainz link: Apple's public iTunes Search API (entity=album, no key); the album must carry
  the film's name or the soundtrack's exact name (soundtrack/score albums and the right year win), else no match.
- Spotify without an exact link: the app's own `spotify:search:` address (lands on the results), then the web search if
  the app isn't installed. Spotify's Web API needs app credentials, which aren't shipped. YouTube Music unchanged.
- Labels say "Spotify (search)" / "Apple Music (search)" when only a search is possible. Answers are cached with the rest
  of Beyond the Frame for a week. Only the album's or film's name is sent. Not tried live (sandbox).
Composer photo, owner on 2.13.8: "Dario Maranelli didnt have any cover pic" (the composer card in Sound & vision).
- The composer now comes from TMDB's full credits, whatever the job is called ("Original Music Composer", "Composer",
  "Music", "Music Director"); before, only "Original Music Composer" in the title page's crew counted, so many films fell
  back to Wikidata with no picture.
- No picture on the credit: the person's own TMDB profile is asked once (by id), then the Commons photo of the same
  person. Commons photos are always asked as sized thumbnails (`Special:FilePath/…?width=N`), with Wikimedia's user agent.
- No picture anywhere: the person's initials on the accent colour (people row, composer, authors), never an empty circle.
- Not confirmed live: the film wasn't named, and the sandbox can't reach TMDB or Commons.

## 2.13.8 (versionCode 65; owner said "Build both together when ready"): Beyond the Frame, second pass; Journal colours; split scene covers
Owner on 2.13.7: "looks like more of text and Wikipedia … use clickable links for everything … show images in a journal,
magazine like style … Also the journal look limits itself to one theme, expand that please". Phones with the Journal on only.
- **Picture-led page.** A full-height still opens it; an "In this issue" strip lists the chapters the film really has;
  each story shows only its opening line large (drop cap on the lead) with "Full story ↓" opening the rest in place;
  full-width TMDB stills between sections; big numerals for money, scores and honours; panels alternate with plain pages.
- **Everything that looks tappable opens something real:**
  - every story's source line opens its exact Wikipedia section (`…#Development`);
  - money spread (budget, box office, "×N its budget back", named source TMDB or Wikidata) → Discover "Biggest earners of YEAR"
    (TMDB discover, sorted by revenue);
  - crew photo row → each person's page; composer card → their page;
  - soundtrack card (Cover Art Archive cover, from the Wikidata MusicBrainz id) → MusicBrainz; Listen → plain searches on
    Spotify, YouTube Music and Apple Music (no music API, nothing sent but the album name);
  - Based on: book card (Open Library cover, author, first published) → Open Library (or the work's Wikipedia page);
    author photo → their TMDB page when Wikidata has the id;
  - filming places: Commons photo, flag, "Open in Maps" → `geo:` link for the maps app;
  - making-of clips (TMDB featurettes / behind the scenes) → YouTube;
  - Wikipedia critic quote → Reception section; a TMDB user review as a credited pull quote → the review;
  - scores from the title page (MDBList/IMDb/TMDB, whatever it already shows) as big numbers;
  - honours: year · award · ceremony → the ceremony's Wikipedia page;
  - collection artwork and films in order → their pages; studio logo wall → Discover "From <studio>";
    keyword chips → Discover by keyword; "If you loved this" (same director/composer) → their pages.
- **Sources** (credited at the foot): Wikipedia (CC BY-SA), Wikidata (CC0), Wikimedia Commons, Open Library,
  MusicBrainz/Cover Art Archive, TMDB (with its notice). One TMDB request (`append_to_response=images,keywords,videos,reviews`).
  Only ids are sent; nothing about the user. Wikipedia/Wikidata/Open Library answers cached a week as raw answers.
- **Journal colours** (Settings → Appearance, shown while the Journal is on): Ink (charcoal, paper and brass, the
  default), Paper (warm sepia, light), Noir (ink black and ivory), Your theme (the app theme and accent). Every Journal
  screen uses the same colour roles, so all of them follow the choice. Screenshots: `docs/journal/beyond_the_frame_{ink,paper,noir,yours_lumiere}.jpg`.
- **Your scenes: split covers** (owner: "at one side the movie cover can be and scene glimpse at other"). Each card on
  Home's "Your scenes" row is the title's poster (about a third) beside the saved frame (the backdrop only when there is no
  frame), with a thin seam, rounded outer corners, a soft shadow and the time as a small accent tag on the scene; the line in
  quotes and "Name · S1 E2" sit under it. Same card in the classic look and the Journal (one composable), in every theme;
  files not from a catalogue have no poster, so the scene fills the card. Library → Moments is a list with editable notes,
  not this card, and is unchanged. Screenshot: `docs/journal/your_scenes_split.jpg`.
- **Not done, honestly:** no IMDb, Box Office Mojo or Letterboxd (no scraping); no trivia quiz (would mean inventing);
  English Wikipedia only; music links are searches, not exact album pages on those services. The sandbox can't reach
  Wikipedia, Wikidata, TMDB or image hosts, so parsing is tested on sample answers and the screenshots use a sample
  film with drawn placeholder pictures; it has not been tried live yet. Wikidata coverage varies a lot by film, so
  many films will show fewer blocks (each block hides when it has nothing real).

## 2.13.7 (versionCode 64; owner said "Ok build when ready"): Beyond the Frame (Cinema Journal, phones)
Owner on 2.13.6: "Read the full story does nothing, just shows director page … My idea was to show various fun facts,
facts related to movie and related things in a magazine like layout." Journal design only; classic look and TV unchanged.
- **On the title page:** under the story, a "BEYOND THE FRAME / Every film has another story. / N stories, facts and
  more →" block, shown **only when there is enough real material** (at least three items, two of them stories). The
  director's "Read the full story" link is gone; the director's name itself opens their page, as before in the crew row.
- **The page** (magazine layout, not identical cards): the film's backdrop and title; one large lead story; "By the
  numbers" fact cards two by two; a big pull quote; further stories, alternating plain and on a panel; "The honours"
  (awards won, numbered, with the nomination count); "If you loved this…" with the real reason for each film; and the
  source credit. Each story says which article section it came from and has "Continue on Wikipedia →" to that section.
- **Where the words come from (all real, no scraping):**
  - English Wikipedia, through the official Action API (plain-text extract of the film's article, CC BY-SA 4.0, credited
    and linked). Sections map to the magazine: Development/Production/Filming → Behind the scenes; Casting → The people
    behind it; Locations/Production design/Costumes → The world of the film; Music/Score/Visual effects/Cinematography
    → Sound & vision; Historical or scientific accuracy → Fact or fiction?; Homages/Allusions/Cultural references →
    Hidden in plain sight; Themes/Analysis/Interpretation → Look again (marked "an interpretation from critics and
    writers … not confirmed by the filmmakers"); Reception/Box office/Accolades/Legacy → The legacy. Plot, Cast and
    reference sections are left out. Passages are trimmed only at sentence ends, never rewritten.
  - The pull quote is a real sentence from the Reception/Legacy section that quotes a critic's words.
  - Wikidata (CC0), one query: the article's name, filming locations, awards won and nominated, based on, composer,
    cinematographer, budget and box office (kept in their own currency, never assumed to be dollars).
  - "If you loved this…": TMDB only, and only real links: the same collection, other films by the same director, other
    films by the same composer (TMDB key needed for the last two).
- **Privacy, speed, battery:** looked up only when a title page opens in the Journal design, for titles with an IMDb id;
  only that id is sent (no account, nothing about you). One Wikidata request and one Wikipedia request, then cached on
  the phone for a week. Nothing is downloaded on other pages, and playback and sources are untouched.
- **Left out, because they can't be built honestly from these sources:** "Wait, really?" reveal cards, "Three things you
  missed", the "Did you notice?" quiz, a numbered "surprising facts" list (choosing which facts are "surprising" would be
  invention), a timeline (dates in the article text aren't reliable enough to lay out), and a second full-width still
  (TMDB gives one backdrop here). No IMDb trivia or goofs (no API; scraping isn't allowed). No on-device AI rewriting:
  the text is quoted as Wikipedia has it. English Wikipedia only for now.
- **Not tried against the live services from the build machine** (its network doesn't reach Wikipedia); the parsing is
  tested on sample answers in the services' formats. Tests: BeyondTheFrameParsingTest (sections → stories, headings →
  sections, sentence-end trimming, the pull quote, Wikidata facts and currencies, only IMDb ids go into the query, the
  three-item threshold, the cache) and JournalDesignTest (the page, "not enough material", the link only with material).
  Pictures: `docs/journal/beyond_the_frame_1.jpg`, `_2.jpg` (sample text written for the test, not a real article).

## 2.13.6 (versionCode 63; owner said "Build"): Cinema Journal, owner's feedback on 2.13.5
Journal design only (phones); the classic look and TV are unchanged.
- **Collection has four tabs: Library · Watching · Passport · Sources** (owner: "That cinema passport and Sources can go
  in different tab in collections..Like Library, Watching, Passport and Sources"). Library: Watchlist, Favourites,
  Moments, Museum (the passport card is gone from here). Watching: Continue Watching, then Recently Played (owner:
  "Keep them up"), with the line "Finished, or stopped in the first 30 seconds" under Recently Played (owner: "Yes add it"). Passport: the cinema passport page itself, as a tab (no back arrow). Sources: Open a video, Play a
  link, your servers and Playlists. Same small-capital tabs as before; the four fit on one line of a phone.
- **"More" links in the journal's own style:** brass words with a small arrow, no fill or outline (never a button), each
  shown only where there is real content behind it.
  - *Show complete synopsis ↓ / Show less ↑* (opens in place): the title page's story, episode synopses ("Full synopsis ↓",
    shorter as it repeats down the list; owner), and on a person's page "Show complete biography". It appears only when the text is really cut off.
  - *Read the full story →*: Home's day feature (replacing the READ MORE button) opens the title's own page (whole
    story, cast, trailers, Behind the film). On a title page, under "DIRECTED BY", it opens the director's page
    (TMDB biography and films); shown only when TMDB knows the director (needs a TMDB key).
  - *Discover more →*: under the curator's shelf when it is the top-rated shelf (opens Top Rated Movies), and under
    the similar films on a title page ("Discover more Drama", opening that genre's page).
  - Not done: a separate long-form "editorial reading page" with trivia and production notes. Dipash has no such text
    beyond the TMDB story, credits and Behind the film, and writing it would be invented. "Discover more" isn't shown
    under a "Because you watched" shelf, because there's no page of exactly those films to open.
- Tests: JournalDesignTest (the four tabs fit on one line, Watching and Sources hold their own parts, the passport
  inline, the classic Watch page unchanged, the links open where they say and the synopsis link only when cut off). 532 tests, passing.

## 2.13.5 (versionCode 62; owner said "Build"): Cinema Journal design, phase 1 (Android phones only)
Owner's brief: the "Cinema Journal" direction (an editorial film journal instead of the usual streaming layout), Android
app only, "so i can test easily, dont touch anything else". It is a switch, so both looks can be compared:
**Settings → Appearance → Cinema Journal design** (off by default; kept on this device only, not in backups or sync).
TV, the player, playback, add-ons, sources and the iOS app are unchanged; on a TV the switch isn't shown and does nothing.
**Phones only (owner: "I want only for android mobile"):** on tablets (smallest width 600 dp and up) the switch isn't
shown and a saved "on" does nothing, the same as on TV.
- **Colours and type (whole app while on):** the brief's palette (obsidian #101112, graphite #191A1C, elevated
  #252629, paper #E9E4DB text, muted #AAA69E, brass #B98B64 accent; muted wine and sage for highlights and success).
  Screen and section headings use the serif display face (DM Serif Display, already bundled; Cormorant isn't
  bundled and no font is downloaded). Theme and accent choices come back when the switch is off.
- **Four sections:** Journal (Home), Discover, Collection (Library), Settings, as spaced small-capital words with a thin
  brass rule over the one you're in. The Watch page (your sources and
  what you've played) lives inside Collection: "LIBRARY · YOUR SOURCES" at the top of both pages switches between them.
- **Journal home:** masthead (Dipash., today's date, "The Daily Edition · Nº <day of year>", "Tonight deserves a good
  story."), the day's feature (since One film tonight replaced Tonight's pick: the first banner title; whole picture, title in the display face,
  year and genres, its own story, Watch film / Save / Read more), Continue your story (landscape pictures, thin brass
  progress line, "46% watched", next episodes), Your scenes, The curator's shelf (one large poster and two offset,
  then numbered lines; "Because you watched …" when there is one, else top-rated), A world worth exploring (one wide
  picture and two posters, off-centre), From the archive (top-rated films at least 15 years old, two staggered
  columns), Recently released (this year's films as an editorial list), then rows only where a row fits: series,
  saved for later, more "Because you watched", add-on catalogues. A film isn't repeated within the page. The page
  takes a faint colour from the feature's picture behind the masthead (still, no animation). No invented reviews,
  notes or ratings: headings are the journal's voice, the words under films are their own stories.
- **Not in phase 1 (the brief's later phases):** see phase 2 below for Discover and the title pages; still to come:
  "Source Atelier", personal named collections, the redesigned player, the Film Journal record.
- Tests: JournalDesignTest (the Journal home's sections, Watch film plays the feature, the classic Home when off, the
  four sections with Watch inside Collection). Pictures in `docs/journal/` (test artwork; real posters on a phone).
  517 tests in all, passing. **Not tried on a phone yet.**

## 2.13.5 (versionCode 62): Cinema Journal design, phase 2 (Discover, search, title pages)
Owner: "Try second part too". Same switch, same limits: only while Cinema Journal is on, Android phones only; TV,
the player, playback, sources and iOS untouched, and with the switch off every page is exactly as before.
- **Discover:** "DISCOVER / Find your next obsession." in the display face over the search field; "Tonight I want" lists
  the six moods as numbered lines (each opens the same mood catalogue as the Catalog menu: its genres, rated 6.5+,
  nothing you've finished; tap the one showing to go back to Popular); the four filter menus as before; the list name
  in serif; results as a gallery of mixed sizes (one wide picture with its story, then two posters, then three). Infinite scroll, long-press menu and shared-picture opening work as before.
  The brief's own moods ("Mind-bending" …) and natural-language search ("like Interstellar but less sad") aren't
  added: they'd need data Dipash doesn't have; the app's six existing moods are shown instead.
- **Search results:** People row as before, then Films and Series as an editorial list (small poster, name in serif,
  year and genres, first lines of the story). No recent-searches list: Dipash doesn't keep search history, and adding
  one wasn't asked.
- **Movie and series page:** "THE FEATURE PRESENTATION" / "THE FEATURE SERIES", the title in the display face instead of
  the logo, genres in small capitals; a brass square-cornered "WATCH FILM" (or "RESUME S1 E2" / "PLAY S1 E2") with the
  same spinner, prefetch and ⋯ menu; the round buttons, facts, ratings and Why line unchanged; the title's own story
  set as an article: its first sentence as a serif pull quote beside a brass rule, the rest below (Read more);
  "DIRECTED BY" over the names. Cast, makers, trailers, collection and recommendations as before.
- **Series episodes:** "THE EPISODES / Season 1" heading, the seasons as small-capital words with a brass line under the
  one shown, each episode with "EPISODE 3 · date · WATCHED" over its name in serif; tap, the files button, hold to mark
  watched and Safe Story Mode all work as before.
- Tests: 8 more in JournalDesignTest (Discover and its mood list, the showing mood goes back to Popular, classic
  Discover and title page when off, search lists, Watch film plays, season switching, the pull-quote split, gallery
  rows always fill the line; the switch is offered on phones, not tablets). 527 tests in all, passing. Pictures in `docs/journal/`. **Not tried on a phone yet.**

## 2.13.4 (versionCode 61; owner said "Build" to the key window for these two fixes)
- **TV crashed on "Show links" (owner's photo, 2.13.3: "Key … was already used").** Comet listed one StremThru link
  twice with the same text and no torrent hash, and the TV source list used that text as each row's key; Compose's
  lists close the app on a repeated key. The phone list had no keys, which is why phones never crashed.
  - Every list key in the app that comes from add-on, catalogue, TMDB or server data now goes through one helper
    (`uniqueKeys`): the first use stays, a repeat gets a counter. TV: sources (also two add-ons with one name), every
    TV row (TvFocusRow: cast, seasons, episodes, videos, people, known for, credits, Watch, search rows), Home rows
    and cards, Search results, catalogue grids, Library. Phone: posters rows, cast rows, person page, Discover and
    catalogue grids, your own servers' folders, source list headers.
  - Both copies still show (nothing is hidden); each is its own place for the remote.
  - Test TvDuplicateKeysTest: the owner's two identical links plus two add-ons with one name, and a catalogue listing
    one title twice. On 2.13.3's code both throw the owner's exact error; they pass now. 506 tests in all, passing.
- **One-tap played the Tamil file (owner: "I need to select man, it plays tamil", Ramayana 2026).** Comet's text named
  Tamil in the file name and ended with the flag line "🌎/🇬🇧/🇮🇳"; the flags were read as English and Hindi, so the
  Tamil file counted as English (one-tap) and ranked first for English-then-Hindi (source list order).
  - Words now win over flags: when the text names a language in words, the flags are ignored. Flags still count when
    no language is named. A language named for subtitles ("Eng Subs", "English Subtitles", "ESub") isn't the sound.
    🌎 says nothing.
  - The code is the key window's (built into the 2.13.4 APK); it replaced an equivalent version first pushed here.
  - Tests LanguageFlagsTest and StreamLanguageWordsTest (the owner's exact Comet text): Tamil only; behind an English
    file and a Hindi file for [en, hi]; one-tap plays the English file; subtitle mentions and 🌎 aren't audio.
    514 tests in all, passing.
  - The iPhone/Apple TV app reads languages the same old way; not changed here (TV-only work).

## 2.13.3 (versionCode 60; built by the key window from e12f821)
- **The side menu from every page (owner: "Back does goes back one step a time and I dont know how to go to home, it
  takes multiple clicks, the left button in the remote should open it").** Back itself was working one step at a time
  (TvBackTest, TvTitleBackTest). What was missing was a short way home: the menu existed only on the five tabs.
  - Left from the leftmost item on any TV page (title, person, sources, lists, settings pages, Discover) opens the
    side menu at the tab the page was opened from. Anything that uses Left itself (a row's cards, a text field, a seek
    bar) still gets it first; only Left that finds nothing more to the left opens the menu.
  - On a page that isn't a tab the menu is drawn over the page only while the remote is in it. Right goes back into
    the page: to the part the remote left (its list or row), then the first item there, not always the exact card.
  - Choosing a tab from there drops the pages opened on the way: Home is one press, and Back from Home has nothing old
    to step through. Choosing the tab the page came from goes back to that tab.
  - Back while the remote is in the menu goes to Home from any page; on Home, Back twice leaves the app (unchanged).
  - Not done: long press Back for Home. The app uses Android's newer Back handling, which on Android 13 and later
    doesn't pass the Back key to the app as a key, so a long press can't be told apart reliably.
  - Tests: TvMenuEverywhereTest (whole app, remote keys): Discover → a title → a person, Left until the menu (it
    opens at Search), Up, OK on Home lands on Home with nothing behind it (Back from the menu asks to leave). Also
    Back with the menu open, Right back into the page, and the page's own tab.

## 2.13.2 (versionCode 59; built by the key window from c097766 plus the TvSettings fix, the same as 273b010)
The APK holds one-tap's ready-links-only rule, the "not available" clip guard, prepared links per episode, Playback
info "Chosen", the title page fixes below and the TvSettings fix.
- **The title page still opened with its top cut off (owner's photo, Harold and Maude, 2.13.1).** Found: on devices that
  report the leanback feature (Google TVs), Compose 1.7's own default keeps the focused item about 30% down every list
  (its "pivot"). Robolectric doesn't report that feature, so the tests never saw it. On the TV, focusing Watch now
  pushed the head up, and on Home it fought the app's own "bring the row up" (extra scrolling on every move). The TV
  theme now sets the plain rule (scroll only as much as needed), so the TV behaves like the tested layout. The head's
  "show the top" also waits a moment after the focus move, as the rows already did.
  The head also fits one screen: system text followed up to 1.15×, logo or title up to 80 dp, genres and director on
  one line, story 2 lines, "why" 1 line. The test now also checks the first view (no key pressed) with a tall logo,
  1.7× text and the leanback feature on. It does not reproduce the TV's timing, so the photo case isn't proven by a
  test; the cause (the pivot) is confirmed in the library's code.
- **TV Settings crashed on opening (owner's photos, 2.13.1): "Key This device is missing in the map".** "This device"
  joins the sections once the device is known, a moment after the page shows, and the pane's focus map was built once
  without it. It is now rebuilt when the list changes, and a missing entry is skipped. Test
  TvStage3Test.settingsSurvivesThisDeviceArrivingLater reproduces the crash on 2.13.1 and passes now.

## After 2.13.1: one-tap Play and "requested stream not found" (in 2.13.2)
Owner on 2.13.1 TV: "on lot of videos requested stream not found, it plays when select source manually". Dipash has no
such text, so it comes from the add-on or debrid side: a short clip the add-on plays when it can't serve a link.
Without the owner's photo the exact add-on isn't known, so three causes are closed off:
- **Links not marked ready were taken as ready.** One-tap Play counted a debrid link as ready unless its text said
  "download". It now also reads ⏳, ⬇️, "uncached" and "not cached". When an add-on marks its ready links (⚡, +),
  an unmarked link from it counts as not ready. The stream reader no longer takes "uncached" for "cached".
- **A short clip instead of the video counts as a failed source.** If one-tap Play's link opens a video under a
  minute long (and a film or episode was expected), the player closes it and the next best source plays, with
  the line "<add-on> sent a short "not available" clip instead of the video". The clip's place is not saved, so the
  real video's saved place stays.
- **Prepared links are per episode.** A season pack listed without a file index holds every episode, and a link made
  ready for one episode could have been handed to another. The key now includes the episode.
- **Playback info → Stream → "Chosen"**: who chose the stream (Dipash or you), the add-on, whether its link was marked
  ready (or a torrent through the service), and its name. A photo of it on the phone and the TV shows why they differ
  (owner: "It never does that on mobile").
Tests: OneTapClipTest (6).
- **Setup transfer** carries the debrid keys (tb_key, ad_key, pm_key, the Real-Debrid tokens) and the one-tap order and
  rules, so the TV and the phone should pick alike. The only device difference in the choice is Dolby Vision support.

## 2.13.1 (versionCode 58; built by the key window from 8c9ad23) — TV speed pass (after 2.13.0; owner: "It hangs too much, cant use, what happened to the motto of speed, function and battery?")
Owner said "Build". Found by reading the code: this session has no TV and
no emulator, so there are no frame timings from a device yet. The new Frame meter is how to get them.
- **Watch now froze the screen (owner: "it hangs on watch now... and crashes").** One-tap Play looks through every
  stream each time an add-on answers, and it did so on the main thread, reading each stream's text from scratch every
  time. Measured on the build machine: 319 ms per look at 600 streams (seconds on a TV box, again and again, while
  Prepare links did the same alongside). Each stream's facts are now read once and kept (11 ms per look, test
  StreamPickSpeedTest), and all the looking (one-tap Play, Prepare links, relink, slow start) runs off the main
  thread. A long freeze ends in Android closing the app, which is likely the "crash".
- **The player was checked on a TV.** New test PlayerTvLaunchTest opens the player at 1080p TV the way one-tap Play
  does, presses OK and the arrows, and closes it. It passes, so no TV-only resource fails to load there now.
- **Freezes leave a report.** A watchdog thread checks that the main thread answers. If it hasn't for 3 s, the main
  thread's stack and the last step are saved, and the next launch shows them as "Dipash froze" (photo to send).
  It is off in tests and skips times when the system paused the whole app.
- **Title page head cut off (owner's photo).** The head had a fixed height. With a lot to show (several ratings, a
  long story, larger system text) it either pushed off the screen or squeezed the buttons to a sliver (reproduced at
  1.7× text, test TvTitleTest.aTallHeadIsNeverCutOff, which fails on 2.13.0). It now grows. Focus on the buttons keeps
  as much of it on screen as fits, and Up on the buttons shows the very top.
- **Card pictures were fetched full size.** TV cards (98 dp, about 210 px) asked hosts for no size, so some catalogues
  sent 2000 px originals (1–2 MB each). They now ask for 400 px (posters) and 780 px (wide cards, episode pictures). The
  colour glow now uses the same sized address as the backdrop, so the disk copy is shared instead of a second download.
- **Home recomposed on every remote press.** The focused card and the saved spot were read at the top of TvHome, so
  every arrow press rebuilt the whole screen and every row. They are now plain fields or read only by the hero parts.
- **The hero did too much after each move.** The backdrop's 600 ms cross-fade kept two big pictures alive inside a
  masked offscreen layer. It is now one picture with a 250 ms fade from the old one, which stays up while the new one
  loads, and keeps the TMDB fallback. The text block swaps at once; its 400 ms cross-fade is gone.
- **The colour glow was redrawn over the whole screen on every frame.** That was four full-screen gradient fills each
  frame of any animation, including card focus, row scroll and the glow's own 900 ms colour change. On TV it is now
  painted once into a 192 px picture and stretched (one cheap copy per frame), and the colours change at once. Phones
  are unchanged.
- **Page changes cross-faded two full pages** (320 ms in, 200 ms out). On TV the new page now fades in over 150 ms
  and the old one goes at once.
- **Baseline profile** now covers the TV screens and tv-material, which ran interpreted at first. A sideloaded APK
  gets this after Android's background compile, not at the first launch.
- **Settings → Diagnostics → Frame meter** (off by default, real): counts frames, slow frames (over one refresh) and
  very slow ones (over two) from the system's own frame timings (Window frame metrics). It shows them every 2 s in a
  corner and logs a line every 10 s (tag DipashFrames). Nothing leaves the device.
- Not done yet: the Watch tab's first shortcut card can rest half cut off (waiting for the owner's TV feedback).

## 2.13.0 — TV app, stage 5: the rest (versionCode 57, with stage 4; built by the key window)
With this, no screen on a TV uses a phone layout as it stands.
- **Title page, the rest:** "Why you might like it" under the story; a Memory capsule button among the round icons
  (titles finished or with history); the season's own story under the season chips; a Trailers & teasers row
  (16:9 pictures, OK opens the video); Connections (load by themselves, as on phones): titles where two of the
  people worked together as posters with who, lines from your history, and a "How are these two connected?" button
  that opens the phone's search-and-compare dialog. A series with no episode known yet starts on the first button
  that exists (it could start with nothing focused before).
- **Account, sign-in, setup and list screens** (`feature/tv/TvPage.kt`): Cinema passport, TMDB, MDBList,
  OpenSubtitles, Trakt, the four debrid services, Add-ons, Your devices (Connect), set up from / to another device,
  Remote, your own sources, Playlists and Memory capsule now use one TV layout, as TV settings apps do: the page's
  name and what it is for on the left, its controls on the right at a readable width (not stretched across the
  screen), no phone back arrow (Back works), and the remote starting on the first control. The controls themselves
  are the phone's, so nothing is missing; they are not redesigned beyond that.
- **Full lists** ("See all", genres, catalogues): a TV poster grid (`feature/tv/TvBrowse.kt`) that loads more near
  the end.
- **Back lands where you were:** from a title back to a full list or a person's page, the remote returns to the
  poster you left.
- Checked by `TvStage5Test` (4 tests: the new title-page parts, the page layout with the real TMDB screen in it,
  page words for every such screen, the poster grid). 486 unit tests in all, passing. Not covered by a test: the compare dialog itself (it never
  settles under the test framework, on phones too), and Back landing on the card you left. Pictures in `docs/tv/`.
  **Not tried on a real TV yet.**

## 2.13.0 — TV app, stage 4: Watch, people, Search catalogues (versionCode 57, with stage 5)
On a TV the Watch tab and a person's page are now their own screens, and Search has the phone's catalogues.
- **Watch** (`feature/tv/TvWatch.kt`): a row of wide buttons (Open a video, Play a link, your own sources such as a
  home share or media server, Playlists), then Continue Watching and Recently Played as rows of wide pictures with
  progress. OK plays; the Menu button asks before removing one. The remote starts on the first button.
- **Person** (`feature/tv/TvPerson.kt`): photo, name, job, age and birthplace, film / series counts and years
  active on the left; the biography on the right (7 lines; OK shows the rest). Rows: Known for, then one row per
  job (Actor · 9, Director · 2 …), each poster with its year and role. The remote starts on Known for, with the
  photo and biography still in view; Up reaches the biography.
- **Search catalogues:** two buttons next to Movies / Series. Catalog opens a list from the right with the phone's
  choices (Popular, Top Rated, New this year, streaming services and region, your add-ons' catalogues, moods,
  decades, languages); Year offers Best of a year or a decade. The remote starts on the current choice; OK picks.
- What stage 4 left in phone layouts, and Back to a person's page, are done in stage 5 (above).
- Checked by `TvStage4Test` (4 tests: Watch buttons and rows, removing with Menu, a person's rows and biography,
  picking a catalogue and a year). 482 unit tests in all, passing. Pictures in `docs/tv/`. **Not tried on a real TV yet.**

## 2.12.0 — TV app, stage 3: Search, Library, Settings, player (versionCode 56; built by the key window)
On a TV, Search, Library and Settings are now their own screens; phones and tablets keep theirs.
- **Search** (`feature/tv/TvSearch.kt`): a search box at the top. The remote passing over it doesn't open the
  keyboard: OK does (and the remote's search key), Down or Back closes it. The microphone button next to it searches
  by voice when the TV has a voice search app. With nothing typed: Movies / Series, a genre row, and a grid of
  popular posters (more load near the end). With 2 letters or more: rows of Movies, Series and People (round
  photos; OK opens the person), with "Searching…", errors and "Nothing found" shown in words.
- **Library** (`feature/tv/TvLibrary.kt`): two panes. Left: Watchlist, Favourites (with counts), Moments, Museum and
  Film passport; moving over a shelf shows it, Right goes into it, Left comes back to the same shelf. Right:
  All / Movies / Series, downloads (when there are some), then posters; Moments and Museum use the phone's cards.
- **Settings** (`feature/tv/TvSettings.kt`, `SettingsContent(tvPane = true)`): two panes. Left: the 13 sections
  (This device only when known); moving over one shows it on the right, open, without the fold. The settings
  themselves are the phone's, so nothing is missing or duplicated. The downloads line says "on this TV".
- **Player:** holding Left / Right (controls hidden) now speeds up like rewind / fast-forward (10 s, then 30 s,
  then 60 s steps, added up in the label); one press still jumps by the seek step. OK play/pause, focusable Skip
  intro / Next episode and media-key speed-up were already there.
- **Not on the TV Search (still on phones):** Top Rated, streaming services, add-on catalogs, Best of a year, region
  and languages. The search and the popular grid use the same data as phones.
- Checked by `TvStage3Test` (5 tests: the search box and browsing by type, genre and poster; result rows down to a
  person; OK opening the typing field; shelves following the remote, filtering and back to the shelf; settings
  sections following the remote). The hold-to-seek change has no automated test (it is in the player activity).
  478 unit tests in all, passing. Pictures in `docs/tv/`. **Not tried on a real TV yet.**

## 2.11.0 — TV app, stage 2: title page and sources (versionCode 55; built by the key window)
On a TV the title page and the list of sources are now their own screens (`feature/tv/TvDetails.kt`,
`feature/tv/TvSources.kt`); phones and tablets keep theirs. Same data and actions as the phone pages.
- **Title page.** The title's picture fills the right of the screen and melts (masked) into a glow in its colours;
  logo, year, length, seasons, age rating with reasons, up to 5 scores, genres, story (3 lines) and director on the
  left. Buttons: a white Watch now / Resume S1 E3 / Play S2 E1 pill (focused first, spinner while starting, OK again
  stops), then round icons: All sources, Trailer (when there is one), My List, Favourite. The name of the icon the
  remote is on shows under the row. Rows below, each coming up to the top when the remote moves into it: **Episodes**
  (season chips that follow the remote, then wide episode cards: picture, Next/Resume mark, watched tick, number and
  name, two lines of story; Safe Story Mode hides later ones as on phones; OK plays, holding OK opens all sources,
  the Menu button marks watched), **Cast** (round photos, OK opens the person), then the film's collection,
  Recommendations and More like this as poster rows. Every row comes back to the card you left; Up from the rows
  returns to the button last used; Back from sources or a person lands on the same button, episode or card.
- **Sources.** Two panes. Left: the picture, S1 E3 and episode name, show name; the add-ons as a list with their
  counts ("…" while searching, "!" on an error), All, and Refresh. Right: each source as a card with quality and
  service ("2160p · TorBox ⚡ Instant"), "Probably another title" when it is, two lines from the add-on, and up to 8
  badges. The remote starts on the first source as soon as one arrives; Left goes to the add-ons, Right back to the
  source you were on. OK plays (with the Real-Debrid WEB warning as on phones); holding OK offers Download. Notes
  for no stream add-ons and for torrents without a debrid account have a button to fix it.
- **Not on the TV title page (still on phones):** Connections and "How are these two connected?", Memory capsule,
  the Download button (Download stays on a source, by holding OK), the Trailers & teasers row (the Trailer button
  plays the official one), watched ticks in the collection row, the season poster and story, and "Why you might
  like it".
- Checked by `TvTitleTest` (7 tests: Watch now plays, the buttons and their names, down to cast and recommendations
  and back up, a series resuming on S1 E3, seasons following the remote, the first source playing, filtering by
  add-on). Pictures use artwork drawn on the spot (`FakeArt`); the stage 1 Home pictures now do too. Small JPEG
  copies are in `docs/tv/`. 473 unit tests in all, passing. **Not tried on a real TV yet.** Stage 3 followed (above).

## 2.10.0 — TV app, stage 1: side menu and Home (versionCode 54; built by the key window)
A separate TV layout, not the phone screens stretched. On a TV (and only there) the app now has its own side menu and
its own Home; phones and tablets are unchanged. Built on androidx.tv:tv-material 1.0.0.
- **Side menu** (`navigation/TvRail.kt`): a thin column of icons only (Home, Search, Watch, Library, Settings) on the
  left, always 76 dp wide, so it never covers the page (owner: no names). Pressing Left from the first card focuses
  the current tab (white circle; the current tab's icon is gold); Right goes back to the card you left.
- **Home** (`feature/tv/TvHome.kt`): the focused title's picture fills the right of the screen and fades into the
  page; its logo or name, year, genres, rating and story sit top-left (or "49 min left" for Continue Watching). Rows
  below: Continue Watching (wide cards with a progress bar), Up next, Featured, Watchlist, Because you watched,
  Movies, Series, New, Top, then add-on rows. The focused row moves to just under the title; the picture changes
  once the cursor rests 0.38 s (so fast scrolling doesn't load every picture). Down/Up go row by row and come back to
  the card you left in that row; OK on Continue Watching resumes, on Up next plays the next episode, elsewhere opens
  the title page. The app returns to the same row and card after the title page.
- **Cover colours glow over the page** (as on the phone Home): the focused title's picture colours wash the whole
  Home softly (`AmbientGlow`, still on TV); the picture itself melts away with a mask instead of a dark painted fade,
  and the glow eases in from the side menu. A test draws a sunset picture on the spot to show it (`home_glow`).
- **TV player: picture size always on screen.** The Fit button (OK cycles Fit, Fill, Zoom, Stretch; long press for
  16:9, 4:3, Original) now shows on TV even with Simple controls. Lock and picture-in-picture are hidden on TV.
- **Behind the film removed** (owner: it mostly showed only a Wikipedia link). Wikidata records the facts for few
  titles, and TVs can't open the link. The row, its state, the facts query and its 4 tests are gone; the Wikidata
  photos for cast without a TMDB photo stay.
- Checked by `TvAppTest` at 1920 × 1080 (Robolectric + Roborazzi pictures, D-pad presses): 6 tests. Pictures show
  placeholder colours because the test sandbox can't load artwork. 466 unit tests in all, passing. **Not tried on a
  real TV yet.** Stage 2 (title page, seasons, sources) and stage 3 (Search, Library, Settings, player) still use the
  interim TV versions of the older screens.
- The 2.9.3 changes (TV title page column, Watch-now crash fix) stay in the code but 2.9.3 was never shipped.

## 2.9.0 (Batch G; not built yet: the key window builds and signs it)
versionCode 50, versionName "2.9.0" ("2.9.0-noai" with `-PnoAsk`). Compiled and unit-tested only (458 unit tests, all
passing, 13 of them new in `BatchGTest`; `assembleDebug` passes with and without `-PnoAsk`). **Not tried on a phone or
TV**: the panel sizes, swipe-to-close, the card animations and D-pad behaviour of the new Home row have not been seen
on a screen. Same spec and setting name as iOS 0.11.0. No new kinds of network call: the cast is the same TMDB credits
call "Who's in this" makes (now also made on the first subtitle line when Who's who is on and a TMDB key is set), plus
the cast photos for the cards (through Coil's cache).
- **TV title page (owner, Sony TV: the phone layout stretched, the cursor vanishing).** On TV the picture stays behind the page on the right, fading into it, and the logo, buttons and story sit in one left column (at most 560 dp): Watch now at a normal width (not across the screen), the round buttons side by side, the story at four lines and no longer a focus stop. While the remote is in that column the page stays at the top. Every control on the page now shows the focus ring (⋯, Play, genre pills, people, episodes, episode files, Behind the film); before, some took focus with no ring, which looked like the cursor disappearing. Not yet seen on a real TV.
- **TV: Watch now crashed every time (owner's crash report).** The player's button background (player_action.xml) named a theme attribute inside a selector, which Android can't resolve there (Resources$NotFoundException in bindControls), and that background is only set on TV. It is now a plain ripple with the same gold focus outline. Tests inflate it as on a TV and check that no drawable names a theme attribute that way again.
- **Title page picture edge to edge on phones, and Connections load by themselves.** The whole 16:9 picture now starts at the very top of the screen (the status bar sits over it on a light shade), no strip above and nothing cropped. Connections ("Also together in…") load when the section comes near the screen; the button stays only to try again after a failure.
- **Phone Home banner edge to edge again (owner's reference picture).** The picture fills the width from the top of the screen (1.28 × width, 440–600) and melts into the page; logo, facts and buttons sit over its lower part from the left. The poster card of 0.11.0 / 2.9.0 is gone. TV and tablets unchanged.
- **Saved scenes play in the same file.** A moment also keeps the file it was saved in (release name) and the title's year. Playing it again waits up to 8 s for an add-on to list that same file and takes it. If none does, the usual choice runs with the year known, and streams whose name is the film's name followed by a number, roman numeral or "Chapter" ("Insidious Chapter 2" for Insidious) count as probably another title for films. If the file that opens is more than 3 min and 4% longer or shorter than the saved one, the player says so for 7 s and points to Sources. Moments saved before this have no file or year: only the sequel and length checks help them.
- **Your scenes** (Home, after Continue Watching; phones, tablets and TV). A moment now also keeps `line` (the subtitle
  line on screen, cleaned, at most 140 characters) and `scene` (lines from 10 s before to 10 s after, at most 12, as
  `{"ms", "text"}`); older `moments.json` files load unchanged, unknown fields are ignored, moments stay on the device.
  The words come from `SceneText.capture` (`core/data/moments/SceneText.kt`) over the subtitle file the player already
  read for Find a line when that is the playing subtitle; otherwise over the lines the player itself showed in the last
  30 changes of the subtitle (so the scene then only reaches back, not forward). Nothing is downloaded for this, and
  with subtitles off both are empty. Row: newest first, up to 20, only when there is a moment; 16:9 card with the
  frame picture (else the backdrop) and the film/show name over it, the line in quotes (else the note, else the time)
  and "1:42:10 · S1 E2" under it. Select plays from there (the same path as Library → Moments). Long-press / long
  select (or the Menu key on a remote) offers Play from here, Show the scene (only when there is a scene: the lines
  with their times) and Delete (with confirmation): Moments had no action sheet before, only note and delete buttons.
  "See all" opens Library → Moments.
- **Smaller player panels** (`CinemaPanel`): a full-height strip on the right, min(380 dp, 34 %) of the width on phones,
  min(420 dp, 34 %) on tablets (smallest width 600 dp and up), 30 % (at least 520 px) on TV; surface at 80 % opacity,
  rounded inner corners, the film beside it is no longer dimmed. Taller-than-wide windows (split screen; the player
  itself is landscape-only) get a bottom sheet of 45 % of the height. Swipe the strip right (the sheet down, from its
  top) or tap the film to close; sliders keep their sideways drags. Back still steps back through pages. Values on the
  right of a row are capped at 40 % of the strip so titles wrap to two lines instead of being cut. No content removed.
- **Who's who cards** (`core/player/CharacterCues.kt`, view in `WhoCards.kt`). Matching and timing are as specified
  (first 15 billed, candidate names, generic and everyday words, whole-word accent-folded match, once per person per
  playback and not again for the same title within 24 h (kept in `files/whocards.json`), not in the first 20 s or the
  last 10 %, one at a time, 40 s apart, a waiting match dropped after 60 s, hidden while controls or a panel are open,
  while locked and in PiP). One addition: full character names made only of generic or describing words ("Police
  Officer", "Young Man", "Guard #2") are skipped too. Checked against the line on screen when it changes (the player's
  own subtitle callback, so nothing runs with subtitles off) and on the existing 5 s save tick for a waiting card; no
  new timer. Display: **Card** (slide in from the right, upper third, 56 dp photo, character in bold, "played by …",
  4 s; fades instead when Android's animations are off; tap opens Who's in this at that person), **Ring** (44 dp photo
  with a ring that pulses twice, 6 s; tap shows the card on phones; on TV it never takes focus) or **Off**. Without a
  TMDB key: nothing. Setting "Who's who on screen" in Cinema Tools (Viewing) and Settings → Player; `whoCards`
  ("slide" | "ring" | "off") in backups and setup transfer, restored only when the value is known.

## 2.8.0 (Batch F; not built yet: the key window builds and signs it)
versionCode 47, versionName "2.8.0" ("2.8.0-noai" with `-PnoAsk`). Compiled and unit-tested only (445 unit tests, all
passing, 16 of them new in `BatchFTest`; `assembleDebug` passes with and without `-PnoAsk`). **Not tried on a phone or
TV.** Same spec and wording as iOS 0.10.0; the iPhone-style capsules JSON is tested against a hand-written sample, not
a file from a real iPhone. Everything is local: no new network calls.
- **Memory Capsule** (`core/data/capsules/Capsules.kt`, UI in `feature/capsules/`). One capsule per title key (series:
  the show key), kept in `files/capsules/capsules.json`. Fields exactly as on iOS (`key, title, type, year, poster,
  createdAt, updatedAt, watchedAt, momentId, momentMs, line, lineMs, feelings, rating, note, sealedUntil`, times in epoch
  ms). Editor: Favourite moment (this title's saved Moments, or the hint to save one with the player's bookmark /
  Time Machine → Save this moment), A line to remember (+ **Find the line** only when the title's subtitle lines are on
  the phone: the player now keeps the lines it already read for Find a line, up to 40 titles in `files/capsules/lines`;
  nothing is downloaded for this), How it made you feel (12 chips, up to 3), Your rating (1–10, clearable), Note to
  your future self (1,000 characters), Seal it (a year from now or a date; "Sealing just hides it from you until the
  date; it isn't encrypted."). Save is enabled once one field is filled. The card: backdrop wash, title · year,
  "Watched <date>", the moment's picture, the line in quotes with its time (films play from there through one-tap
  Play; series open the title page), feelings, rating, the note in serif italic, Edit / Delete (with confirmation).
  Sealed: "Sealed until <date>", contents hidden, tap shows "This capsule opens on <date>.", no Edit.
  Where: title page ⋯ → **Memory capsule** (titles with any history, or with a capsule). **Prompt**: when playback
  itself reaches the end (the existing 90% / ended rule; not marking watched by hand, not Trakt imports), the title
  waits; the title page then shows the small card "Save a memory of <Title>?" (Save a memory / Not now) for a film, or
  for a series only if the finished episode is the last released episode of the latest season. Home shows it for
  films too. It is shown once per title (shown = recorded in `capsulePromptsDismissed`, local only). Not shown on TV.
  **Sync**: "capsules" (array) is in backups, setup transfer, Dipash Connect sync and the sync file, both ways; merged
  by key, the newer updatedAt wins; unknown fields ignored.
- **Cinema Museum** (Library → **Museum** shelf). "On this day" card ("A year ago today you watched <Title>" / "3 years
  ago today …", "…and 2 more"), also on Home (top of the rows, × hides it for the day) only when it exists. One gallery
  per year, newest first: "<n> films · <m> series · <h> hours" from local history (finished lengths plus unfinished
  positions; hours left out when nothing recorded a length), posters in a row in finishing order, a star badge on
  titles with a capsule (a lock when sealed). Tap → capsule, else title page. Tap a year → "Your <year> in film":
  favourite feelings, highest rated (top 3), first and last film, only lines with data (sealed capsules don't count).
  Empty: "Your museum fills up as you finish films and series."
- **TV**: Museum works with the D-pad (cards, year headers and rows are focusable); capsules can be viewed, not made
  or edited ("Edit on your phone"); no prompt.
- **Limits, honestly**: a film's finish date is its history entry's last change, so titles imported from Trakt or a
  backup land in the year they were imported/marked. Most-watched person is left out (no local people data without
  network). Moments are not synced, so a capsule from another device shows the moment's time on the title's artwork,
  not the frame. The date picker and the prompt timing have not been tried on a device.

## 2.7.0 (Batch E; not built yet: the key window builds and signs it)
versionCode 46, versionName "2.7.0" ("2.7.0-noai" with `-PnoAsk`). Compiled and unit-tested only (429 unit tests, all
passing, 26 of them new in `BatchETest`; `assembleDebug` passes with and without `-PnoAsk`). **Not tried on a phone or
TV, and never run against the real Wikidata service** (the build sandbox can't reach it): the SPARQL parsing is tested
against hand-written answers in Wikidata's documented JSON shape only. Same spec and wording as iOS 0.9.0.
- **Connections** (title page, below Cast; needs the TMDB key like the Cast/Makers rows; `core/data/metadata/Connections.kt`).
  Nothing is fetched until **Show connections** is pressed. Then up to 8 people (the director, the top 6 cast, a writer,
  the composer, the cinematographer) have their TMDB combined_credits fetched in parallel (cached for the session and
  on disk for 7 days in `cache/tmdb-people`). "Also together in…": up to 10 cards (poster, title, year, "Christopher
  Nolan · Michael Caine") for other titles with at least two of these people, most shared people first, then
  popularity, then votes; this title, talk/news/reality shows, "Self"/"Himself"/"Herself" credits and award shows are
  left out (PersonFilter). "From your history": up to 5 lines such as "Cillian Murphy was also in Peaky Blinders, which
  you finished", from local history only; a finished title counts only once its TMDB id is known (Déjà vu stores it),
  so titles finished before 2.7.0 appear after the Déjà vu backfill has run.
  **How are these two connected?** (title page ⋯ menu, TMDB key): TMDB search for a second title (one request per
  search), then both titles' credits (2 requests). People in both: "Michael Caine was in both" with their roles in each.
  None: one-step links from A's and B's top 8 people (at most 16 credit requests, cached), e.g. "Tom Hardy (Inception)
  and Charlize Theron (Mad Max: Fury Road) were both in The Italian Job", only when the credits say so; otherwise
  "No direct link found between these two."
- **Déjà vu** (`DejaVu.kt`, TMDB key). When a title becomes finished (played to 90%+ or marked watched) its TMDB keywords
  are kept on the phone (`files/dejavu/keywords.json`, forever; 2 requests per title: find + keywords). The first time a
  reason is needed with fewer than 20 finished titles having keywords, the 20 most recently finished are filled in
  (once per app session; 4 at a time). On a title page for a title you haven't finished, under the facts: "Why you
  might like it" / "Shares heist and dream with Inception, which you finished", only when one finished title shares 2+
  keywords (stop list: based on novel or book, sequel, duringcreditsstinger, aftercreditsstinger, woman director,
  remake, biography, 3d, anime, live action). The 2 rarest shared keywords are named, with up to 2 finished titles that
  have both. The page's own keywords come with the existing details request (series now ask for keywords too).
  Recommended titles show the line on their own title page, not under the cards (that would need a request per card).
- **Behind the film** (removed after 2.9.2; kept here as history) (title page, IMDb-id titles, no key; `Wikidata.kt`): a collapsed row; opening it sends one SPARQL
  request to query.wikidata.org (User-Agent "Dipash/<version> (movie app)", through the app's OkHttp client and DNS),
  cached 7 days per IMDb id. Lines only when Wikidata has them: Based on (with the author), Inspired by, Filmed in (up
  to 5), Set in, About, Original language; English labels, else the label in the title's original language. Footer
  "From Wikidata" and "Read on Wikipedia" when there is an English article. Nothing: "Nothing recorded for this title
  yet." Country of origin (P495) is read but not shown (the spec names no line for it).
- **Wikidata photos**: after the title page's TMDB people load, people with no TMDB photo are looked up in one SPARQL
  request (TMDB person id P4985 → image P18; at most 30 ids; cached 30 days per person, "none" too) and shown from
  Wikimedia Commons (Special:FilePath, 300 px). They sort with the people who have photos. The person page uses the
  same cache (one request if not cached) and shows "Photo: Wikimedia Commons" under such a photo. Commons image
  requests carry the same Dipash User-Agent.
- TV: the new parts are ordinary focusable buttons, rows and a dialog on the same title page; D-pad use not tried.

## 2.6.0 (not built yet: the key window builds and signs it)
Two player tools, plus fixes already committed since 2.5.0. Compiled and unit-tested only (403 unit tests, all
passing; `assembleDebug` passes); **not tried on a phone or TV**, and Ask the Movie has never run against a real
Gemini Nano model, so everything below is untested in real use.
- **Find a line** (Player → Tools → Find a line; `core/player/DialogueIndex.kt`): a text field; as you type (after
  200 ms, from 2 letters) up to 50 matching subtitle lines show in time order as "12:34  line" with the matched words
  in champagne; lines after the current moment carry a small "ahead" label. Tap one to go there (the panel closes).
  Matching ignores case, accents and punctuation ("dont" finds "Don't"), and needs every word, in any order. On TV
  the field takes the D-pad and the on-screen keyboard; its Search key moves the focus to the first line found.
  The lines come from a subtitle file the player already has (the added subtitle that is on, else the newest added,
  else the add-on's in a preferred language), downloaded or opened once per video while the player is open (at most
  5 MB) and read as SRT, WebVTT or ASS/SSA. There was no subtitle-text parser in the app before (auto-sync works from
  when lines show, not their text), so DialogueIndex has the parser. A subtitle shifted with Subtitle timing keeps its
  shift for times and seeks. Subtitles inside the video file (MKV/MP4 tracks) can't be read ahead by media3, so then:
  "No subtitle file for this video yet" and **Get subtitles to search**, which runs the existing online search
  (subtitle add-ons, OpenSubtitles with the user's key) for the preferred languages and reads the best match (trying
  up to 3) for searching only; it is never turned on. Nothing found or no source set up: "Couldn't find subtitles to
  search for this video." TTML files aren't read (treated as no file).
- **Ask the Movie** (Player → Tools; `AskContext.kt`, `AskMovie.kt`), on-device only: Google's Gemini Nano through ML
  Kit GenAI **Prompt API, `com.google.mlkit:genai-prompt:1.0.0`** (the phone's AICore service). The Tools row shows only
  when ML Kit's status check isn't UNAVAILABLE (phones without AICore, most TVs and Fire TV show nothing).
  DOWNLOADABLE: "Download the on-device model (once, over Wi-Fi)", started only when tapped and only on an unmetered
  network (otherwise "Connect to Wi-Fi to download the on-device model"); DOWNLOADING: a disabled "The on-device model
  is downloading". Page: "What's happened so far?", "Who's who?", "Remind me what just happened" (last few minutes
  only, quicker), a field "Ask about what you've seen…", the answer underneath (written as it arrives), Stop, and the
  footer "Answers come only from the dialogue up to now, worked out on this phone. It can't see the picture, so it may
  miss things." Uses the same lines as Find a line (same "Get subtitles to search" when there are none).
  Spoiler-proof by construction: only lines that started by now are used. The seen dialogue is cut on line
  boundaries into ~5,000-character chunks; the last ~3,500 characters go in as they are; each earlier chunk is
  summarised ("Summarise this film dialogue in 3–5 sentences…") and kept per video and chunk (in memory and in the
  app's cache folder, `cache/ask/`, keyed by chunk number plus a fingerprint of its text, so only new chunks are
  summarised later). The prompt: instructions (only from the dialogue, "The dialogue so far doesn't say." when it
  doesn't, never guess about later events, under ~120 words, names as written), summaries, recent dialogue,
  question. Size: the model's own token limit (`getTokenLimit()`, 4,000 assumed if it doesn't answer) at 3.5
  characters a token, 300 kept for the answer; too long → the oldest summaries are merged, then less recent dialogue.
  Runs off the main thread (ML Kit's worker), only while answering; Stop, leaving the page, closing the panel or the
  video ending cancels it, and the model is released when the player closes. A cancelled answer may still finish
  inside AICore (we stop listening; ML Kit gives no hard stop).
  **Privacy note for the owner:** the dialogue, questions and answers never leave the phone. ML Kit itself brings
  Google's datatransport library and, per the ML Kit terms, logs API usage metrics (feature, latency, errors; not
  the text) to Google; it has no documented switch to turn that off. ML Kit also adds a small start-up provider
  (MlKitInitProvider). Both are worth a decision before release.
- Already committed since 2.5.0 (owner reports): **Colour** stage only when colour is really changed (on and not 0),
  added once the video format is known, so HDR/Dolby Vision never restart the player and no "Colour is off for HDR
  video" popup; **people without photos go last** (only the Director job leads the crew row); **Trailers: only the
  studio's own (TMDB official) videos**; titles with none show none.

## 2.5.0 (not built yet: the key window builds and signs it)
Android TV items. Compiled and unit-tested only (384 unit tests, all passing); **not tried on a TV, a Fire TV or any
other device**, so everything below is untested in real use.
- **Watch Next on the Android TV / Google TV home screen** (`core/tv/WatchNext.kt`, rules in `WatchNextRules`):
  one card per title (a show's episodes share one), written when the player saves on pause, stop, leaving the player,
  the end of a video and "Next episode" (not on the 15-second saves while playing). Part-way through (past 30 s, as
  Continue Watching) → a Continue card with title, episode line, poster or still, length, position and last-watched
  time; a show's episode finished with a next aired episode → a Next card; finished film or caught up → removed.
  Removing from Continue Watching and Clear history remove the card; marking watched by hand (also Trakt/backup imports)
  only updates or removes an existing card, never adds one. Program ids are kept in SharedPreferences (`watch_next`).
  Runs only on a TV that has the launcher's TV provider; all provider calls are off the main thread and in try/catch.
  **Fire TV has no Watch Next provider, so nothing appears there.** Uses androidx.tvprovider 1.1.0; no permission.
  A card opens MainActivity by class name: `dipash://play/<key>` resumes the entry only if it is in this device's history
  (with a stream link and not finished; otherwise its title page), `dipash://title/<type>/<id>` (Next cards) opens the
  title page and plays nothing. No browser-reachable intent filter was added for these links.
- **Voice search on TV**: a mic button in Discover's search field (TV only, hidden when no speech recogniser resolves);
  the best result fills the search, which then runs. The remote's search key opens Discover with the field focused;
  a system search (`android.intent.action.SEARCH`, Assistant `SEARCH_ACTION`) only fills in the search text.
- **Fire TV remote in the player** (`TvKeys`): play/pause, play, pause, rewind and fast-forward are handled by the
  player whatever is showing (not while locked); rewind/fast-forward step like holding Left/Right on the seek bar
  (TvScrub: 10 s, 30 s after ~1 s, 60 s after ~2 s, added up in the label). Menu: shows the controls, then opens Cinema
  Tools; with a panel open, closes it. Back unchanged.
- **TV keyboards**: the remaining text fields (pairing code, sync folder/user/passphrase, Dropbox key and code, playlist
  filter, moment note) get Next/Done keys on TV; Discover's Search key on TV closes the keyboard and moves the focus
  to the results instead of dropping it. Manifest already had the leanback launcher category and touchscreen/leanback
  `required=false` (checked, not duplicated); added `<queries>` for the speech recogniser and the TV provider.

## 2.4.2 (not built yet: the key window builds and signs it)
Two owner requests, matched on iPhone with the same wording.
- **Content advice comes in line by line**: in the start plate the rating and its board show first, then each advice
  line fades in and rises 6 dp, 180 ms after the one before (220 ms each), the "Warnings from …" line last. One-shot
  view animations started when the plate appears (`AgePlate.reveal`, delays from `Stagger`); with system animations
  off everything shows at once.
- **Start status line** at the lower centre while a video starts, each a real state, never a timer (`StartStep`):
  - "Hunting for sources…" while one-tap Play is asking the add-ons (and getting the link): the player opens only once
    a stream is found, so this one shows over the screen with the Play button (`StreamsState.starting`); the button's
    spinner stays.
  - "Got one · warming it up" from the player opening the stream until media3 is ready (STATE_READY) or reports its
    tracks (onTracksChanged).
  - "Here we go · rolling the movie" / "· starting the episode" / "Here we go" (local files and links) from then until
    the first frame (onRenderedFirstFrame). Sound-only media: gone when it starts playing.
  - Gone on a playback error or a video no decoder can show, and in picture-in-picture. Larger on TV.
  - No polling and no new timers; nothing runs once the picture is up.
- Tests: `StartStepTest` (every step combination, wording, kinds, stagger with and without reduced motion).
  367 unit tests, all passing. **Not yet seen on a device.**

## 2.4.1 (not built yet: the key window builds and signs it)
Batch A (owner: "Build Batch A"). The other Batch A items (streams looked up when a title page opens, Dolby
Vision labels, streaming services by region, gesture switches) are iPhone catch-ups; Android already has them.
- **Content advice in the player's start overlay**: instead of one rating line with the reasons run together, the
  corner now shows the rating with its board ("UA 16+ · CBFC", "TV-MA · TV Parental Guidelines"), then one line per
  kind of content: the category in bold ("Language", "Violence", "Frightening", "Sex & nudity", "Drugs & alcohol",
  "Themes", or the board's own words), and the level in grey only when the board's own text has one ("Violence ·
  Strong", "Threat" → "Frightening · Mild"). Strongest first, at most five lines, a thin white bar on the left.
  - **Honest levels:** the only source is the rating board's descriptors that TMDB passes on (free, already
    fetched with the rating). Levels appear only when those words include very strong, extreme, graphic, intense,
    strong, moderate or mild. Many boards (US TV especially) give categories without levels, so those titles show
    categories only. No IMDb parents guide data, nothing scraped, nothing guessed (`ContentAdvice`).
  - When the code's board listed no reasons and they were borrowed from another country's board, a small line
    says where they came from ("Warnings from BBFC").
  - The country now travels with the saved rating ("…|~IN", `AgeRating`); ratings saved by older versions still
    read the same, just without the board name.
  - No new network calls, so no cost to speed or battery.
- Tests: `ContentAdviceTest` (levels, categories incl. Brazil's Portuguese descriptors, one line per category
  keeping the stronger level, order, five-line cap, boards, the saved form old and new, TMDB's borrowed reasons, a
  plate render). **Not yet seen on a device.**

## 2.4.0 (built and signed by the key window from android-local 1130fa5)
Android TV / Google TV / Fire TV, the 10-foot pass (owner: "Build both", with Apple TV on the iOS side). **Not yet
tested on a real TV or remote**; the build sandbox has no TV emulator. Phones and tablets look and behave as before:
every change below is behind the TV check (`LocalTv` in Compose, `isTv` in the player) or only shows with remote focus,
which touch never gives. No cost to speed or battery (no new work at start, nothing runs in the background).

- **Sizes and margins**: `DipashTheme(tv = true)` uses 48 dp side margins (about 5% of a 960 dp screen), 168 dp posters
  (about four and a half in view) and every text style 12% larger. Page titles, back headers and the DIPASH mark get 24 dp more
  at the top, and the side menu sits 20 dp in from the left and 27 dp off the top and bottom, for TVs that cut edges.
- **Home**: a lower banner on TV (42% of the width, at most 440 dp) so the first row peeks in, and two lines of
  overview instead of three. Focus still starts on Watch now; rows and Back still return to the card you left (1.9.1).
- **Back to the side menu**: on a tab, Back moves the focus to the side menu at the tab you are on; Back from the menu
  does what Back always did (to Home, then out).
- **Sources page**: the remote starts on the first source; Menu (or holding OK) opens Download where it is offered; the
  list keeps 48 dp from the screen's edges.
- **Player**:
  - Every control shows a gold ring where the remote is: play/pause, skip buttons, the top bar's buttons and the actions
    under the seek bar. Skip intro, Next episode, Stay and the other pills show a white ring.
  - OK presses Skip intro or Next episode while one is offered and the controls are hidden (it used to pause, so they
    couldn't be reached).
  - Holding Left or Right on the seek bar scrubs faster the longer it is held: 10 s steps, 30 s after about a second,
    60 s after about two, and never more than a twentieth of a short video (`TvScrub`). OK confirms; the bar seeks after
    a short pause otherwise (media3's own behaviour).
  - Back hides the controls first, then leaves. Controls stay 5 s instead of 3.5 s.
  - Tools, Subtitles, Audio and the other panel pages: every option is reachable (choices, toggles, chips and the back
    arrow were not focusable before), the first option takes the focus when a page opens, and the focus can't wander
    to the controls behind the panel.
- **TV keyboards**: on a TV, the keyboard's action key submits key and address fields (TMDB, TorBox, Real-Debrid token,
  AllDebrid/Premiumize keys, Trakt, playlists, Play a link) or moves to the next field, so the button behind a
  full-screen keyboard doesn't have to be found. Phone keyboards are unchanged.
- **Not done**: a separate TV home (e.g. a Leanback-style "Now playing" row on the launcher), voice search, and
  checking it on Fire TV's own keyboard and remote.
- Tests: `Release240Test` (scrub steps, OK on a prompt, TV sizes against phone sizes, first source focused at TV size).
  348 pass.

## 2.3.3
Built and signed (by the session with the key, from android-local a65bc85); not tested on a phone yet.

- **Colour changes no longer stop the video** (owner). media3 can add the colour stage only when the video starts, so
  the first slider move, going back to 0, Reset and turning colour off each released the player and reopened the
  stream. Now, while "Adjust colour" is on, the stage is set up from the start (a do-nothing brightness at 0) and every
  change applies live; turning colour off keeps the stage, doing nothing, until the next video (it uses the graphics chip
  while there). Turning colour on during a video adds the stage by switching only the video track off and on (sound and
  the downloaded part carry on; the picture pauses for a moment), with a full restart only if that fails. HDR/Dolby
  Vision still turn colour off (one restart at the start if colour is on). Compiles; not tried on a phone.
- **People without a photo** (owner: "these missed covers look bad"): cast and crew with a photo come first (directors
  stay first), and the rest show their initials on a soft colour picked from the name instead of a flat dark circle.
- **Streams for another title** (owner: "Werewolf by Night" and a 1977 Hulk TV film listed for The Incredible Hulk, 2008; add-ons match torrents by name and sometimes accept a loose match). A stream is treated as probably another title when its file name or description names a different IMDb id, or (with a file name to judge by) for films names a year more than one off (years in the title itself don't count), or has none of the title's words. One-tap Play, Prepare links, the expired-link retry and Download never pick these, unless every stream looks like that (e.g. files under another name); the source list puts them last with "Probably another title · reason". Tested with the owner's examples and false-alarm cases (1917, Blade Runner 2049, accents, series, no file name, non-Latin titles). StreamMatchTest; 328 tests pass.
- **Start watchdog** (owner: "build on those two": starts fast, and says why when it doesn't). When one-tap Play
  picked the stream and no picture has appeared after 15 s while the player is still trying (not paused, no panel
  open, not in picture-in-picture), the player closes and the next best source plays by itself, once, opening with
  "Comet took over 15 s to start · playing 1080p · WEB-DL · TorBox". The slow source is set aside for that video. A
  stream picked by hand is never switched. When nothing else fits, the list opens and says why.
- **Binge match**: the next episode of a show prefers the same release as the one before (same release group, read
  from the file name, e.g. "-NTb", "-FLUX", "[SubsPlease]"; same quality), so audio, subtitles and picture stay the
  same. Only a tie-break: ready-at-once, English, the one-tap order and its rules always come first. Remembered per
  show while the app runs. Used by one-tap Play, Prepare links and the retries.
- **Start-time memory**: Playback info → Start has a new "Usually starts" line: how long each add-on's streams take to
  show a picture once chosen (link + video, the middle of the last 8 starts on this phone), quickest first, e.g.
  "Comet | TB 2.4 s (this one), AIOStreams 6.1 s". Helps decide the add-on order. Kept on the phone only.
  BingeAndStartTest; 333 tests pass. Not tried on a phone.
- **Subtitle auto-sync** (owner, after Stremio's update #92; Stremio keeps it for paying supporters). For subtitles
  added to a video (the add-on's, Find online, loaded files; never the file's own, which are already in step): while it
  plays, Dipash listens to the dialogue in the sound the player already decodes (the centre channel on 5.1/7.1, the
  voice band otherwise; no extra data, no extra decoding) and notes when lines are on screen. After about 2 minutes it
  slides the subtitle up to 20 s each way to where lines show while people speak, then fine-tunes so lines start as
  speech starts. If the answer is clear and 0.3 s or more off, it moves the subtitle for this video and says "Subtitles
  synced to the dialogue (−2.1 s)"; Subtitles → Undo auto-sync puts it back. No clear answer within 8 minutes: it
  leaves the timing alone ("Couldn't tell · use Sync by ear"). Changing the timing by hand stops it for that subtitle.
  Subtitles made for another frame rate: see "Auto-sync, speed included" above. On by default; a switch
  in Subtitles and Settings → Player. Tested on made-up films (late, early, in step, wrong film, after a seek):
  SubtitleAutoSyncTest. Not tried on a phone: real soundtracks with music under dialogue are the open question.
- **When it ends, and a clock** (owner): a tap on the time right of the timeline moves from time left to the total
  length to "Ends 23:42" (allowing for speed, in the phone's 12/24-hour style), kept for every video. A clock at the
  top of the player, off by default (Tools → Controls, or Settings → Player).
- **Subtitle menu shows your languages** (owner): only subtitles in the preferred languages, plus loaded files, tracks
  with no language and the one in use; the rest under "Other languages · N more". 342 tests pass.
- **One-tap add-on install links** (owner, after Nuvio's "Install to Nuvio"). The Install button on add-on setup pages
  (Comet, Torrentio, AIOStreams and others, which open stremio:// links) and dipash://install?url=… links now open a
  small "Add this add-on?" dialog over the page: name, version, what it offers (streams, catalogs…) and the site it
  talks to. Nothing is added until Add is tapped; an installed one offers Update. It goes last in the add-on list.
  The rest of the app, and a playing video, are left as they are. If the Stremio app is also installed, Android asks
  which app opens stremio:// links. InstallLinkTest; 343 tests pass. Not tried on a phone.

## 2.3.2
Built and signed (by the session with the key); not tested on a phone yet.

- **Long-press menu on every cover** (owner: "long pressing covers does nothing"), with a little buzz: Play (films,
  on Home, title pages and My List, which can start one-tap Play; other screens show Open instead), Open, Add to /
  Remove from My List, favourites, Mark as watched (films) and Share (IMDb or TMDB link). Titles from TMDB lists are
  looked up to their IMDb id first (with the user's TMDB key), so the title page shows the same state; Trakt hears
  about list and watched changes when connected. Compiles; 323 unit tests pass; not tried on a phone.
- **Trailers & teasers** on title pages (owner): every YouTube trailer and teaser TMDB lists (English, Hindi or no
  language), trailers first, official ones first, newest first, at most 20, as 16:9 pictures with a play mark and a
  TRAILER/TEASER tag; a tap opens the video on YouTube. Needs the TMDB key (no key: no row). Tested: ordering and
  filtering (TmdbVideosTest); 325 tests pass.
- **Faces no longer cut** in cast and crew photos and the person page (owner): TMDB's portraits are tall with the face
  in the upper third, and the round crop was taken from the middle, cutting off the top of the head; the crop now
  stays near the top. Cast and crew photos are larger (88 dp) with no box around each person (owner).

## 2.3.1
Built and signed (by the session with the key); not tested on a phone yet.

- **Prepare links (always on, no setting).** While a title page is open, after the add-on answers that one-tap Play's
  choice would use are in (the first choice, or every answer, at most 8 s), Dipash asks the debrid service Play would
  use (the preferred connected one, as in Play's own torrent resolve) for the playable link of one-tap Play's top 2
  choices. Only torrents the service reports as already cached are prepared; an uncached torrent is never sent.
  **Honest note: preparing can add those torrents to the user's TorBox or Real-Debrid account before Play is tapped,
  because that is how the service hands out a link. Nothing is downloaded to the phone.** This note is in the code
  (`PreparedLinks`, `StreamsViewModel.prepareLinks`), not on screen, by the owner's choice.
  - Links are kept in memory for 20 minutes, by info hash (lowercase) and file index, and are never logged or saved.
    Each video is prepared at most once per 20 minutes, and preparing stops once a video starts playing.
  - One-tap Play and a source picked from the list play a fresh prepared link straight away; Playback info → Start
    shows Link 0 s. A prepared link that is refused goes through the usual expired-link relink, which drops it and
    asks the service for a fresh one.
  - Limits: with Real-Debrid alone (it doesn't report what's cached) nothing is prepared, since Dipash can't tell a
    cached torrent from an uncached one. Plain links from add-ons (they already are links) aren't touched. Preparing
    runs while the title page is open; leaving the page stops it. Not measured on a device: how much faster Play
    starts, and how a debrid account looks with the extra torrents added.
- **Shorter one-tap settle:** when the first choice isn't in yet, the best stream so far now plays 1.5 s after the
  tap (was 2.5 s), as on iOS.
- **Player start buffer unchanged:** playback already starts after 1 s is buffered (4 s after a stall), so nothing
  was changed there.

## 2.3.0

- **Encrypted DNS is checked before it's used, with fallback** (ported from iOS 0.7.0). At start, after changing the
  choice and when the phone moves to another network, Dipash keeps using the phone's own DNS while it asks the chosen
  service a real DNS question (example.com, RFC 8484, 4 s timeout, one retry, reached at its fixed addresses). Only a
  proper DNS answer counts (HTTP 200, a DNS response to that question, not a server failure or refusal). If the chosen
  service doesn't answer, Cloudflare, Google and OpenDNS are tried in that order; if none answers, the phone's DNS stays.
  Lookups never wait on the check. Settings → Network shows "In use now: …" (it updates while the screen is open) and a
  note when a fallback is in use. The default is still OpenDNS. Unit-tested with a fake probe (order, fallback, a
  choice changed mid-check, the network-change rule, answer acceptance); the real network probe and the
  ConnectivityManager callback have not been tried on a device or on a network that blocks OpenDNS.
- **Start-time breakdown** in Playback info (new "Start" section) and the stats overlay: "Streams 2.6 s · Link 1.1 s
  · Video 3.4 s · Total 7.1 s", the slowest step when the start took over 5 s, and each add-on's answer time (✕ = no
  answer). Streams is the wait from the one-tap tap until a stream was chosen (about 0 when the answers were
  prefetched, 0 for a stream picked from the list); Link is the debrid resolve of a torrent; Video is from the player
  screen opening until the first frame. Sources that don't come from a title's streams (Watch tab, servers, Continue
  watching) show only the Video time. Relinks after an expired link don't carry the earlier breakdown. Unit-tested
  (wording, add-on order, passing to the player, the prefetch's answer times); not checked on a device.
- **Backups include the one-tap order settings**: `oneTapOrder` (list of step codes such as "TB:1080p"; empty means
  the default order), `oneTapRemux`, `oneTap4K`, `oneTapWebOnRd`, inside "settings". The names are the iPhone's
  setting names; the iPhone's portable backup doesn't read or write these fields yet, but it passes settings it
  doesn't know through unchanged. Older backups without them leave the device's choices alone. Because the sync file's
  key vault reuses the backup's settings, they travel there too. Unit-tested.
- **Offline downloads** (same rules as Dipash for iPhone 0.7): a ↓ button on the title page (next to All sources)
  downloads the stream one-tap Play would pick, but only among debrid sources (TorBox, Real-Debrid, AllDebrid,
  Premiumize; torrents need a connected debrid account). Plain add-on links, YouTube, web links and add-on actions
  are refused with the reason. When no debrid source fits, the source list opens, and long-pressing a source there
  offers Download. Nothing downloads unless the user taps Download. Each download is a WorkManager job in the
  foreground (dataSync, progress notification; notification permission asked once, on the first Download), two at a
  time; Settings → Downloads has **Download on Wi-Fi only** (on by default; waits for an unmetered network) and the
  space used. Partial files carry on with HTTP Range after pause, a lost connection or an app restart; a link
  answering 401/403/404/410/451 gets one fresh link (torrent resolved again, or the add-on asked again). Files are
  kept in the app's own folder (no storage permission; removed with the app). Library → Downloads (above the shelf,
  following the All/Movies/Series filter) shows progress, pause / carry on, delete with a confirmation, and the space
  used; tapping a finished one plays it. Play on a downloaded film or episode plays the file on the phone (from the
  saved place) instead of looking for streams; the player's Sources still streams. Rules tested in DownloadsTest
  (check, pick, file names, fresh-link answers, status lines, the saved list).
  Not yet tried on a real phone: the transfer itself, the notification, Wi-Fi waiting and resume after restart were
  only compiled and unit-tested (no emulator in the build sandbox). There is no Download item on episode rows yet
  (use the episode's files button → long-press a source); the Wi-Fi-only setting is kept on the device and isn't in
  backups or the sync file.
- **Colours and title page restyle** (owner: "colours too dull", with another app's title page as the example). Home
  and title pages sit on a coloured wash taken from the artwork: its upper colour at the top easing into its lower
  colour, with a soft brighter glow that drifts very slowly (same battery rules as before). Colourful pixels count more
  than grey ones; the shades stay deep so white text reads well. The title page: logo and genres over the bottom of a
  taller picture, a wide white Play button with ⋯ (all sources, favourite, trailer), a row of labelled round buttons
  (My List, Download, Sources, Trailer, Favourite), bold facts (year, length, seasons, age rating), scores, director,
  the story cut to three lines with Show more, then genre pills. The after-credits badge is gone (as on iPhone). Once
  the picture scrolls away, a bar shows the logo in the middle, back on the left, My List on the right, in the page's
  colour. Light theme keeps two pale pools of colour. Compiled and unit-tested only; not checked on a device.

## v2.2.0: set up from another device, key vault

- **Set up from another device** (Settings → Sync & backup): on the new device it shows a 6-digit code; on a device
  that's already set up, **Send my setup to another device** lists the devices on the Wi-Fi, you type the code, and
  everything comes across in one go: keys and logins (debrid, TMDB, MDBList, OpenSubtitles, Trakt, Jellyfin, Emby,
  Plex, WebDAV, SMB, playlists, the sync file's own settings), add-ons, settings, library and history. Encrypted end to
  end with the Dipash Connect pairing (P-256, AES-GCM), no account. The new device only accepts it while its screen is
  open (10 minutes), then restarts once so every service uses its keys. Already-paired devices send without a code.
  Never sent: the device's own id and the keys that pair it with other devices. Works with Dipash for iPhone and iPad
  0.3.0 in both directions (checked with each side's real code over TCP on the build machine).
- **Key vault**: the sync file (Dipash Connect → Sync file and key vault) can now include keys, add-ons and settings
  ("Include keys"). A new device that opens the same file with the same passphrase gets them all; a key changed,
  added or removed on one device reaches the others at their next sync (whole set, the newest change wins; the first
  sync on a device keeps its own keys and adds the file's). Devices without "Include keys" keep the vault in the file
  untouched. Folder logins and the passphrase are never written into the file. When keys arrive in a running app it
  says so and offers **Restart Dipash**.
- **Dropbox** for the sync file, besides WebDAV/Nextcloud: the user registers a free Dropbox app (App folder;
  files.content.read and files.content.write) and enters its app key, so Dipash ships no key. Sign-in is OAuth with
  PKCE and no redirect (Dropbox shows a code to paste); only the refresh token is stored, Keystore-encrypted. Writes
  use the file revision, so two devices can't overwrite each other.
- Details: **Directors & makers** in one row and **Cast** in another, each swiping sideways.
- Not yet tried on real devices: the Dropbox sign-in against Dropbox itself, and setup between two physical phones
  (Wi-Fi discovery). Backup files still never contain keys.

## v2.1.1: refused links, Cast & crew row

- Error 400 (an add-on such as AIOStreams refusing its own playback link, usually because the debrid service
  couldn't hand over the file) is now treated like an expired link. Dipash first asks the add-ons again for a fresh
  link to the same source (re-opening the same link gets the same answer), and if that fails too, plays the next good
  source by itself, saying why. Sources that failed aren't picked again for that video. Only when nothing good is
  left does the list open. Works for 400, 403, 404, 410 and missing files.
- Details: director, writers and cast are one row of photo boxes you swipe sideways ("Cast & crew"), instead of a
  crew grid and a separate cast grid. On tablets the row runs full width under the story.
- Tests: 279 (new: Release211Test). Not tested on a device: the real AIOStreams failure; the logic is unit-tested.

## v2.1.0: player items, Invisible Assistant, Universe Navigator
- **Your speeds**: Speed page → "Save 1.25× as one of your speeds" (up to 3, never 1×). They show first on the Speed
  page; holding the Speed button steps 1× → your speeds → 1×. Stored in Settings (`player_speed_presets`).
- **Sleep timer "At the credits"**: pauses (with the usual 30 s fade) where the credits start: the server's credits
  marker, else a "credits" chapter, else an estimate (6 % of the running time, 3–9 min before the end), and the page
  says when it is an estimate. Offered only while the credits are more than a minute away. The next-episode
  countdown stays off while it is set.
- **Swipe down in the middle** (Settings → Player): Off (default), Hide controls (or close a panel), Lock rotation
  (toggles; shown on screen), Picture-in-picture. Counts after 15 % of the screen height, only from the middle third;
  brightness and volume keep the outer thirds while it is on.
- **Buffer** (Settings → Player): Normal 30–90 s, or Large 1–4 min with up to 192 MB. From the next video.
- **Invisible Assistant** (Settings → Player, on by default, `core/player/Assistant.kt`, `files/assistant/habits.json`):
  - Audio: the same language chosen by hand in the last 3 different titles goes first for titles without a choice
    of their own. Speed: the same speed (not 1×) in the last 3 titles becomes the start speed for new titles (only
    with Remember speed on). Intro and recap: skipped by hand in 2 episodes of a show in a row, then skipped
    automatically for that show (only where the user's server marks them). Watching one through, or going back into
    one within a minute of an automatic skip, stops it.
  - Every action is announced on screen ("Hindi audio, as you usually choose"). Settings lists what it does now,
    with "Forget what it learned". Nothing leaves the phone; not part of backup or sync.
- **Universe Navigator**: a film's TMDB collection on its page, in release order (TMDB publishes no story order),
  numbered, with ✓ for finished films, "Next to watch" (first released, unfinished), "This film" and "Coming YYYY"
  for unreleased ones. Each film's IMDb id is looked up once (kept for the session) so ticks match history and tap
  opens the right page. Needs a TMDB key; ticks refresh when the page is opened again.
- Night mode and Dialogue Focus were already in the Audio studio (since 1.3); nothing new there.
- Tests: `Release210Test` (10) and the `universe` screen render.
- Not tested on a device: swipe feel, rotation lock, the Large buffer's memory use and the assistant over real use.

## v2.0.1: colour adjustment fix
- Reported on a phone: turning on Cinema Tools → Colour during a 720p HEVC BluRay showed "This phone can't decode it".
  Colour sends the decoder's output into Media3's GPU effect pipeline, which needs a restart; on some phones that
  path fails (most likely HEVC 10-bit). Now, if a decoder or frame-processing error happens while colour is running,
  Dipash turns colour off for that video, restarts at the same position and says so. The Colour row reads
  "Off for this video" and the Colour page explains it. Colour stays on for other videos.
- The exact cause on that phone isn't confirmed (no device here); the recovery covers any failure in that path.
- Tests: `Release201Test`.

## v2.0.0: Companion
- **Player**: the file line (quality · source · size · service) no longer flashes in the middle at the start; only
  the "Resuming from …" line does. The file is still shown under the title in the top bar.
- **Moments (scene bookmarks)**: bookmark button at the top of the player (and Tools → Time Machine) saves the
  title, episode, position and a small picture of the frame (PixelCopy, 480 px JPEG, kept in app storage).
  Library → Moments lists them; tap to play from that point (IMDb titles go through one-tap Play, others replay
  the same link), add a note (up to 120 characters) or delete. Stored in `moments.json` (`MomentsRepository`).
  Not yet part of backup or sync.
- **After-credits alert**: from TMDB keywords "during credits stinger" / "after credits stinger" (movies only).
  Details shows a gold chip; in the player a gold pill appears when the credits start (a "credits" chapter if
  the file has one, otherwise near the end, `CreditsCue`). Hidden in picture-in-picture. Shown only when TMDB
  marks the film, so absence of the chip does not mean there is no scene. Needs a TMDB key.
- **Who's in this**: people button in the player top bar (and Tools). Cast from TMDB (episode credits including
  guest stars for series), or Cinemeta's cast names without a TMDB key. Tap a person for born/died and Known for;
  titles open in Dipash with the video paused.
- **Safe Story Mode**: Settings → Appearance. Episodes after the next one to watch (and not watched) show
  "Episode N", no picture, and "Hidden until you get here".
- **Cinema passport**: Library → Cinema passport. Films and series finished, countries, languages, decades and 13
  stamps, worked out from watch history plus TMDB facts (cached in `passport.json`, at most 80 lookups per open,
  4 at a time). Without a TMDB key only the film and series counts and the count stamps work.
- Tests: `Release200Test` (12) and screen renders `libraryMoments`, `passport`.
- Not tested on a device; after-credits data and cast were not checked live from the build sandbox.

## v1.9.2: Dipash's own DNS
The user found covers and streams faster with OpenDNS set on the device. Now built in, for this app only:
- `core/network/AppDns.kt`: `SwitchableDns`, DNS over HTTPS (OkHttp `okhttp-dnsoverhttps`) to OpenDNS (default),
  Cloudflare or Google, or the phone's DNS. Bootstrap addresses are the services' public resolver IPs.
  Answers are kept 10 minutes; IPv4 first. If the service can't be reached the phone's DNS is used and the
  service is rested for a minute; a "no such name" answer falls back without resting it. Home-network names
  (no dot, .local, .lan, .home, .internal, .home.arpa) always use the phone's DNS.
- One resolver for everything: the main client, artwork (Coil) and video. The player now reads streams through
  Media3's `OkHttpDataSource` with the app's client instead of `DefaultHttpDataSource`, so video uses it too.
- Settings → Network → DNS (OpenDNS / Cloudflare / Google / Phone), kept in SharedPreferences so the first request
  after launch already uses it. Diagnostics shows the DNS in use and which service answered each artwork host.
  Privacy text mentions that addresses are looked up through the chosen service.
- Tests: `Release192Test` (default, caching, fallback and rest, home names, persistence, all clients share it).
- Not checked live from the build sandbox (its network goes through a proxy); fallback keeps the app working
  if a service is unreachable.

## v1.9.1: the TV app with a remote
The user reported the TV app as unusable: nothing seemed clickable and focus jumped around. Phase 16 had never
checked whole-app D-pad navigation. Fixed:
- **Focus ring everywhere**: one app-wide indication (`FocusRingIndication`, provided as `LocalIndication`) draws a
  gold ring and light fill on any focused clickable (settings rows, chips, season tabs, episode rows, side menu).
  Material buttons only tint by a few percent when focused, so `core/design/components/Buttons.kt` wraps
  Button, OutlinedButton, TextButton, FilledTonalButton and IconButton with the same ring and a slight grow;
  screens import these. Cards keep their ring, now 2.5 dp.
- **Carousel on TV**: holds still while the remote is on it; Left/Right move between Watch now, Watchlist and Info;
  Right from Info shows the next title with focus on its Watch now. Only the visible slide exists on TV, so Left
  from Watch now goes to the side menu, not to a hidden slide. Up from a row lands on Watch now.
- **Starting focus** on TV: Watch now on Home, Play on a title, the first section in Settings.
- **Back** puts the focus on the card you opened (`FocusMemory`, kept in each screen's saved state). Rows remember
  the card you left (`focusRestorer`). The side menu is entered at the tab you are on.
- **Remote keys**: OK presses; holding OK or the Menu key does the long-press action (card menus, episode
  watched toggle). Settings sliders change with Left/Right; Up/Down always leave the slider.
- **Direct download link**: CI also publishes `Dipash.apk` and a small download page to GitHub Pages
  (`https://dipash-app.github.io/dipash-/Dipash.apk`), a link with no redirects for TV downloaders.
  Pages has to be switched on once in the repository settings (Source: GitHub Actions); the build cannot do it.
- Tests: `TvRemoteTest` drives Home, Details, Settings, sliders and focus restore with D-pad keys at TV size.
- Not verified on a real TV by the developer (no device in the build sandbox). The screen-render tool cannot show
  focus, so there are no screenshots of the ring.

## v1.9.0: Cinemora becomes Dipash
- **New name**: the app, its home-screen wordmark, the launcher icon (a gold "D" lens with a play mark, also on the TV banner), Dipash Connect and all text say Dipash. The earlier history below still describes Cinemora versions; only the name changed in those notes.
- **New package `com.dipash.app`**: Android treats it as a new app, so it installs **beside** Cinemora, not over it. To bring your library, history and settings across: in Cinemora, Settings → Sync & backup → Back up to a file; in Dipash, the same place → Restore from a file (Dipash accepts Cinemora backups). Then uninstall Cinemora. Logins and keys (TorBox, Real-Debrid, TMDB…) are never in a backup file: sign in again in Dipash.
- **Not compatible with Cinemora** on purpose: Dipash Connect looks for `_dipash._tcp.` on the Wi-Fi, so it won't see Cinemora devices, and the sync file is now `dipash-sync.bin` with a new header. Pair Dipash devices again.
- **New repository**: [Dipash-app/dipash-](https://github.com/Dipash-app/dipash-), with the app's full history. The Android app lives in `android/`, leaving room for `ios/`. GitHub Actions (`.github/workflows/android.yml`) builds `Dipash.apk` on every push to `android/` and publishes it to the "Dipash for Android (latest build)" release on the default branch. A stable signing key can be added as repository or organization secrets (names in the workflow).
- No feature changes from 1.8.2.

## v1.8.2: player items 1–3 from the player spec review
- **Hold to seek**: hold the back or forward button and the target runs, faster the longer it's held (2, then 6, then 18 seek steps a second; `HoldSeek`). The indicator shows the jump and where you'll land, the controls stay up, and the player seeks **once, on release** (one network request), and the jump goes into the Time Machine. A quick press still seeks one step. Holding the screen is still 2× speed.
- **Sync by ear** (Subtitles → Timing): tap "Dialogue starts" when a line is spoken and "Subtitle appears" when its text shows, in either order; the subtitles move by the difference (`SyncByEar`) and it's kept for this video (the choice below can widen it to the series). Taps over 30 s apart are rejected as not the same line.
- **Subtitle style**: Weight (Bold, the old look, or Regular), Box colour (Black, Charcoal, Navy, Plum; with the Box edge) and Line spacing (Normal, Relaxed, Wide), in the player's Style page and Settings → Subtitles, with a two-line preview.
  - Media3's subtitle view has no line-spacing setting, so `SubtitleLook` restyles each line as the player hands it over (`LookTextOutput` around the text output): it removes the file's own colours, fonts and window colour (as before, the user's choice wins; ruby and other language features stay) and adds the spacing. The second screen gets the same lines.
- Not tested on a device: hold timing on a real touch screen, and line spacing over real subtitle files (tested in Robolectric: tick speeds, sync maths, span removal and spacing).

## v1.8.1: fixes from use on a phone
- **Double-tap to seek**: works whether or not the controls are showing (taps on buttons and the timeline still go to them; anywhere else a tap hides the controls). After a double-tap, every further tap on either side within 0.8 s seeks again at once (10 → 20 → 30 s), so taps no longer have to come in pairs and no stray tap pops the controls up. The double-tap window is 350 ms. Logic in `TapTracker` (pure, tested); hit-testing in `GestureLayer.onControl`.
- **Age rating at the start**: appears once the first picture is actually on screen and the video is playing (not on "ready", which could be while the screen was still black). If the controls cover it, it comes back for the time it had left (at least 1.5 s) once they hide (`AgeSchedule`). If the player started without a rating (Watch tab, Continue watching, handoff) and none was remembered, it asks TMDB once in the background (needs a TMDB key) and remembers it.
- **Warnings**: when the chosen board (India, then US, then UK) lists no reasons on TMDB, as US TV ratings usually don't, the content warnings another country gives for the same title are shown. If no country lists any, only the rating shows; nothing is made up.
- **Episode files**: every episode row has a list button that opens the full file list for that episode (sizes, same TorBox/Real-Debrid order and limits). Tapping the row still plays at once; long-press still marks watched.
- **Details top bar**: past the artwork a solid bar with the back button and the title appears, so the page no longer runs under the clock and the floating back button.
- **Rating badges**: shrink together just enough to fit one line (down to 72%); only beyond that does the row scroll.
- **Home carousel**: 7 titles, a different set every day and a new order every time the app opens, from the top 30 popular films, this year's new releases and the top 15 series (2 series per day). With a TMDB key, TMDB's trending-this-week lists come first (their IMDb ids are looked up so streams, logos and pages work). Films you've finished are left out. `HeroPicker` is pure and tested.
- **Colours**: deeper backgrounds, crisper text, brighter secondary text and a richer gold accent in Obsidian (Midnight and Lumière lifted the same way); the artwork glow behind pages is lighter (0.34 → 0.20) so pages stay clean instead of hazy. The player's gold matches.

## v1.8.0: Phases 16–19, TV, Cast, Connect and sync
Details and limits per device are in DEVICE_COMPATIBILITY.md.
- **Phase 16, Android TV / Google TV / Fire TV:**
  - TV launcher entry and banner; a touchscreen is no longer required.
  - D-pad focus outline and lift on every poster and card (touch never shows it).
  - Remote keys in the player: centre plays or pauses, left and right skip by the seek step, up and down show the controls.
  - Not done: a separate 10-foot design. TVs use the tablet layout (side rail).
- **Phase 17, Chromecast:**
  - Media3 CastPlayer with Google's Default Media Receiver; no receiver app and no account.
  - Player → Tools → Cast picks a device (searches only while open). The player then closes, and Dipash shows a mini bar above the tabs and full controls (seek, skip, play/pause, stop).
  - Progress is saved every 15 s, so Continue Watching is right afterwards.
  - Only links that need no login header can be cast, and the player explains why when one can't. Subtitles aren't sent.
- **Phase 18, Dipash Connect (phone as remote, Screen Handoff):**
  - Pairing with a 6-digit code over a P-256 key exchange with commitment. AES-256-GCM sessions, local network only, listening only while the app is open with Connect on. Pairing keys are Keystore-encrypted.
  - Devices are found with Android's network service discovery (`_dipash._tcp`), only while a Connect page is open.
  - Remote: title, position, play/pause, skip, ±10 min, stop.
  - Handoff: the receiving device saves the position as its own, finds its own stream through one-tap Play, and resumes there. A 4-second card lets you say "Not now". Links and logins never travel.
- **Phase 19, Continuity sync:**
  - Paired devices merge library and watch history (newest change wins) after pairing, on "Sync now", and when the app opens (12-second look, at most every 15 minutes).
  - Optional encrypted sync file in your own WebDAV/Nextcloud folder: PBKDF2-SHA256 (210,000 rounds), AES-256-GCM. ETag checks stop two devices overwriting each other.
  - Change: taking a title off both Watchlist and Favourites now keeps a hidden record with its time (instead of deleting it), so the removal reaches other devices.
- **Tests:** the crypto (same code and keys on both sides, tamper and replay rejected), full pairing and sessions over a real local socket, a wrong code ending the attempt, a key that doesn't match its commitment, local-address checks, sync merging and removals, the sync file against a test WebDAV server (create, merge, ETag, wrong passphrase or password), Cast eligibility, TV keys, and screen renders (TV home, Cast controls, Connect, code entry, remote, handoff card).

**Not yet tested on devices:** all of 1.8.0. Specifically: a real TV and its remote; a real Chromecast; two phones or a phone and a TV pairing over Wi-Fi (network service discovery doesn't run in tests: the pairing itself was tested over a local socket); Nextcloud/WebDAV servers other than the test server.

## v1.7.1: layout, people and age ratings
From the user's screenshot feedback.
- **Home hero, centred:** logo, meta, buttons and dots sit in the middle (max 560 dp wide on tablets).
- **Title pages, centred:** on phones, the logo, meta, age rating, score badges and buttons are centred. Tablets keep the side-by-side split from 1.7.0.
  - Score badges stay on one row, as asked in 0.11.1. When they don't fit, the row scrolls with faded edges instead of clipping.
  - The Watch button's padding is a little smaller, so "Watch now" fits next to four round buttons.
- **Settings, collapsible:** each section is a card with a title, a one-line summary and a chevron. All start closed, and Dipash remembers which ones you opened. About is now a footer.
- **TorBox / WebDAV, hiding audiobook and ebook folders:** after a folder list loads, each sub-folder is checked in the background, 4 at a time:
  - a folder is hidden only when it holds no video, looking one level in, plus one more level in up to 3 sub-folders (so a series with season folders stays);
  - folders with more than 3 sub-folders, and any folder that can't be checked, are kept rather than guessed;
  - answers are cached while the app runs.
- **Watch tab, covers:** Continue Watching and Recently Played are now normal poster covers, 3 or more per row depending on width, with the progress bar on the cover. Videos with no artwork get a title card. Long-press a cover for Play or "Remove from Watch".
- **Discover, Year dropdown:** a fourth pill, "Year", offers Best of 2026, 2025 … 2000, then decades from the 2010s back to the 1950s. The four pills share the row.
  - With a TMDB key, it's TMDB's discover sorted by rating, counting only titles with at least 200 votes (100 for series) and released in that year or decade. It can be narrowed by genre.
  - Without a key, it uses Cinemeta's year lists kept to titles rated 7.0 or higher. That's popularity order, not strictly "best".
  - Picking a catalog clears the year.
- **Actor and director pages, redesigned and symmetrical:**
  - centred round photo, name, job, then age (or born, died and age at death) and birthplace;
  - a facts strip: films, series, years active and the department they're known for;
  - biography: 4 lines, "Read more" expands it;
  - "Known for": their 12 most popular titles;
  - full filmography, newest first (unreleased titles first, marked "Soon"), with year, small cover, role and a Series tag, in tabs by department (Acting, Directing, Writing …);
  - "1 titles" is now "1 title".
- **Fixed: a person page showed only some of the films** (Amjad Khan showed 7). The old code dropped every credit with fewer than 20 TMDB votes, which removes most older Indian films. Now everything is kept except talk shows, news, reality TV, award ceremonies and "Himself/Herself/Host/Guest" appearances (voice roles are kept). Duplicate credits for one title are merged, with roles joined.
- **Age ratings on title pages (needs a TMDB key):** the official certificate as an outlined badge, India first, then the US, then the UK, with the board's reasons where TMDB has them (for example "UA 16+ · Violence · Strong language").
  - **Limit, stated honestly:** IMDb's Parents Guide style ratings (sex, violence, profanity, drugs, each with a severity) aren't available. IMDb has no API for them and scraping is not allowed (product rule). TMDB carries only the certificate and, for some countries, short reasons, so most titles show the certificate alone.
- **Age rating as a video starts:** the certificate and reasons appear in the top-left corner for 6 s, fading in and out, like the streaming services.
  - It shows for plays from a title page, including episodes, and again when resuming that title later: the rating is remembered per title.
  - Not shown for local files, links, server videos, or titles with no certificate. Plays started from the Home hero have a rating only if the title was played from its page before.
  - If the controls are showing, it waits until they hide. It also shows in Immersive mode, and is hidden in picture-in-picture.

**Not yet tested on a device:** all of 1.7.1. Screen renders and unit tests cover the layouts, the rating parsing, the person filter, the Year lists and the WebDAV folder check (against a test server, not TorBox itself).

## v1.7.0: Phase 15, Android foundation
First phase of the device plan (see DEVICE_COMPATIBILITY.md).
- **Media session (new).** The player had none, so Bluetooth/earbud buttons, lock-screen and notification controls and watches had nothing to talk to. A small `PlaybackService` (Media3 `MediaSessionService`) now exposes the open player:
  - controls in the notification shade and on the lock screen, with the show and episode as title and subtitle (no artwork: the player isn't given the poster);
  - Bluetooth, earbud and wired-headset buttons;
  - Wear OS / Galaxy Watch media controls, which mirror the phone's media notification (no watch app);
  - Next/Previous skip forward/back by the seek step (video has no tracks);
  - **Play is ignored while the player isn't on screen** (or in PiP). The video still pauses when the screen locks, as before, and a watch or earbud press can't start it playing as sound only behind a locked phone. Pause always works;
  - the service exists only while the player is open and is stopped before the player is released. Android doesn't require the notification permission for media sessions.
- **Headphones.** Unplugging already paused (Media3). New: if the same pause is followed by headphones coming back within 10 minutes, the player is still on screen and nothing was pressed in between, playback carries on after 0.7 s (time for Bluetooth to take the route). Setting: Settings → Player → "Resume when headphones reconnect" (on).
- **Second screen (USB-C / HDMI).** Android mirrors the phone by default. Now, when a presentation screen is connected, a pill offers "Play on <screen> ›" for 10 s, and Tools → Second screen switches either way. The video (and subtitles, in your style) goes full screen there through Android's Presentation API; the phone shows "Playing on <screen>" with all the controls. If the screen is unplugged, the picture comes back to the phone. PiP is skipped while playing on the screen; Frame Explorer captures from the screen. Setting: "Offer a connected screen" (on). The video still pauses if you leave the app, as before.
- **Tablets.** Screens 720 dp and wider use a side rail instead of the bottom bar. On title pages 760 dp and wider, the cast and crew sit beside the story and buttons. Grids already adapt to width (since 0.8).
- **This device (Settings).** Name and kind (phone/tablet/TV), the screen's HDR formats, video formats with a hardware decoder, PiP and connected screen, as Android reports them. Read in the background when Settings opens.
- **Groundwork, not a feature yet:** `core/connect/PlaybackSession` (what's playing: content id, position, speed, audio/subtitle language, device, time) with encoding and the ownership rule for later handoff and sync. It has no URL, header or login field by design. Nothing sends it yet; Phases 18–19 will. A random device id is created for the same purpose.

**Not yet tested on a device:** all of Phase 15. In particular the notification and lock-screen controls on Samsung One UI, Galaxy Watch and Wear OS controls, real Bluetooth reconnects, and USB-C/HDMI output (which needs a phone with DisplayPort over USB-C, such as Galaxy S-series with DeX).

## v1.6.0: Phases 13 and 14
**Phase 14: speed and battery**
- **Fixed: the screen never slept while a video was paused.** "Keep screen on" was set when playback started and only the sleep timer ever cleared it. Now the screen stays on only while a video is playing or buffering; paused, it follows the phone's normal timeout.
- **Fewer wake-ups while playing:**
  - **Saving your place:** every 15 s while playing (was every 5 s, even when paused), and once on every pause.
  - **The skip/next check:** sleeps until the next marked part or the end-of-episode point (up to 30 s; every second only while a pill shows). It doesn't run while paused or when nothing could show.
  - **A-B repeat:** wakes exactly when B is due (was 10 times a second), and only while playing.
  - **Sleep timer:** wakes just before the fade while the controls are hidden (was every second).
  - **The remaining-time label:** updates only while playing.
- **Faster launch:**
  - **Secrets:** the Keystore key handle is looked up once and decrypted secrets are cached in memory (storage stays Keystore-encrypted). Before, every secret read was a Keystore round trip, and artwork requests read secrets for each image whenever a server was connected.
  - **Lazy start-up:** almost everything in the app container is now created on first use. Launch builds only the HTTP client and settings, and the user's servers are opened on a background thread.
  - **Startup profile:** a hand-written profile (`baseline-prof.txt`) covers launch, Home, title pages, one-tap Play and the player; about 2,400 entries survive into the APK. It wasn't recorded with Macrobenchmark, because there's no device here.
- **Quicker first frame:** playback starts after 1 s is buffered (Media3's default; was 2 s). After a stall it still waits for 4 s. The resume position is read from the database alongside the settings instead of after them.

**Phase 13: network folders and servers**
- **Resume from your server:** for Jellyfin, Emby and Plex videos, the player asks the server where you stopped (Jellyfin and Emby `UserData`, Plex `viewOffset`), at the same time as its own database read. It waits 0.8 s at most, then uses whichever place is more recent, so a film started on the TV continues on the phone. The opening note says "(from Jellyfin)" and so on. This also works when resuming from Dipash's own history.
- **SMB share list:** "Find shared folders" lists the computer's ordinary shares with the login entered (hidden, admin and printer shares are left out). Tap one to choose it, or still type the name. This uses rapid7 `dcerpc` (SRVSVC). That library uses `java.rmi`, which Android lacks, for malformed replies, so listing catches that and shows a friendly message.
- **Several SMB shares and WebDAV folders:**
  - **Adding and removing:** "Add another folder" adds a location; "Remove …" removes one.
  - **Browsing:** with two or more, the top level lists them; with one, it opens straight into it as before.
  - **Logins:** all logins are kept in one encrypted list per kind. Files find their login by address (WebDAV) or by computer and share (SMB), so history keeps working after changes.
  - **Upgrading:** a folder saved by 1.5 moves into the list automatically. A crash in this migration was caught by the new tests and fixed before release.

**Not tested on a device, said plainly**:
- **Not measured:** the real launch time and time-to-first-frame gains (no device here).
- **Not tried against real servers:** share listing on real Windows, Samba and NAS machines; server resume against real Jellyfin, Emby and Plex servers; the screen sleeping after a pause.

## v1.5.0: Phase 12, expert tools
- **Expert mode** (Settings → Player, or Tools → Controls): Power mode's buttons plus **Info**.
- **Playback info** (Tools → Expert, or Info in Expert mode). Updates every second while open:
  - video: resolution, codec, HDR type, frame rate, bitrate, decoder name with hardware or software, and dropped frames;
  - audio: format, channels, sample rate, whether Dipash mixes it to stereo, and the decoder;
  - stream: where it comes from (only the server's name, never the link's path or query, which can hold keys), how many seconds are buffered, and the network estimate.
- **Stats on screen**: a small live box in the top corner, switched on from Playback info. It updates once a second, and only while it's on.
- **Colour** (Tools → Colour): brightness, contrast and saturation (−50 to +50).
  - **Off by default.** The GPU effect pipeline (Media3 effect) only runs while colour is on and changed from neutral.
  - Switching it on or off restarts the picture for a moment. Slider changes apply live.
  - Not offered for HDR10, HLG or Dolby Vision, because the pipeline would flatten them to SDR. If an HDR stream starts with colour on, colour is dropped automatically.
  - The setting is kept for every video.
- **Frame Explorer** (replaces Frame by frame):
  - exact time with milliseconds, frame number, and steps of −10, −1, +1 and +10 frames;
  - a strip of five server timeline pictures (Jellyfin/Plex) around the moment, which you can tap to jump;
  - **Save frame** to Pictures/Dipash (Android 10 and newer, through MediaStore, no storage permission) and **Share frame** (through the app's own FileProvider, cache folder only).
- **Playback Time Machine** (replaces Seek history):
  - "30 s / 1 min / 5 min / 15 min ago" counted in watching time rather than timeline position, so it still works after jumps (about an hour is kept);
  - bookmarks saved per video, labelled with their chapter;
  - "Where you stopped last time";
  - the positions before your recent jumps.
- **Immersive Cinema Mode** (Settings → Player or Tools): no title bar, controls hide after 2 s instead of 3.5 s, a lighter scrim, and no opening info note. The picture already reaches into the camera cutout.
- **PiP actions**: back, play or pause, and forward buttons in the picture-in-picture window, following the seek step. "Picture-in-picture when leaving" can now be switched off in Settings (it stays on by default, as before).

**Not tested on a device, said plainly**: the colour pipeline on real GPUs (some phones may fail to start it; the player's error handling then shows the problem), frame capture with PixelCopy, MediaStore saving, PiP buttons, and decoder names and dropped-frame counts on real hardware.

## v1.4.0: Phase 11, navigation and tools
**Server markers** (Jellyfin, Emby, Plex: the user's own servers only; nothing is scraped or generated on the phone)
- Jellyfin 10.10+ media segments: Intro, Recap, Credits (Outro), Preview. Emby-style chapter markers (IntroStart, IntroEnd, CreditsStart) fill in what segments don't cover. Plex markers: intro and credits.
- The corner pill: "Skip intro / recap / preview / credits" inside a marked part. At marked credits, "Next episode" (when there is one). With no markers, "Next episode" near the end, as before.
- Chapters (Jellyfin/Emby names, Plex chapter tags): ticks on the timeline, a Chapters page in Tools, and a Chapters button in Power mode. Single-chapter files show no chapters.
- Timeline pictures while dragging the timeline: Jellyfin trickplay tile sheets (the width closest to 320, four sheets cached) and Plex BIF index files (downloaded once, the first time the timeline is dragged). Only the newest picture request is fetched. Without server pictures, the card shows the time and chapter name only. Local files and debrid streams get no pictures: making them on the phone would cost battery and data.

**Tools** (Tools panel; Power mode adds buttons)
- **Sleep timer (Dream Timer)**: Off, 15, 30, 45, 60, 90 min, or end of video. The sound fades over the last 30 s, then playback pauses, your place is saved and the screen is allowed to sleep. The time left shows in Tools and on the Power-mode button.
- **A-B repeat**: set A, set B (at least 1 s apart), loops until cleared. A pill at the top shows it; tap the pill to stop. In Power mode the A-B button cycles A → B → off, and a long press opens the page.
- **Frame by frame**: pauses, then steps −10, −1, +1 or +10 frames using the stream's frame rate (24 fps when the file doesn't say), with millisecond time shown.
- **Next-episode countdown**: **off by default** (the rule: nothing plays without the user's intent). When turned on in Settings → Player or Tools → Controls, a 10 s countdown with a "Stay" button starts at marked credits, or in the last 12 s. It then opens the next episode the same way the Next episode button does.
- **Control modes**: Simple (Subtitles, Audio, Lock, Tools), Cinema (adds Speed, Picture, PiP; the default), Power (adds Chapters, Sleep, A-B). Set in Settings → Player or Tools → Controls.

**Not done in this phase, said plainly**
- **Expert mode** moved to Phase 12, together with the diagnostics it would show.
- Untested on a device (no emulator here): marker and thumbnail endpoints against real Jellyfin, Emby and Plex servers; frame stepping on real hardware decoders (stepping back can take a moment on HEVC, which has to decode from the previous keyframe); the volume fade.

## v1.3.0: one-tap Play fixes, Cinema panel, Phase 10
**One-tap Play (the user's order)**
1. TorBox, 1080p, 10 GB or less
2. TorBox, 720p (10 GB or less)
3. Real-Debrid, 1080p, 10 GB or less, not WEB / WEB-DL / WEBRip (Real-Debrid blocks them)
4. Real-Debrid, 720p, not WEB
- Never: REMUX, over 10 GB, 4K. If nothing fits, the stream list opens with a note.
- Only a TorBox 1080p starts the moment it arrives; anything lower waits the short 2.5 s in case TorBox answers.
- Torrent streams go to TorBox first when both services are connected (the Settings choice still wins).
- TorBox's own add-on is recognised by name (it doesn't tag streams with [TB]).

**Sizes**
- The exact size from the add-on's `behaviorHints.videoSize` is read, so TorBox streams now show their size. Every stream card has a size badge; over 10 GB is shown quieter.
- Real-Debrid WEB releases carry a "Blocked on Real-Debrid" badge, and tapping one asks first.

**Player look**
- Cinema panel: the grey Android dialogs and pop-up menus in the player are replaced by a dark glass panel that slides in from the side, with pages (Tools → Sound) and a back arrow. The video stays visible and keeps playing. Error messages use it too.
- The Sources (three-line) button is gone: it closed the player.
- Subtitles move above the time bar and buttons while the controls show.
- Subtitle track choice is in the Subtitles panel again (it was lost with the old controller in 1.2.0).

**Phase 10: subtitles**
- Style: size, font (Sans, Rounded, Serif, Narrow), colour (White, Yellow, Cream, Cyan), edge (Shadow, Outline, Box, Raised, None), box darkness, height. A sample line shows on the video while styling. Also in Settings → Subtitles with a preview.
- Timing: kept for the whole series or for one file only.
- Repeat last line (Subtitle Time Machine): goes back to where the last line started; again within 4 s goes one more line back. In the Subtitles panel and Cinema Tools, or hold the Subtitles button.
- Online results: subtitles made for the same release as the playing file (group, source, resolution) come first and are marked "same release".

**Phase 10: sound** (Settings → Sound, and Sound in the player)
- Dialogue Focus, Night mode, surround-to-stereo with the centre channel kept at full level, and a soft limiter: Dipash's own audio processor, in software, the same on every phone.
- Equaliser presets (Flat, Movie, Music, Voice), Bass and Loudness boost (up to +10 dB) through Android's audio effects. A phone that doesn't offer an equaliser says so in the Sound page.
- Skip silence.
- Remember tracks: each series keeps its audio language and subtitle choice (on by default).
- Not included: audio delay (lip-sync). Media3 has no reliable way to shift audio alone; it stays out rather than half-work.

**Not yet tested on a device**: all of the above. Tested in Robolectric/JVM: the picking order with TorBox and Real-Debrid streams, the 10 GB and REMUX rules, Real-Debrid WEB blocking, `videoSize` parsing and size badges, downmix and Dialogue Focus levels, night-mode compression and the limiter, equaliser curves, track memory, subtitle release matching, and the panel's look. Not covered: the effects on a real phone's audio, subtitle styling over real video.

## v1.2.0: Phase 9, player everyday control
**Cinema Mode layout**
- Top: title, episode line, and the stream line, which now includes HDR/HLG ("1080p · WEB-DL · TorBox · playing 4K HDR HEVC 18 Mbps"). Sources stays at the top right.
- Middle: back and forward buttons (by the seek step) around play/pause.
- Bottom: elapsed time, timeline, remaining time (tap it to show the total), then one row: Speed, Subtitles, Audio, Fit, PiP, Lock, Tools.
- PiP only shows on phones that support it. Fit cycles Fit → Fill → Zoom → Stretch; long-press it for every mode.
- The timeline and times refresh only while the controls are showing, to save battery.

**Gestures** (each can be switched off in Settings → Player; tap and double-tap always work)
- Swipe sideways to seek: a full-width swipe is 90 seconds. The indicator shows the jump and where you'll land, and the seek happens on release (one network request, not dozens).
- Hold for 2×. Speed goes back when you lift your finger.
- Pinch to zoom (100–400%) and drag with two fingers to frame the picture. Pinching back to normal returns to Fit.
- Two-finger tap pauses and plays. Three-finger tap turns subtitles on or off (it picks your language when none is chosen).
- Brightness and volume swipes as before. Edge swipes are left to the system.

**Speed**
- Presets from 0.5× to 2×, a fine slider and −/+ in 0.05× steps (0.25× to 3×). Media3 keeps the pitch natural.
- Remembered per series or film; with Settings → Player → Remember speed off, every episode starts at 1×.

**Seeking**
- Seek step of 5, 10, 15 or 30 s for double-tap and the buttons.
- Seek history: jumps of 15 s or more (swipe, double-taps that add up, timeline drags, skip intro) are listed in Cinema Tools → Seek history, newest first, so you can go back.

**Picture modes**
- Fit, Fill, Zoom, Stretch, 16:9, 4:3, Original size (one video pixel per screen pixel) and Custom (pinch).
- The chosen mode is remembered for the next video. Custom framing belongs to one video, so the next one starts at Fit.

**Reliability**
- A dropped connection, a timeout, HTTP 429 or 5xx retries by itself after 2, 4, 8, 16 and 30 s, and straight away when the phone's network comes back. After five tries it asks.
- An expired link (HTTP 403, 404 or 410, typical of debrid links after a long pause) goes back to the same source for a fresh link and resumes at the same second. If the fresh link fails again within 2 minutes, the source list opens instead of looping.
- Errors are worded by cause: connection, expired link, sign-in needed, damaged or unsupported file, a format this phone can't decode, sound output refused. Each dialog offers what makes sense: Try again, Software/Hardware decoder (for decoder problems), Other source or Other player, Close.

**Decoders**
- FFmpeg audio decoder (Jellyfin's Media3 build, ARM only) plays TrueHD, DTS and other sound formats the phone can't. It is used only when the phone has no decoder for the format, so normal playback is unchanged. About 1.4 MB per ARM architecture.
- Hardware or software decoder: Cinema Tools → Decoder switches at the same position; also in Settings → Player. Hardware stays the default (smooth and light on battery).

**Cinema Tools** (Tools button): speed, picture mode, seek history, decoder.

**Not yet tested on a device**: all of the above. Tested in Robolectric: gestures (swipe-seek, hold, two- and three-finger taps, switching gestures off), the controller layout inflating inside Media3's PlayerView, speed/seek/picture/error logic. Not covered by tests: pinch zoom on a real screen, FFmpeg TrueHD/DTS playback, link refresh with a real debrid account, network-return retry.

## v1.1.0: faster covers and ratings, Phase 8
**Covers**
- Covers on screen load first. Prefetching now follows the scroll and fetches only the next dozen covers, three at a time. Before, a grid queued every cover at once, and the ones on screen waited behind them.
- The Home prefetch now fetches the same sized file the cards show. Before, it fetched full-size TMDB/Amazon originals that were never reused. Prefetched images aren't decoded into memory, which saves battery.
- At most 8 downloads at once per image server (was 24), so each visible cover finishes sooner.
- Image timeouts are 8 s to connect and 10 s to read, so a stalled cover is retried quickly.
- A cover that fails keeps retrying while it's on screen (1.5 s, 3 s, 6 s, 12 s, then every 15 s). Before, it gave up after three tries and stayed blank. With a TMDB key, a cover missing on Cinemeta's image server comes from TMDB instead.

**Ratings**
- MDBList is asked at the same moment as the title details, not after them.
- Scores are kept on the device for 7 days (only the scores, never the key), so titles you've opened before show ratings instantly.

**Phase 8**
- **Trakt** (Settings → Sync & backup → Trakt):
  - You use your own free Trakt app (Client ID and Secret, stored Keystore-encrypted) and sign in with a code on trakt.tv/activate. No password is typed into Dipash.
  - The player scrobbles start, pause and stop. Trakt marks a title watched at 80% or more.
  - Marking an episode watched or unwatched, and adding or removing a title from the watchlist, updates Trakt.
  - Trakt's watched history and watchlist are imported at sign-in, with "Import now", and when the app opens (at most every six hours).
  - The token is refreshed automatically.
  - Only titles with an IMDb id are synced.
- **Backup & restore** (Settings → Sync & backup):
  - One JSON file, saved wherever you choose, with your library, watch history and settings.
  - Never included: API keys, logins, tokens, stream addresses, or local file paths.
  - Add-on and playlist addresses are included only if you tick the box. They can contain your own keys (for example a configured debrid add-on), and the dialog says so.
  - Restoring adds to what's on the phone and never deletes. Where both have an entry, the newer copy wins.

**Not yet tested on a device**: Trakt with a real account (needs your app keys), and backup/restore through the phone's file picker.

## Player phases
Phases 1–15 are done. Proposed next (each waits for "Build"): 16 Android TV / Google TV / Fire TV, 17 Chromecast, 18 phone as remote and Screen Handoff, 19 continuity sync. See DEVICE_COMPATIBILITY.md.

These are left out on purpose for battery and network reasons: audio while scrubbing, slow-motion scrub preview, automatic scene analysis.

## v1.0.1: Settings corrections
- **"On the roadmap" removed from Settings.** It still listed Sources, More debrid services and Subtitles as "Soon", though Phases 4–6 shipped them. Trakt and Backup were never part of Phases 1–7, so the app no longer lists them; they are now Phase 8 (planned, not started).
- **Privacy text corrected.** It said "no background activity". It now says the app only contacts the add-ons, debrid services and servers you've connected, including the library sync and progress updates to your own servers.
- **Clear watch history asks first**, like Clear library.

## v1.0.0: device fixes and Phase 7 (the last phase)
**Fixes from device feedback**
- **Library sync fully in the background**: Comet's "Sync debrid account library" no longer shows as a button or a message. It runs by itself when a title's streams load, at most every 30 minutes per add-on. The list is then fetched again and swapped in only once complete, so nothing on screen jumps.
- **Play picks smooth 1080p**: one-tap Play now prefers a normal-sized 1080p file (not REMUX, at most 20 GB). The order is: smooth 1080p, then 720p, then heavy 1080p (REMUX or over 20 GB, 25–40 Mbps), then 4K, then heavy 4K. Before, the first 1080p in an add-on's list was taken even if it was a 30 GB REMUX, and 4K came before 720p. Either could stutter.
- **You can always see what's playing**: under the title in the player, a champagne line shows the chosen stream ("1080p · WEB-DL · 6.8 GB · TorBox") and what the decoder is actually getting ("playing 1080p HEVC"). It stays visible whenever the controls are showing, not just for two seconds.
- **Less stutter**: the player buffers up to 90 s ahead (default 50 s) and waits for 2 s of video before starting. Memory stays capped by the default byte limit.

**Phase 7**
- **Release build shrunk with R8**: the APK is 6.4 MB, down from 14.7 MB, and loads less code at start. Class names are kept (no obfuscation), so crash traces stay readable. Keep rules cover the libraries that use reflection (smbj, mbassador, BouncyCastle). The minified APK was checked for its activities, Room database and SMB classes, but not yet run on a phone.
- **Accessibility**: accent swatches are one large target, read as radio buttons ("Champagne, selected"). Bottom tabs are announced as tabs. Round buttons on artwork are 48 dp and announce their action.
- **Tests**: 116, including the background sync and the smooth-1080p pick.
- **CI**: GitHub builds now keep the app's own version (no more 0.1.N downgrades) and sign with your release key when the repository secrets are set.
- **Signing**: the APK sent in chat is signed with the build machine's key, as before, so it installs over the previous version. A permanent release key (repository secrets) would need one uninstall when you switch to it.

**Not yet tested on a device**: the R8-shrunk build (needs a run through every screen), and the smooth-1080p pick on your connection.

## v0.12.0: device fixes and Phase 6
**Fixes from device feedback**
- **Trailer backdrop removed** (it blacked out in strips). The Settings switch and its diagnostics are gone too, so no dead setting is left. The black strip it covered went with it. The "Trailer" button still opens YouTube.
- **Cast and crew two to a row** (up to four on tablets). The 0.11 grid sized boxes so that pixel rounding pushed the second box onto its own line, which is why it still looked like one per row. It now uses fixed rows. Cast boxes show a round photo, name and character.
- **Ratings in one row**, scrolling sideways if there are many.

**Phase 6**
- **Find subtitles online** (player → Subtitles), for titles with an IMDb id: searches your installed subtitle add-ons, and OpenSubtitles.com if you add your own API key (Settings → Subtitles → OpenSubtitles; stored Keystore-encrypted, sent only as a header). Results list your languages first, then the most downloaded. Nothing downloads until you pick one. With no source, the player says how to add one.
- **Subtitles on automatically** (Settings → Subtitles, off by default): picks embedded or add-on subtitles in your languages (Settings → Language).
- **Subtitle delay remembered per show/film**: set it once for a series and every episode uses it.
- **Skip intro**: a champagne "Skip intro" pill while the intro plays, when your server marks it: Jellyfin 10.10+ media segments, Emby intro chapters, Plex intro markers. Add-on/debrid streams carry no markers, so the pill doesn't show for them (no guessing).
- **Picked for you** on Home: titles recommended by two or more of your recent and watchlisted titles. "Because you watched" rows now also seed from your watchlist.
- **Mood Cinema 2.0**: mood grids use TMDB discover (genres combined, well-rated titles with enough votes) when a TMDB key is set, and leave out films you've finished.

**Not yet tested on a device**: OpenSubtitles (needs your key), intro markers on real Jellyfin/Emby/Plex servers, auto subtitles across stream types.

## v0.11.0: instant Play, battery, Phase 4 finished, Phase 5 finished
- **Instant Play**: the title page asks your add-ons for streams as soon as it opens, so the answer is usually ready before you tap. Play no longer opens a "choosing" screen: the first stream that is ready at once (cached or a direct link), 1080p and English (or with no language named) starts the moment it arrives, without waiting for slower add-ons. If none has arrived after 2.5 seconds, the best ready stream so far plays (English before other languages, then 1080p, 4K, 720p). Language settings no longer affect one-tap Play; they only order the manual list. Only when nothing can start does the source list open, with the reason. While starting, the Play button shows a spinner ("Starting…"); tap it again to stop. Results are shared with the source list and kept for 10 minutes (6 titles at most), so opening the list afterwards is instant too.
- **Sources button in the player** (top bar, list icon): goes back to that title's source list to pick another file, keeping your position. The player opens with a quiet note naming what's playing (e.g. "1080p · TorBox").
- **"Next episode"** now starts the next episode the same instant way.
- **Battery**: the moving glow runs on its own 10-frames-a-second clock instead of every display frame (60–120 a second), holds still while you scroll, while a trailer plays, when the app isn't in front, and after two minutes on a page. The background trailer plays once instead of looping, then the still artwork returns and the video player is released; its timers stop while the app is in the background. Progress reports to your servers are sent every 30 seconds at most.
- **Phase 4: Emby** (Watch → Your sources): same as Jellyfin, through Emby's own API.
- **Phase 4: Jellyfin Quick Connect**: enter the server address, tap Quick Connect, and approve the code from a device that's already signed in. No password typed on the phone.
- **Phase 4: progress back to your server**: Jellyfin, Emby and Plex are told when playback starts, pauses, every 30 s while playing, and when it stops, so their own "continue watching" and watched state stay right. Best effort: if the server can't be reached, playback isn't affected.
- **Phase 4: Plex**: "Sign in with Plex" opens Plex's own page; you approve Dipash there (Dipash never sees the password). Your servers appear (with one server, its libraries open directly); films, shows, seasons and episodes play in the Dipash player. Dipash tries the server's local address first, then remote, then Plex's relay. Tokens are stored encrypted and sent only as headers, never in addresses (also for artwork).
- **Phase 4: WebDAV**: a NAS, Nextcloud or other WebDAV folder, with optional login (stored encrypted, sent only to that server). Folders and video files are listed; other files are hidden.
- **Phase 4: network folders (SMB)**: Windows, Mac, NAS or Samba shares on your home network (SMB 2/3), with login or as guest. Videos stream straight from the share, read ahead in 1 MB blocks so Wi-Fi round trips don't stall playback. The share name has to be typed in (listing a computer's shares needs an extra protocol, not added). Adds the smbj library: the APK grows from 11.5 to 14.7 MB until minification (Phase 7).
- **Phase 4: TV guide for playlists**: when a playlist names a guide (url-tvg in its header), "Show what's on now" loads it on request (guides can be large downloads) and shows "Now" and "Next" under each channel. Plain and gzipped XMLTV; only the next six hours of the playlist's own channels are kept, cached for an hour.
- **Phase 5: AllDebrid**: sign in with AllDebrid's PIN (approve a code on alldebrid.com) or paste an API key. Torrents are added, followed, unlocked and the right file picked (episode-aware). AllDebrid no longer says which torrents are cached, so its torrents aren't marked ⚡ and one-tap Play only uses them as a last resort.
- **Phase 5: Premiumize**: API key from your account page. Cached torrents are marked ⚡ and one-tap Play can start them at once; uncached ones are fetched with progress shown. The key goes in the request body, not the address, except for the one account check Premiumize only offers as a plain request.
- **Settings → Streaming** lists all four services; with two or more connected, "Use for torrents" picks which one.
- Tests: 106, all passing (new: instant pick rules, Emby, Quick Connect, progress reports, Plex sign-in and browsing, WebDAV listing and login, TV guide, AllDebrid and Premiumize against mock servers; screenshots of the Watch tab, a folder, Plex and SMB sign-in).
- **Not tested on a device or real service yet**: Plex, Emby, WebDAV and SMB against real servers; AllDebrid and Premiumize with real accounts; the battery change (measured by design, not on a phone).
- **Not done**: listing an SMB computer's shares; several WebDAV/SMB locations at once (one of each for now); resuming from the server's own position (Dipash resumes from its own history).

## v0.10.0: from device feedback, and Phase 4 started
- **One-tap Play**: Play on the title page, Continue Watching and Up Next now chooses a stream and starts it. It waits up to 12 seconds for add-ons, then picks: instantly playable (cached) first, then your language (English, then English with Hindi audio, then Hindi), then 1080p, then 4K, then 720p. It skips CAM/TS copies, uncached torrents, YouTube or external links, and "DV only" files on phones without Dolby Vision. A banner reads "Choosing the best stream…" with a "Choose myself" button, and the player opens with a note naming the file picked. If nothing qualifies, the full source list opens instead.
- **All sources**: a round list button next to Play opens the full stream page for choosing manually.
- **Language preference**: Settings → Language picks the preferred audio language (English by default) and the dubbed fallback (Hindi by default). The stream list is ordered by it, each stream shows a language badge ("Eng + Hin", "Hindi", "Multi audio") when its name says so, and the player selects the preferred audio track when a file has several.
- **Add-on actions in the background**: Comet Sync and similar add-on actions no longer block the page; a small "…in the background" row shows while they run.
- **Streaming services in Discover** (needs a TMDB key): the Catalog dropdown lists the services available in your region (Netflix, Prime Video, JioHotstar and others, from TMDB's watch-provider data). Genre works with them. The region defaults to the phone's country (India here) and can be changed from the same menu.
- **More ratings via MDBList**: with a free MDBList key (Settings → Metadata → MDBList), the title page adds Rotten Tomatoes (critics and audience), Metacritic, Letterboxd, Trakt and MyAnimeList badges in each site's colours. The key is stored encrypted and never logged. Without a key, IMDb and TMDB badges show as before.
- **Crew boxes**: director, writers and cast are shown as outlined boxes, two to four per row depending on screen width. Tapping one opens that person's filmography (needs a TMDB key; without one the boxes are not tappable).
- **Covers**: posters are requested at the size they're shown (400 px wide instead of full-size originals, which were several MB each), the next page's posters are fetched ahead while you scroll Discover, and a failed cover retries twice before showing the title text.
- **Background trailer, second attempt**: the embedded player page now has a proper https origin (YouTube refused the old blank one, which is likely why it never played) and the trailer is drawn above the artwork fade, not under it. Settings → Diagnostics shows the last trailer state or YouTube error code, to help if it still doesn't play.
- **Phase 4: M3U playlists** (Watch tab → Playlists): add a playlist by address (http or https), browse it by group, search it, and play an entry in the Dipash player. The playlist list is stored encrypted, since addresses often carry personal tokens. Shows at most 2,000 entries per playlist at a time (search reaches all of them). No EPG/TV guide yet.
- **Phase 4: Jellyfin** (Watch tab → Jellyfin): sign in with server address, user name and password through Jellyfin's own API. Only the access token is kept (encrypted); the password is not stored. Browse libraries, folders, series, seasons and episodes, and play in the Dipash player. The token is sent as a header, never in the stream address. If the server rejects the token you are signed out.
- Tests: 96, all passing (new: M3U parsing, Jellyfin sign-in and browsing against a mock server, MDBList parsing, image sizing, one-tap stream choice, language detection).
- **Not tested on a device yet**: background trailer, MDBList (its servers can't be reached from the build sandbox, so score scales are based on its documentation), streaming-service catalogs, Jellyfin against a real server.
- **Not done yet**: Jellyfin watch progress isn't reported back to the server (it's kept in Dipash's own Continue Watching); Jellyfin Quick Connect; Emby, Plex, SMB and WebDAV (rest of Phase 4).

## v0.9.0: redesign, part B
- **Continue Watching covers**: posters now come from each title's metadata (the same source as other rows) instead of a guessed image address, which wasn't loading on the device.
- **Discover**: one search bar, then three dropdown pills on one line (Type, Catalog, Genre) with the results grid right underneath, loading more as you scroll. Catalog holds Popular, Top Rated, New this year, your add-on catalogs, moods, decades and (with a TMDB key) languages. Genre works with Popular and Top Rated and is greyed out for catalogs that can't filter by genre. Search results replace the grid while you type.
- **Title page**: the background takes the artwork's colour as two soft pools of light that drift slowly (static when system animations are off). The artwork fades into it at the bottom. Home uses the same moving glow.
- **Background trailer**: with a trailer available, the title page plays it muted behind the artwork through YouTube's official embedded player, after a short pause. It only appears once YouTube reports it's playing, so a failure leaves the still image. A sound button appears top-right while it plays. It pauses when the app goes to the background and stops when you leave the page. Can be turned off in Settings → Appearance → "Trailer behind artwork" (on by default, at the user's request).
- **Rating badges**: IMDb score (from Cinemeta) in IMDb yellow and TMDB score (with a TMDB key) as a percentage in TMDB colours. Rotten Tomatoes, Metacritic, Letterboxd and MAL scores need a separate ratings service with its own key (for example MDBList or OMDb); not added, so nothing is shown for them.
- **Player**: restyled top bar (soft fade instead of a grey band, back button, serif title with the episode on a second line, round glass buttons), champagne progress bar, champagne "Next episode" pill, rounder gesture indicator. Gestures and behaviour are unchanged.
- Tests: 87, all passing. Not tested on a device yet: the background trailer (YouTube can't be reached from the build sandbox) and the moving glow.

## v0.8.0: redesign, part A
- **Themes**: Obsidian (default, warm charcoal with champagne accent), Midnight (deep blue-black, steel accent), Lumière (warm ivory light theme), and Auto (Obsidian or Lumière following the system). Old Dark/Light settings migrate to Obsidian/Lumière. Accents: Signature (the theme's own), Rose, Sage, Steel, Burgundy, Ivory. Material's container colours are mapped to the palette, so selected chips use an accent wash instead of the default lavender.
- **Type**: Manrope (variable, interface text) and DM Serif Display (titles), bundled under the SIL Open Font License; licence texts in `assets/licenses/`.
- **Shapes**: 8/12/16/22/28 dp; posters 12 dp; pill buttons.
- **Home**: hero with an ambient glow taken from the artwork's colour; "Watch now" (films, opens sources) or "Episodes" (series), with round Watchlist (haptic) and Info buttons. Continue Watching and Continue Series are now poster cards with a thin progress line, the same size as the other rows. Order: Continue Watching, Continue Series, Tonight's Pick, Because you watched, Watchlist, Trending, add-on rows.
- **Ratings**: with a TMDB key, titles Cinemeta leaves unrated get TMDB's score (only when at least 10 votes), looked up six at a time and cached. The title page falls back to TMDB's rating as well.
- **Bottom bar**: solid background with a hairline divider; nothing shows through it.
- **Title page**: serif title, one meta line (★ in the accent, year, runtime, seasons, genres), a single row of actions: "Watch now"/"Resume S1 E3"/"Play S1 E3", then round Watchlist, Favourite and Trailer buttons (haptic on toggles).
- **Streams page**: calmer badges (tinted fill, no outline; accent for resolution and cached, soft hues for Dolby Vision and HDR, neutral for the rest); skeleton cards while an add-on is still answering.
- **Transitions**: the tapped poster expands into the title page backdrop (shared element), and goes back on return; other screens fade. Only the card that was tapped animates, even when a title appears in several rows. The system's animation-scale setting applies.
- **Tonight's Pick**: serif title, rating in the meta line.
- Tests: 3 new screenshots (title page, streams and settings in Lumière). 87 tests.
- Not done in this part (planned for part B): player redesign, Discover/Library/Settings polish.

## v0.7.0: Phase 3 (TMDB) and viewing flow
- **TMDB with the user's own key** (Settings → Metadata → TMDB). Accepts a v3 API key (sent as a query parameter) or a v4 read access token (sent as a Bearer header). The key is checked with TMDB before saving, stored Keystore-encrypted, and never logged or put in error messages. There's a "Test key" button and a "Remove key" button. Without a key, everything stays on Cinemeta.
- **Title page (with a key):**
  - Cast row with photos and characters, and key crew (creator, director, screenplay, music, cinematography).
  - Collection row, Recommendations, More like this.
  - Season poster, overview and year, plus a count of episodes watched.
  - Missing episode pictures, descriptions and air dates are filled in from TMDB.
- **Person pages:** photo, department, birth details, a biography that expands on tap, and their films and series. Titles with very few votes, such as award shows, are left out.
- **TMDB-only titles** use ids like `tmdb:movie:603`. When opened they're turned into IMDb ids, so stream add-ons, the library and playback history all use one key. If TMDB has no IMDb id, the page shows TMDB details only.
- **Discover (with a key):** people in search results, and a Languages section (Hindi, Tamil, Telugu, Malayalam, Korean, Japanese and more) that opens TMDB discover pages.
- **Watched episodes:** an episode counts as watched at 90% (was 95%). Long-press an episode to mark it watched or unwatched by hand; manual marks are saved as playback entries with no link and are hidden from Watch history. Watched episodes show a tick.
- **Smart Play button:** "Resume S1 E3" or "Play S1 E4", worked out by `NextUp`. Specials are skipped, and so are episodes that haven't aired yet.
- **Continue Series row** on Home: the next unwatched episode of each show with history. Part-watched episodes stay in Continue Watching. Tapping a card opens that episode's stream page.
- **"Because you watched …" rows** on Home (with a key): TMDB recommendations for the two latest titles played and the newest watchlist entry.
- **Player:**
  - "Next episode · S1 E4" button in the last 10% or the last 90 s of an episode. It counts the episode as watched and opens the next episode's stream page; the user still picks a stream, and nothing plays by itself.
  - Audio track picker in the top bar (language, format, channels).
  - Subtitle delay in the subtitle menu: ±0.1 s and ±1 s steps, Reset, range ±30 s. It works by shifting the clock the subtitle renderer sees (`SubtitleDelayRenderer`), so it applies to embedded and loaded subtitles alike. It lasts for the current video only.
- **Stream badges:** one compact line that scrolls sideways. The size badge was removed because the size is already in the text.

## v0.6.1: from device feedback
- Title logos that are hard to see against the page (e.g. a cream logo in the light theme) are drawn in the theme's text colour instead. The check measures the logo's brightness against the page; logos with enough contrast keep their own colours.

## v0.6.0: stream page and Dolby Vision
- **Full stream page** replaces the bottom sheet. It has the episode or movie artwork as a header (S/E, title, show name), a refresh chip, **All** plus one filter chip per add-on with its stream count, and one card per stream.
- **Stream cards:** a bold heading (e.g. "2160p · TorBox ⚡ Instant" or "· not cached"), the add-on's own text, and Dipash's own text badges.
  - Badges cover service, resolution, source, Dolby Vision / DV P7, HDR10/HDR10+/HLG, codec, audio, channels and size. All are read from the stream's name, description and file name (`StreamInfo.parse`).
  - Warnings: "Plays as HDR10" for DV profile 7; "DV only · colours may be off" on phones without a DV decoder; "Low quality" for CAM/TS.
  - Detection is heuristic, from free-text names. A file can be mislabelled.
- **Dolby Vision profile 7 fallback:** `DolbyVisionFallbackRenderer` decodes DV P7 (UHD Blu-ray remux) video as its HDR10 HEVC base layer, because phones have no P7 decoder. Previously this played sound with no picture. Decoder fallback is also on.
  - **Not yet tested on a device.**
- **No-picture guard:** if a file has video that no decoder on the phone can play, the player pauses and offers Close / Other player / Sound only. Playback errors also offer "Other player" (Android's open-with chooser, a user choice).
- Version 0.6.0 (code 8).

## v0.5.0: Phase 5 continued
- **TorBox** (Settings → Streaming → TorBox): API key verified against /user/me, Keystore-encrypted. Torrent streams
  resolve through createtorrent → mylist polling → requestdl. Before you pick, checkcached marks streams
  "⚡ Cached on TorBox" or "Not cached". Failed torrents are deleted (controltorrent). Endpoints, methods and body
  encodings come from TorBox's SDK API docs. Response field names for the torrent list and user profile could not
  be confirmed (docs host blocked here), so parsing accepts the likely variants. **Not yet tried against the live API.**
- `DebridService` interface + `DebridRegistry`. With both services connected, Settings → "Use for torrents"
  picks one; otherwise the connected one is used.
- **Add-on catalogs**: browsable movie/series catalogs (no required filters) from enabled add-ons appear as Home rows
  ("From <add-on>") and under Discover → "From your add-ons", with paged browse pages. Titles with non-IMDb ids
  (e.g. kitsu:) get details from the add-on's meta resource. Cinemeta's own catalogs are skipped.
- **Action entries**: streams like Comet's "Sync debrid account library" are shown as a button. Tapping it opens the
  URL in the background, waits, then reloads the list. Detected by wording (sync + library/account).
- **Real-Debrid**: failed torrents are removed from the account, and the blocked-file message suggests another stream.
- Fix: ids with ":" (kitsu:1, tt1:1:2) were sent percent-encoded to add-on meta/catalog URLs.
- Tests: 8 new mock-server tests (TorBox connect/bad key/cached/resolve/delete, RD clean-up, catalogs + details,
  action detection), 6 new screenshots. 54 tests in total.

## v0.4.1: from device feedback
- Continue Watching on Home is a row of cover cards (backdrop, S/E badge, progress bar, time left). Artwork comes
  from the IMDb id add-on streams are keyed by, so existing history gets covers too; local files and links show
  a named placeholder. Watch tab rows show a thumbnail.
- Subtitle style now overrides colours/sizes embedded in .srt/.ass files, follows Settings live, and can be changed
  from the player's subtitle button (menu: load file, size, colour, background; saved for next time).
- Test: launches the real player and checks the saved style reaches its subtitle view and live changes apply.

## v0.4.0: Phase 2 finished
- Player touch (`core/player/GestureLayer`): with controls hidden, tap shows them, double-tap left/right seeks
  10 s (repeated taps add up, shown as "+30 s"), vertical swipe on the left half sets brightness (this window only)
  and on the right half media volume. Swipes from the top/bottom 8% are left to the system bars.
- Screen lock in the top bar: blocks all gestures, controls and Back; a tap reveals the unlock button for 3 s.
- Load a subtitle file from the device (.srt/.vtt/.ass/.ssa/.ttml) while playing; it is selected and playback
  continues from the same position.
- Subtitle style in Settings → Subtitles: size (S/M/L/XL), colour (white/yellow), shadow/outline/box, with a live
  preview; applied to every subtitle the player shows (embedded font sizes are overridden).
- Tests: 8 Robolectric gesture tests (tap, double-tap sides, swipes, edge/horizontal ignored, pass-through when
  controls show, lock) plus seek/subtitle helper tests.

## v0.3.0: Real-Debrid + add-ons (Phase 5 started early, at the user's request)
- **Add-ons** (Settings → Add-ons): install any Stremio-protocol add-on by manifest URL (stremio:// accepted),
  enable/disable, reorder, remove. Stored in Room (migration 2→3, SQL verified against Room's schema).
  Only the host is shown, since configured URLs can contain keys. None are bundled.
- **Streams**: Details has Play (movies) / Play S1 E1, and every episode row opens a stream sheet. Every enabled add-on
  serving `stream` for that type and id prefix is queried in parallel; each shows its own loading/error state.
  Direct URLs play immediately, with proxyHeaders and stream subtitles passed to the player. ytId/externalUrl open outside.
- **Real-Debrid** (Settings → Real-Debrid): device-code OAuth with RD's public open-source client id, or a pasted
  API token (verified before saving). Tokens are AES-256-GCM encrypted with an Android Keystore key, refreshed
  automatically, and never logged. Shows username, premium status and expiry.
- **Torrent streams** (infoHash): added to the user's RD account, the right file selected (add-on fileIdx, filename,
  SxxEyy match, else largest video), progress shown while RD fetches uncached files, then unrestricted and played.
  Without RD they are labelled "needs Real-Debrid"; there is no P2P engine in the app.
- Tests: 8 mock-server tests (add-on install/streams/errors, URL normalising, RD device login, bad token,
  torrent resolution, file picking) plus screenshots of the new screens.
- Not done yet: add-on catalogs on Home/Discover, subtitle add-ons, RD cached-availability (RD disabled that
  endpoint), AllDebrid/Premiumize. Untested against the live RD API from the build machine (host not reachable).

## v0.2.1: fixes from the device checklist
- Hero carousel no longer sticks between slides: auto-advance waits for a settled page and pauses while dragging.
- Artwork loads faster: a dedicated image HTTP client without a second cache layer, a 400 MB Coil disk cache,
  25% memory cache, the next banner slide composed in advance, and banner backdrops plus the first ten covers
  of each row prefetched as soon as the home feeds arrive.
- Still untested on a device: actual load-time improvement (the image hosts aren't reachable from the build machine).

## v0.2.0: fixes from device testing
- **Artwork didn't appear on a real phone** (posters, backdrops and logos were blank; episode stills worked). Changes:
  cleartext redirects allowed, a browser User-Agent, 16 parallel requests per host (was 5), no Coil crossfade
  (Artwork fades in itself), and the placeholder with the title's name always sits under the image, so a card is never blank.
  A JVM test now loads a poster through a redirect and checks it's drawn. **Settings → Diagnostics → Test image loading**
  shows what each artwork server returns, in case a phone still can't load images.
- The "Coming next" rows looked like dead settings; they're now an informational "On the roadmap" list with SOON badges.

## Phase 2 core (done)
- Media3 player (`core/player/PlayerActivity`): HLS/DASH/MP4/MKV/WebM, decoder fallback, embedded audio/subtitle
  track selection, speed, 10 s seek, PiP, keep-screen-on, landscape, error dialog
- Watch tab: open a video from the device (Storage Access Framework, with persisted read access) or play a link
- Resume: progress saved every 5 s and on exit (Room `playback` table, migration 1→2); resumes past 30 s;
  marked watched only on reaching the end or 95%
- Continue Watching (Watch tab + Home) and Recently Played, with remove; clear history in Settings

## Phase 2 remaining
- None. Possible polish later: horizontal swipe to scrub, subtitle delay (Phase 6)

## Deliberately not shown yet (no fake controls)
- Continue Series needs titles linked to sources (Phase 4/5)
- Languages and actor/director search wait for TMDB (Cinemeta doesn't support them)

## Next (Phase 2)
- `core/player`: Media3 ExoPlayer engine behind `PlaybackEngine`, player screen with custom controls, gestures, double-tap seek, lock, PiP
- Local files through the Storage Access Framework, and direct URLs
- Room tables for playback progress and history; resume rules (never marked watched just for opening it)

## Known issues
- Not yet tested on a device: TMDB features, Continue Series, Next episode, audio picker, subtitle delay
- Recommendation and person titles use TMDB ids until opened, so their watchlist hearts on Home rows don't match the IMDb-keyed library
- DV profile 5 files ("DV only") show wrong colours on phones without Dolby Vision (e.g. Galaxy S24 Ultra); they're flagged with a badge, not fixed
- DV P7 fallback shows the HDR10 base layer only (no DV enhancement), and is unverified on hardware
- (Fixed since v1.0.0: release builds are shrunk with R8; class names are kept so crash traces stay readable.)
