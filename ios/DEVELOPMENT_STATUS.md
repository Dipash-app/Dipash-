# Dipash for iPhone and iPad — development status

## Builds on GitHub (owner: "set up github thing", then "Build")
Codemagic refused builds (billing not enabled), so TestFlight uploads now run on GitHub's free macOS machines: `.github/workflows/ios-testflight.yml`, started by hand, with a choice of iPhone and iPad, Apple TV, or both. Signing uses four repository secrets the owner added (App Store Connect API key and the certificate's private key). The signing name and team ID are kept out of the public logs, and build logs are saved only when a build fails.
- 0.12.0 build 29 (iPhone/iPad): everything since 0.11 (Journal, themes and dice, Moment button and swiping, faster Home, wrong-film fixes). Its public log still shows the signing name and team ID (from before the fix); the owner was told how to delete it.
- 0.12.0 build 30 (iPhone/iPad) and Apple TV build 14: the two sections below. Neither has been tried on a real iPad or Apple TV yet.
- 0.13.0 build 31 (iPhone/iPad) and Apple TV build 15: the iPhone catch-up with the Android phone app.
- Apple TV 0.14.0 build 16: the Apple TV catch-up with the iPhone app (the "Apple TV 0.14.0" sections below).

## After 0.14.1 (not built yet): the tall cover and the silent trailer (iPhone, iPad)
Android 2.13.18 ("Silent trailor with a mute button, tapping that will give audio too") and 2.13.19 (the owner's "merging
seamlessly behind ... initial 5 seconds can show the usual poster/cover of movie, then the trailer starts", and "it can go
behind the notification bar too"), with 2.13.19's guard (a missing web view keeps the cover). Apple TV: nothing (tvOS has
no web view, so no trailer, and its title page is unchanged). Ported:
- **Where** (`TallCover.applies`): an iPhone held upright, and an iPad only in a window as narrow (up to 600 points wide,
  taller than wide: Slide Over, narrow Split View). Every such title page, with or without a trailer, classic and
  Journal. iPads with room, landscape and Apple TV keep their headers.
- **The tall cover** (`Dipash/Core/TallCover.swift`, `TallCoverLayer` in `Dipash/UI/SilentTrailerView.swift`): from pixel 0,
  behind the status bar and the floating back button, full width, 1.08 times the width tall, fading into the glow with a
  cosine fade over 62% of its height (24 stops). It is a layer behind the page that moves with it as it scrolls; the page
  itself starts under the status bar, so nothing in it, the player included, ever goes under the clock. The title starts
  80% down the cover (lower when the player and its button row need it). The first item keeps one height in every
  state, so the title and Watch never move. Picture: a textless TMDB poster (language none or "xx"; it rides in the
  extras request with `append_to_response=…,images` and `include_image_language=xx,null`, so no extra request; it
  crossfades in only once loaded), else the backdrop, else the poster; posters are cropped keeping more of their top.
- **The fade guard** (`TallCover.guardFade`, Android's `TallCover.guard`): the main text, the second text and the
  accent (as leaned over the glow) read at 4.5:1 over the glow's strongest spots and the page (`TallCover.glowBehind`),
  with the cover's own colours under the title, sharp and darker; where they wouldn't, the fade ends earlier, at the
  latest where the title starts; until checked it ends there. Worked out off the main thread from a 24-pixel copy.
- **The trailer** (`Dipash/Core/SilentTrailer.swift`, `TrailerController` and `TrailerWebView`): only TMDB's official
  trailer (the first "Trailer", else the first video; the catalogue's isn't used), in YouTube's official IFrame player
  (www.youtube.com/iframe_api, as Android) inside a `WKWebView`. The same page as Android's, loaded with
  `loadHTMLString(…, baseURL: "https://com.dipash.app/")` (Android's `loadDataWithBaseURL`, which gives the Referer
  YouTube asks for), with `enablejsapi=1`, `origin=https://com.dipash.app`, muted, `playsinline`, `fs=0`, `rel=0`, and
  YouTube's own controls, links and branding (no `controls=0`). Links in the player open in Safari. Timing as Android:
  the hidden player loads 1.5 s after the page is in front (Play's prefetch first) and waits, ready, until the cover
  has had 5 s; the back button then fades out (150 ms) and 200 ms later the player shows, directly under the real
  status bar, full width, 16:9; only then is YouTube asked to play. The cover behind eases (0.7 s) into a blurred, 30%
  darker copy (a 10-pixel copy brought up to 40 and smoothed twice, drawn once; no live blur). The row under the player
  holds the back button (left) and the mute button (right): "Turn trailer sound on" / "Turn trailer sound off" calls
  YouTube's `unMute()` / `mute()`; if YouTube's own mute control is used, the button follows it.
- **YouTube's rules**: nothing of ours over the player (the back button is gone before it shows and comes back only after
  it is gone; the slim top bar appears only after it has scrolled away); at least 200 by 200 points (iPhones 375 points
  wide and up; a 320-point Slide Over window gets the cover only); plays only while more than half of it is inside the
  page (the area under the status bar counts as outside).
- **Stops and is torn down**: at the end, on any YouTube error, if it isn't ready in 15 s or playing 10 s after that, if
  the page fails to load or the web view's content process ends, when half or more scrolls out of view, when the page
  leaves the front (another page on top, the app not active), when the source list opens, and on Watch. It doesn't come
  back on that page. Failure is quiet: the cover just stays. Nothing animates while idle (the glow holds still while the
  trailer plays; nothing polls; the network monitor only hears changes).
- **Setting**: Settings → Appearance → "Silent trailer on title pages": Off / Wi-Fi only / Always, default Wi-Fi only
  (Wi-Fi or Ethernet not marked expensive, so a phone's hotspot counts as mobile data). Low Power Mode counts as Off
  (Android: battery saver). Read once as a page opens. Needs the TMDB key. Kept on this device only (`silentTrailer` in
  settings.json by Android's names Off / WifiOnly / Always; Portable leaves it out, so backups, Send my setup and the sync
  file never carry it, as on Android). Android's text, with battery saver as Low Power Mode and "this phone" as this
  iPhone or iPad; on iPad it adds that it plays only in a phone-narrow upright window.
- **Differs from Android, and why:**
  - The status bar's colour can't be switched by one page on iOS (it follows the app's light or dark look), so instead of
    Android's `StatusBarArt.lightIcons` a soft shade of the other colour is laid on the cover behind the status bar,
    just strong enough for the clock to read at 3:1, only where the cover's top would want the other colour
    (`TallCover.statusShade`; `TallCover.lightIcons` and `topColour` are Android's).
  - Low Data Mode also counts as Off (the user asked apps to use less data; Android has no such check).
  - Reduce Motion doesn't stop the trailer (Android doesn't honour animations-off for it either).
  - "A missing System WebView" can't happen on iOS (WebKit is part of the system); the same quiet failure covers a load
    failure or the content process ending.
  - Android's opt-in **"Zoomed trailer"** (which knowingly departs from YouTube's player rules) is **not ported**: the
    owner kept it Android only.
- **Untested on a device** (no iPhone or iPad here, SwiftUI can't be drawn on Linux and YouTube can't be reached): the
  look on real covers and status bars, the textless poster choice on real TMDB data, the blur at full size, the shade
  behind the clock, YouTube accepting the Referer, the ready/playing events from a hidden web view, unmute, and the 5 s
  timing are compile-checked only.
- Core tests on Linux: 2645/2645 (+618: `CoreTests/TallTrailerTests.swift`, the cases of Android's SilentTrailerTest and
  TallCoverTest less the zoomed trailer: the setting and its storage, Low Power and Low Data Mode, the visibility rule,
  200 by 200, the page and its identity, bad ids, the bridge messages, links, the phases; the layout on every status bar,
  the picture choice, crops, the fade, the 4.5:1 guard on every look and cover colour checked row by row, the status bar
  colour and shade, the blur and the textless poster).

## After 0.14.1 (not built yet): a brighter artwork glow (iPhone, iPad; still on Apple TV)
Android 2.13.18 (owner: "In Dipash background glow color always look same faded, dull, and in other app bright glow
trickles of the brightest color"). The iPhone had the same dull glow (each half's average colour, capped dark) and it
never moved. Ported:
- **Colours by hue, not by average** (Core `Glow.pick`, `Dipash/Core/GlowColours.swift`): the 24-pixel copy of the
  artwork (was 12) votes by hue in 24 bins; vivid, bright pixels count most, greys, near-blacks and skin tones little or
  nothing. The winning hue's own colour is the first glow colour; the strongest hue at least 45 degrees away is the
  second if it has a real share (12% of the winner's). Pictures without colour (black and white films) keep the old
  average and stay neutral.
- **Rich shades** (`Glow.washTargets`, now the same for every page kind): dark pages saturation 0.75-0.95, brightness
  0.50-0.62 for the first colour, 0.70-0.95 / 0.32-0.46 for the second; light pages 0.70-0.90 / 0.70-0.85. The
  Journal's 80% / 68% lean toward the page is gone. "Your theme" still mixes in the theme's own colour (half and half).
- **Two clear pools over a gradient** (`AmbientGlow` in Theme.swift, used by the title page, the classic Home, the
  Journal Home and Beyond the Frame; the Journal's own `JournalGlow` is gone): one at the top left under the picture, one
  at the right edge halfway down, each drifting across and down on its own cycle (Android's paths, cycles and sizes,
  `Glow.Layout`, `Glow.Path`, `Glow.Drift`). The colours ease over 0.9 s when the artwork changes.
- **Battery:** a `TimelineView` asking for at most 10 redraws a second, paused: while the page scrolls (iOS 18 and later,
  `onScrollPhaseChange`), after two minutes on the page, when the app isn't active (scenePhase), with Reduce Motion (the
  pools then rest in one place), while the player covers the title page or Home, and always on Apple TV. While
  paused nothing is redrawn.
- **Readability guard** (`Glow.guardStrength`): the glow is turned down in steps of 0.05 (dark pages: the first colour
  first, then the second; light pages both together) until the main text and the second text read at 4.5:1 on the
  glow's brightest spots (`Glow.spots`). Over a glow (title page, both Homes, Beyond the Frame) the second text and the
  brass words (kickers, links) lean 35% toward the text colour (`GlowInkStyle`, through the environment); brass buttons
  keep their colour. Rating numbers on light pages are checked against the glow's darkest spot (`RatingInk.behind`).
- **Apple TV:** the Journal Home's tint is now the same glow (new colours and guard), held still with its pools at
  rest, as on Android TV. TV words don't lean, so the guard checks the plain second text and the glow is turned down a
  little more.
- **Differs from Android:** on iOS 17 the glow can't tell that the page is scrolling, so it keeps drifting (at 10 fps)
  while scrolling; still after two minutes. Leaning reaches the words that use `GlowInkStyle` (every plain second-text
  and brass text on those pages and in the Journal parts they use); a few words drawn in brass or second text inside a
  choice (for example "watched / not watched" lines) keep the theme's colour. Picked colours are rounded rather than
  cut down to whole numbers (a hue of exactly 45 degrees stayed 45 degrees). Classic Apple TV pages still have no glow
  (they had none before; Android TV's Home, title and sources pages have one): not added in this batch.
- **Untested on a device** (no iPhone, iPad or Apple TV here; SwiftUI can't be drawn on Linux): the drift, its pauses,
  how real covers pick and how bright the pools look are compile-checked only.
- Core tests on Linux: 2027/2027 (+30: `CoreTests/GlowColoursTests.swift`, the cases of Android's GlowColoursTest: hue
  voting beats averaging for a red/yellow/green cover, skin loses, black and white stays neutral, shades within the
  targets, the guard reaches 4.5:1 on every palette, red and blue keep most of the glow, yellow less, leaning; plus the
  drift paths and easing. The glow checks in ThemesTests follow Android's new GlowAndRatingInkTest).

## After 0.14.1 (not built yet): Daily Edition lead changes every day (iPhone, iPad, Apple TV)
The owner's Android report "The daily edition movie stays the same" (fixed there in 2.13.20) was the same on iPhone, iPad
and Apple TV. Cause: Home drew the saved copy as it was, every fresh banner kept the slide on screen first
(`HeroLogic.keepFirst`) and the result was saved again, so one title led day after day. The saved copy kept no day, the
banner's "day" was a UTC day, and the Journal's masthead read the clock when drawn, so after midnight the date could
change while the old film stayed. Ported from Android's `DailyLead`:
- **One lead per calendar day** (the device's local date), the same all day across reopening and refreshes, another the
  next day. Same feed for the classic Home banner, the Journal, and both Apple TV Homes (classic hero and Journal feature).
- **No visible swap**: a saved copy from another day gets the new lead before it is drawn, chosen from its other banner
  titles (then its popular rows); fresh rows keep it for the rest of the day. With no saved copy, the first fresh pick
  becomes the day's lead. The saved Home now keeps its day (`day` in Caches/home/feeds.json; an older copy without it
  still reads and gets a new lead).
- **No repeats**: the last 14 days' leads (date and title id, a few hundred bytes in Application Support
  `Dipash/home/leads.json`, the same JSON shape as Android's `files/home/leads.json`; this device only, never sent
  anywhere, not in backups or Send my setup) are skipped while anything else can lead; finished films, tonight's film and
  titles without wide art never lead. If every candidate led recently, the one led longest ago leads.
- **Left open past midnight**: back in front (scenePhase active) on a new day, the lead, the masthead date and the edition
  number change together, then rows load again quietly. Works offline (the new lead comes from what is on screen). One
  value, `HomeModel.day`, drives the masthead date and number on iPhone, iPad and Apple TV and the Journal's extra
  blocks (asked for that day). A clock or time zone that goes back turns the page too; leads dated after today are
  dropped and never hold a title back.
- The classic iPhone banner and the classic Apple TV hero go back to the first slide when a new day's lead arrives; the
  other slides keep their order for the launch.
- **Differs from Android:** Home loads one at a time now (a refresh or a new day seen while a load runs waits for it and
  loads again after), where Android cancels the running load. Logic is in Core (`DailyLead.swift`: `DailyLead`,
  `DailyEdition`, `DailyLeadStore`); HomeModel only calls it.
- **Untested on a device** (no iPhone, iPad or Apple TV here; nothing new is drawn, so no preview): the midnight turn on
  a real scene phase change and the pager going back to the first slide are compile-checked only.
- Core tests on Linux: 1997/1997 (+56, `CoreTests/DailyLeadTests.swift`, the same cases as Android's DailyLeadTest,
  run through a small stand-in for HomeModel with real files). The first case, a saved copy from yesterday led by A with
  A among the fresh rows, also checks that the old logic (saved banner kept first) leads with A, i.e. it failed before.

## 0.14.1 (owner said "Fix and build"): resume places after a resumed start
- The bug: with VLCKit 4.0.0a26, the ":start-time" option makes VLC report time and length from the start point.
  Checked on the iPhone and Apple TV simulators (branch vlc-starttime-probe): started at 20 s, after 5 s VLC said 5 s,
  with a length 20 s short. So every resume place saved after a resumed start came out early by the resume point,
  and the length, the 90 % watched mark and the chapter ticks were off. It was in every earlier iPhone and Apple TV build.
- The fix (VLCController, shared by iPhone, iPad and Apple TV): the film opens at the start and the player seeks to the
  saved place as soon as playback has begun (the place shown and saved meanwhile is the saved place). A stream that
  stops before the seek counts as failed (retry / problem panel), never as finished. A live stream that still can't be
  sought after 4 s plays on from where it is. The very first second of the film may show or sound before the jump.
- Compile-checked on both apps (ios-check run 51823715543); not tried on a real device yet.

## Apple TV 0.14.0 (owner said "Build"): Apple TV settings
The Apple TV catches up with the iPhone's older settings. Every page reads and writes the iPhone's own settings and
Keychain names (AppSettings, AppModel.openSubtitles / .mdbList / .trakt, ConnectService), so backups and Send my setup
carry the same keys both ways and nothing new is added to their formats. Only the TV screens are new
(`DipashTV/TVLooks.swift`, `DipashTV/TVMoreSettings.swift`). Core tests on Linux: 1941/1941 (27 new,
`CoreTests/TVSettingsTests.swift`). Both apps compile on GitHub's Macs. Nothing was tried on a real Apple TV: none of
this has been seen with the Siri Remote (focus coming back to the tile after a look change, the light palettes on a
real TV, the pairing code typed with the remote, a Trakt sign-in, sending a setup to a phone).
- **Theme on TV** (Settings → Appearance → Theme): the iPhone's modes (Light, Dark, Black, Auto) as pictures, the dark
  and light palettes as tiles in rows that move sideways (the side on screen first), the accents (greyed ones can't be
  pressed), the accent notes (now one shared text, `Look.accentNote`, which the iPhone uses too), and the theme dice:
  select rolls, the message with Undo stays six seconds, press and hold goes back (the iPhone's long press). With the
  Cinema Journal on, a choice switches it to "Your theme", as on the iPhone. **Every theme now draws on the TV:**
  before, a theme brought over from a phone was only partly drawn on the classic TV look (the screens weren't
  drawn again on a change, the system's parts stayed dark under a light palette, and the tint lagged one change behind). Now a look change
  draws every screen again (as the iPhone, `.id(Theme.key)`), light palettes draw the system's parts light, the tint
  follows at once, and the player stays dark whatever the theme. Home's place, the selected tab and the open Theme
  page are kept, and the remote's focus goes back to the tile last pressed. **Differs:** the TV app is kept dark by the
  system (its Info.plist), so Auto has no day and night to follow: it shows the dark palette and says so.
- **Language** (Settings → Language): Preferred audio, Dubbed fallback, Subtitle language and Turn on automatically, the
  iPhone's words. Checked that the TV player follows them: the shared PlayerModel picks the audio track (remembered
  language, the Invisible Assistant's, preferred, fallback) and turns subtitles on by themselves (`applyTracks`, no
  platform guard), the quiet online subtitle uses the same languages and switch, and one-tap Play puts streams in those
  languages first. They apply from the next video, as on the iPhone.
- **Accounts:** OpenSubtitles (the player's Subtitles → Online and Search by name ask it), MDBList (with Test key; the TV
  shows its scores in Beyond the Frame, Cinema Journal design) and Trakt (the user's own Trakt app ID and secret, then
  Trakt's device code shown large on the TV; the shared AppModel already scrobbles what plays on the TV, imports history
  and watchlist when Dipash opens and sends watchlist changes, so the TV only lacked the sign-in). Same look as the TV's
  TMDB key screen. The player's "no subtitle add-on" message (and the subtitle search's) now names the TV's places,
  Settings → Add-ons and Settings → Accounts → OpenSubtitles, instead of the iPhone's "Settings → Subtitles"
  (`SubtitleFinder.onTV`).
- **One-tap order** (Settings → Playback, under One-tap Play): the iPhone's order, Add a step, the three rules and Back
  to the default order. **Differs:** the TV can't drag or swipe, so selecting a step offers Move up, Move down and Remove
  (the moves are Core `StreamPicker.moved` / `removing`, tested). The Playback note now says the order, as the iPhone's.
- **Encrypted DNS** (Settings → Network): the four choices with "In use now" and the fallback note. The TV target already
  compiled `EncryptedDns` and applied the setting at start and on change (TVApp); only the page was missing. The words
  say "This TV's own" for the system's DNS.
- **Send my setup from the TV** (Settings, under Set up from your phone): the shared ConnectService could already send;
  the TV now lists devices on this Wi-Fi, asks before sending, and for a device not yet paired asks for the code it
  shows (the remote's number pad or the iPhone's keyboard). File backup and restore stay iPhone and iPad only (no Files
  on tvOS).
- **A favourite heart on TV title pages:** classic "Add to favourites" / "Favourite" with the heart (Android TV's
  words), Journal FAVOURITE ♡ / ♥ beside SAVE; the same favourites store as the iPhone (in backups, Send my setup and
  sync). The TV Library's empty Favourites shelf now says Android TV's "Press the heart on a title you love." with Find
  something, instead of pointing to the phone.
- Not done: subtitle look (size, colour, box, font, edge, position) and the other Sound and Player settings pages
  (they are set in the player's Tools on TV, or follow the phone's setup); Safe Story Mode and the carousel switch;
  Privacy, Diagnostics and the sync file on TV. Listed in PARITY.md.
- Shared files touched: new `Dipash/Core/TVSettingsText.swift` (Look.accentNote and tvModeLine, StreamPicker.stored,
  moved, removing, canAdd, SubtitleFinder.noSourcesTV and onTV, DnsChoice.tvLabel, tvLine and onTV); iPhone-only
  `Dipash/UI/AppearanceViews.swift` and `Dipash/UI/SettingsView.swift` now call `Look.accentNote` and
  `StreamPicker.stored` (same texts and behaviour). TV files: `DipashTV/TVLooks.swift` and `DipashTV/TVMoreSettings.swift`
  (new), `TVSettings.swift`, `TVApp.swift`, `TVDetails.swift`, `TVBrowse.swift`, `TVCinemaTools.swift`,
  `TVPlayerSubtitleSearch.swift`.

## Apple TV 0.14.0 (owner said "Build"): Apple TV memories
The Apple TV catches up with the iPhone's Memories (Android 2.13.x Memories 1–3; Android TV's Year page, Year row and
Library are followed where Android has them). The year is worked out by the iPhone's own code: `YearPageModel` moved
out of the iPhone page into a shared file (`Dipash/UI/YearPageModel.swift`) and Core `YearReview`, so the counts,
chapters, lookups (Cinemeta, and TMDB people with the user's key) and the facts cache are the same; only the TV screens
are new (`DipashTV/TVMemories.swift`). Core tests on Linux: 1914/1914 (16 new, `CoreTests/TVMemoriesTests.swift`).
Both apps compile on GitHub's Macs. Nothing was tried on a real Apple TV: none of this has been seen with the Siri
Remote (reading the year page to its end by moving down, focus after choosing an earlier year, the card sizes).
- **Your Year in Film page on TV**, as Android's TV page: the cover with the year and headline on the left and the
  picture clear on the right (Android's strong scrim, as on the iPhone: no brightness-tuned scrim or poster glow), the
  numbers, then the same chapters as the iPhone (Still to come, The short list as wide pictures across the page,
  Bookends, The calendar, What you reached for, Familiar faces up to 6, The long haul, Kept close 6 to a row, Moments,
  Earlier years, the notes). Posters, wide pictures and people open their pages; chapters with nothing to press still
  take focus with a brass line at their left, so the remote reads the page to the end (tvOS scrolls only by moving
  focus). Earlier years go back to the top of the page. The older Museum year gallery stays as it was.
- **The Home card on both TV Homes**, December (this year) and January (the year just ended) while that year has a
  finished title, until "Not now" for that year (kept on this TV under the iPhone's setting name). Classic Home: Android
  TV's row of two cards, "Open your 2026" and "Not now" ("Hide this card for 2026. It's always in Library."). Journal:
  the iPhone card's words ("2026, looked back"), OPEN YOUR 2026 and NOT NOW. Both say "Made on this TV".
- **Your Year in Film in Organise Home rows on TV**: the row the TV Home batch left out is back in the TV's list, with
  the iPhone's and Android's id (`year`) and place (after Your scenes), so a layout from a phone puts it where the phone
  had it, with its name; moving, renaming or hiding it on the TV writes the same `homeRows` entry. Both TV Homes show the
  card where the row stands (Android TV's Journal does the same; the iPhone's Journal keeps it near the top).
- **Library**: a "Your Year in Film" entry at the top in both looks (in January the year just ended, otherwise this
  one); each shelf now says what it's for when empty, instead of one "Nothing here yet": Watchlist ("Choose Watchlist
  on any title's page", "Save" in the Journal, with Find something opening Discover), Favourites and Moments. A Moments
  row is new in the TV Library (the same cards as Your scenes on Home: play, show the scene, delete). **Differs:** the
  TV has no heart on title pages, so the Favourites text says favourites come from the phone with Set up from your
  phone rather than Android TV's "Press the heart"; the Moments text names Tools → Time Machine → Save this moment, where
  the TV saves moments.
- **A moment as its card**: a long select on a moment (Home's Your scenes, See all, Library) offers "Show as a card": the
  iPhone's card, same design (its drawing is now shared, `Dipash/UI/MomentCardView.swift`), large on the screen, with
  Tall/Square and the line and note shown or left out (Safe Story Mode as on the iPhone). **Differs:** tvOS has no share
  sheet, so the TV only shows it; the screen says so and that sharing is on the iPhone or iPad.
- Shared files touched: `Dipash/Core/HomeLayout.swift` (the Year row in `appleTV()`), `Dipash/Core/TVJournalPlan.swift`
  (a Year slot and block), new `Dipash/UI/YearPageModel.swift` and `Dipash/UI/MomentCardView.swift` (moved from the
  iPhone-only `YearInFilmPage.swift` and `MomentCardSheet.swift`, unchanged apart from the card's kicker written out in
  place of the iPhone's JournalKicker, same face), `project.yml` (the two files added to the TV target). TV files:
  `DipashTV/TVMemories.swift` (new), `TVApp.swift`, `TVHome.swift`, `TVJournalHome.swift`, `TVBrowse.swift`.

## Apple TV 0.14.0 (owner said "Build"): Apple TV sources
The Apple TV catches up with the iPhone's Stream filters, Smaller file and "Keeps stopping to load" prompt (Android
2.13.14, phone and TV). The rules are the shared ones (Core StreamFilter and LighterFile, PlayFlow, PlayerModel); only
the TV screens are new. Core tests on Linux: 1898/1898 (10 new, `CoreTests/TVSourcesTests.swift`, for two small
helpers now shared by the iPhone and the TV: the "filters hide every source" check and the Smaller file row texts; the
iPhone's texts are unchanged). Both apps compile on GitHub's Macs. Nothing was tried on a real Apple TV: none of this
has been seen with the Siri Remote (the TV keyboard in the filter words, the prompt with a real slow connection).
- **Stream filters on TV**: Settings → Streaming → Stream filters, with the iPhone's three settings and words: Hide
  sources with, Put first (typed with the TV keyboard or the iPhone's), Save words, Largest file as a list (Any size,
  2, 4, 8, 15 GB) and Turn filters off. The same setting the TV's one-tap and prepared links already read, now one the
  TV can change. Kept on this Apple TV only, as on Android and iPhone: a setup sent from a phone leaves it alone. The
  note leaves out downloads (the TV has none).
- **The TV source list follows the filters**: hidden sources are left out and words put first come first in each
  add-on; at the top "3 sources hidden by your filters · Show them" (one focusable row; a click shows them, "Hide
  them" hides them again), or "Your stream filters hide every source found (N). Change them in Settings → Streaming,
  or show them here." once no add-on is still searching. Before, the TV's list showed everything.
- **Smaller file** in Tools → Picture and sound, only when there is something to offer ("2 lighter · from 1.4 GB"):
  up to 3 lighter files of the same film or episode, ready now, with the language when it differs; the film keeps
  playing while the chosen file's link is fetched ("Getting the 720p file…") and goes back to the old file if the new
  one doesn't start; Choose another source at the bottom. This replaces the TV's "This page is on iPhone only" for
  Smaller file.
- **"Keeps stopping to load · Smaller file?"**: after 3 stalls within 2 minutes (not after a seek), shown for 20 s at
  the top right, once per file, never switching by itself. As on Android TV, while it shows a click on the remote opens
  Smaller file and left and right still seek; with the controls showing it is also a button the remote can move to.
  The PlayerModel `#if os(iOS)` guard around the stall check is gone; it is the same few comparisons on the player's
  existing twice-a-second poll (no timer of its own until the prompt shows), and the iPhone path is unchanged.
- Not on Apple TV: the download-finished notification (the TV has no downloads).
- Shared files touched: `Dipash/UI/PlayerModel.swift` (the stall guard), `Dipash/Core/StreamFilter.swift`
  (`LighterFile.toolsLine`, `rowTitle`), `Dipash/Core/StreamList.swift` (`filtersHideAll`); iPhone-only files
  `Dipash/UI/SourcesList.swift` and `Dipash/UI/PlayerTools.swift` now call those helpers (same texts). TV files:
  `DipashTV/TVSettings.swift`, `DipashTV/TVBrowse.swift`, `DipashTV/TVCinemaTools.swift`, `DipashTV/TVPlayer.swift`.

## Apple TV 0.14.0 (owner said "Build"): Apple TV Home
Both Apple TV Homes (classic and Cinema Journal) catch up with the iPhone's 0.13.0 Home (Android 2.13.14 Organise Home
rows and 2.13.16 Discovery, whose TV rules are followed where Android has them). Everything uses the shared HomeModel
and Core (HomeLayout, ReadyRows, Tonight), so the loading, caching and no-repeat rules are the iPhone's; only the TV
screens are new (`DipashTV/TVHomeRows.swift`). Core tests on Linux: 1888/1888 (24 new, `CoreTests/TVHomeTests.swift`).
Both apps compile on GitHub's Macs. Nothing was tried on a real Apple TV: none of this has been seen with the Siri
Remote (moving between a row's buttons, the rename keyboard, the country list opening on the country in use, focus
when a "Loading…" card turns into posters).
- **Organise Home rows on TV**, from Settings → Appearance and from a last card on Home ("Your Home", in both looks):
  every row the TV Home can show with Move up, Move down, Rename (the TV keyboard, in a small dialog; empty goes back
  to the row's own name, 40 characters at most) and Hide/Show; the "Because you watched" group can't be renamed, as on
  Android; Reset to default; the add-on limit note. Buttons only. The order is the same `homeRows` layout as before
  (backups and Send my setup, not the sync file), so a layout sent from a phone arrives with it. Hidden rows aren't
  fetched (the shared model already skipped them); both TV Homes now also refetch recommendations and add-on rows when
  the layout changes, as the iPhone does.
- **The TV's rows**: Android's TV list (Continue Watching, Continue Series, One film tonight, Your Watchlist, Picked
  for you, Because you watched, Trending Movies and Series, New This Year, All-Time Greats, add-on rows, ready-made
  rows) plus **Your scenes**, which the Apple TV Home already had. Headings are now the layout's names (Android's), so
  "Popular films" reads "Trending Movies", "Up Next" reads "Continue Series" and "Top rated" reads "All-Time Greats";
  Your Watchlist is a new row on the classic TV Home (the Journal already had it). **Differs:** Featured isn't in the
  TV's list: on Apple TV those titles are the banner at the top of Home, not a row of cards as on Android TV. Your
  Year in Film wasn't either until the TV had its Year card (added since: Apple TV memories). Rows only another device shows keep their
  stored place.
- **The Journal follows the order**: its rows after the edition's pieces come in the user's order with the user's
  names (else the Journal's own headings); hiding Continue Watching or Continue Series takes them out of "Continue
  your story", hiding Your scenes its block, hiding All-Time Greats the curator's shelf (from top-rated) and the
  archive, hiding New This Year the "New this year" entries (as Android's TV Journal).
- **One film tonight** on both TV Homes, where its row stands: the film's picture (select opens its page), the reason,
  Play (only when selected; "Starting…" cancels) and "Another (2 left)" while any are left; when the last Another goes
  the remote moves to Play. The film isn't repeated in the banner, the rows or the Journal's blocks. A film only TMDB
  knows shows Details/OPEN instead of Play.
- **Ready-made rows and Popular films from your country**: the 16 rows to add and remove in the TV organiser, with
  "Add, needs key"; the country row's country from a TV list (this Apple TV's region first, then every country by
  name; it opens on the country in use, select picks; "this TV's region" where the phone says "this phone's"). On Home
  a row asks for its titles only when it comes near the screen (both Homes are lazy) and is kept a day as on iPhone.
  Until then a "Loading…" card (not focusable); with no key a card that opens the TMDB key screen; offline a card that
  tries again when selected (Android's card says it will try again when back online; it also does, on refresh, a key
  added or Home coming back to the front, with no network watcher, as on iPhone). Titles already on Home are left
  out; a row left with fewer than 6 isn't shown.
- **Rows load one by one**: the TV already used the shared model, which shows each catalogue as it answers (and the
  last launch's rows first); ready-made rows now load one by one as they come near the screen.
- **TMDB-only titles open**: a title page with a "tmdb:" id first looks up its IMDb id (playable as before); when TMDB
  has none, the page now opens from TMDB's own details (story, running time, cast and recommendations with a key) and
  says "TMDB has no IMDb id for this title, so your add-ons can't look up streams for it." instead of "isn't in the
  catalog yet". Android does the same (IMDb id first, else TMDB details only).
- **Logo contrast**: title logos on the TV banner and title pages are drawn in the page's ink when they're too dark (or
  light) for the page, the same check as the iPhone (Android LogoContrast).
- Shared files touched: `Dipash/UI/HomeModel.swift` (HomeFollows moved here from HomeView.swift unchanged, and
  `availableTV`), `Dipash/UI/HomeView.swift` (HomeFollows removed), `Dipash/Core/HomeLayout.swift` (`appleTV()`),
  `Dipash/Core/TVJournalPlan.swift` (layout order, tonight, notes, Organise; without a layout the old fixed order).
  The iPhone's behaviour is unchanged. TV files: `TVHome.swift`, `TVHomeRows.swift` (new), `TVJournalHome.swift`,
  `TVJournalKit.swift`, `TVSettings.swift`, `TVApp.swift`, `TVDetails.swift`.

## Apple TV 0.14.0 (owner said "Build"): Apple TV player
The Apple TV player catches up with the iPhone's 0.13.0 player (Android's PlayerActivity is still the reference for
wording). Everything uses the shared PlayerModel, so the logic is the iPhone's; only the TV's side panel and controls
are new. Core tests on Linux: 1864/1864 (no new Core logic, so no new tests). Both apps compile on GitHub's Macs.
Nothing was tried on a real Apple TV: none of this has been seen with the Siri Remote.
- **Night mode** on Tools → Sound (and Audio → Sound and timing), with "Apply now" (reopens the video at this moment,
  as on iPhone and Android). The note leaves out "Surround for headphones is in Settings → Sound": the TV has no such
  setting.
- **Chapter ticks** on the TV's progress line, from the same chapter list as Tools → Chapters.
- **The stream and "playing" line** under the title, in gold, instead of the bare file line (the file as chosen plus
  what VLC decodes once it knows), the same line the iPhone shows.
- **Playback info** (Tools → Expert): Start (time to start, why, add-ons, usually starts), Video, Audio and Stream
  with "Chosen", the same rows as iPhone, live while the page is open; and **Stats on screen**, a small live box at
  the top right (top left on iPhone; on TV that is where the title and the age rating are). Every row takes the remote
  so the page scrolls; the rows do nothing when clicked.
- **Repeat last line**: a row at the top of Subtitles (as on Android) and in Tools → Find your place. Exact with a
  subtitle file added here, otherwise back 5 s (VLC can't hand over a built-in track's lines, as on iPhone).
  **Differs:** no long press on the remote for it (Android and iPhone: hold Subtitles). SwiftUI on tvOS has no
  dependable way to tell a long click from a click on a button without a device to try it, so it is a row only.
- **Online subtitles inside the panel** (Subtitles → Online): the subtitle add-ons and OpenSubtitles (with your key)
  are asked 1.5 s after the picture is up, or when Subtitles opens first, the same as iPhone; up to 3 per preferred
  language, "More" for all (same release first), "Ask again" when an add-on didn't answer. The best one in your
  language is added quietly when subtitles are on by preference and no track is in that language (Android
  autoAddOnline). The PlayerModel `#if os(iOS)` guards around this are gone; the iPhone path is unchanged. The TV's
  older full-screen search stays under Add as **Search again** (a fresh search in a full-screen list; it searches by
  the same IMDb id, not by name, so it isn't called "Search by name").
- **Choose another source** is now a Tools row too (from a title's sources only), not only in the problem alert; it
  keeps your place and opens the title's source list.
- **Who's in this** (Tools → Find your place, for catalogue titles): the cast with photos (with a TMDB key, character
  names and, for an episode, its guests); with a TMDB key each person opens a page in the panel (role, born, place,
  known for, the start of the biography, ten titles). Without a key, the names from the catalogue.
- Not on Apple TV (and why): Open in another player (tvOS has no dependable hand-off of a link to another app),
  Load a subtitle file (no file picker on tvOS). Frame Explorer, Controls and Ask the Movie stay iPhone-only.
  Smaller file and the stall prompt came in the next batch (Apple TV sources, above).
- Shared files touched: `Dipash/UI/PlayerModel.swift` only (three `#if os(iOS)` lines removed). TV files:
  `DipashTV/TVCinemaTools.swift`, `DipashTV/TVPlayer.swift`.

## 0.13.0 (owner said "Build"): the player when things go wrong, and subtitle tools (catch-up batch 4)
Ported from Android's PlayerActivity (handleError, showProblem, openExternally, onlineSection/autoAddOnline,
repeatLine, HoldSeek, showPlaying, the resume note), PlayerErrors and StreamPicker.why. Core tests on Linux: 1864/1864
(80 new, `CoreTests/Batch4PlayerTests.swift`). Both apps compile on GitHub's Macs. Nothing was run on a phone: none of
this has been seen working with a real dropped connection, a real VLC error or another player installed.
- **A dropped connection is tried again** on Android's schedule (2, 4, 8, 16, 30 s; "Connection lost · trying again"
  in the middle of the screen), and at once when the network comes back (NWPathMonitor, started only after a failure),
  reopening the same link at the same second; "Back on" once it has played on for 5 s. **Differs, because of VLC:**
  Android's player says why it stopped (an HTTP code, a timeout); VLC on iPhone only says "error". So after VLC gives
  up, Dipash asks the server once for the first byte of the same link (the same headers, nothing downloaded beyond the
  answer) and decides from that: no answer = connection lost (retried); 403/404/410/400 = the link is dead (only then
  a fresh link from the source, which moves to another source only if the fresh one fails too); 429/5xx = retried;
  401 = sign-in needed; a link that answers fine = a drop if the video had shown a picture, otherwise "Can't read this
  file". Before, every VLC error went straight to a relink, which marked the source as failed. VLC sometimes reports a
  drop as the end of the file: stopping more than a minute before the known length is now treated as a drop (the
  film isn't marked watched and the player stays). Live streams (no length) still close at their end.
- **Problem panel** instead of the bare "Can't play this · Close": Android's title and plain reason (The link has
  expired, Connection lost, Can't read this file, Sign-in needed, Too many requests, The server had a problem…) with
  Try again, Choose another source (from a title's sources), Open in another player and Close the player. Apple TV
  gets the same reasons and choices in its alert, without other players. While the panel is up, one-tap's slow-start
  switch waits for your choice. Android's decoder rows ("Try the software decoder") aren't there: VLC picks its own.
- **Open in another player**: iPhone has no "Open with" chooser for links, so Dipash offers the installed ones of a
  short list by their own address schemes: VLC, Infuse, Outplayer and nPlayer (declared in the app's Info so iOS lets
  Dipash check which are installed). Only a plain web link goes, the one the video plays from: never a file only
  Dipash can read, never your own Jellyfin/Emby/Plex/WebDAV server (its sign-in would have to go with it), never a
  link that needs a sign-in header. Headers like User-Agent can't go with it, so some add-on links may not play there.
  The player closes once the other app opens, as on Android.
- **Subtitles → Load a file**: .srt, .vtt, .ass, .ssa from Files, copied into the app's temporary folder and added
  with VLC's addPlaybackSlave, without reopening the video (max 8 MB).
- **Subtitles → Online** inside the panel (Android 2.13.14): the user's subtitle add-ons and OpenSubtitles (with
  their key) are asked 1.5 s after the picture is up, or when the panel opens first; up to 3 per preferred language,
  the rest behind "More" (a page that lists all, same release first); "same release" marked; nothing downloaded until
  one is picked. Plain reasons when nothing comes back: no subtitle add-on, "<add-on> didn't answer within 15 s",
  "answered with an error (500)", "sent an answer Dipash couldn't read", "<add-on> has no subtitles for this title",
  or no IMDb id; "Ask again" retries. The separate "Find online" sheet is no longer on iPhone's subtitle page (Apple TV
  keeps its search). **Differs:** titles only TMDB knows aren't looked up by their IMDb id yet, and the file name isn't
  sent to the add-ons for release matching (Android does both).
- **Best online subtitle added quietly**, once, with Android's rules: subtitles on by preference (this title's last
  choice, else Settings → Subtitles on by themselves) and no track (in the file or from the add-on) in a preferred
  language: the best one in the first such language goes on ("Subtitles: English (from OpenSubtitles v3)"), and is
  remembered for the title when Remember tracks is on. A failed quiet download says nothing.
- **Repeat last line**: hold the Subtitles button, or Subtitles → Repeat last line. Goes back to where the last line
  started (again within 4 s: one more line back), using the lines of a subtitle file added in the player while it's the
  one on screen; otherwise back 5 s ("Back 5 s · subtitles are off" when they're off). **Differs:** VLC can't hand over
  the text of subtitles inside the video, so with a built-in track it's always back 5 s (Android knows every line).
- **Hold back/forward to keep seeking** (Android HoldSeek): after about half a second the target runs at 2, then 6
  (after 2 s), then 18 (after 5 s) seek steps a second, shown in the middle; one seek on release. A tap is one step.
- **Chapter ticks on the timeline** where each chapter after the first starts (the file's chapters, or the server's).
- **The line under the title**: the file as chosen ("1080p · WEB-DL · 4.2 GB · TorBox") and, once VLC knows,
  "playing 1080p HEVC", in gold, as on Android. **Differs:** no HDR and no Mbps: VLCKit's track details don't give the
  colour transfer, and VLC's input rate is the download speed, not the file's bitrate.
- **"Resuming at 12:34"** as a video opens from a saved place (not in Immersive mode; a "why this source" note wins).
- **Playback info → Chosen**: "Chosen by Dipash · Torrentio · link marked ready · …" or "Picked by you · …" (one-tap,
  and Dipash moving to another source, count as chosen by Dipash; the source list and Smaller file as picked by you).
- **Night mode in the player** (Sound page, Android's wording). VLC sets its compressor when a video opens, so a change
  shows "Apply now", which reopens the video at this moment (as the subtitle look already did).
- **Watched at 90 %**, exactly Android's WATCHED_FRACTION (position ≥ 90 % of the length). Before, the iPhone needed
  95 % or the last 5 % (at most 10 minutes). This rule marks items watched in Continue watching and adds a finish;
  Trakt is unchanged (its stop scrobble sends the percentage and Trakt applies its own 80 % rule).
- **Not done, and why:** subtitles moving up while the controls show: VLCKit sets the subtitle margin only when a
  video opens (no live setting), so it would mean reopening the video every time the controls appear. Who's in this →
  the person's page in the app: the player's own person page (photo, life, credits) stays; the app has no route to
  open a page from inside the player across tabs without closing the film.
- **Shared with Apple TV** (compiled for both): PlayerModel.swift (retry, link check, network watch, subtitle search,
  repeat, hold seek), PlayerScreen.swift (the problem panel and file picker are iPhone-only), PlayFlow.swift ("Chosen"),
  and Core. Apple TV's alert changed in TVPlayer.swift.

## 0.13.0 (owner said "Build"): Sources and one-tap on iPhone (catch-up batch 3)
Ported from Android 2.13.14 (Stream filters and Smaller file) and the related 2.13.2 one-tap fixes. Core tests on
Linux: 1784/1784 (75 new, `CoreTests/SourcesTests.swift`). Both apps compile on GitHub's Macs; nothing was run on a
phone, so none of the player parts (switching files, the stall prompt, the clip check, add-on subtitles in VLC) have
been seen working yet.
- **Stream filters** (Settings → Streaming → Stream filters, with Android's wording): words to hide (CAM, HDTS), words
  to put first (Hindi, AMZN) and Largest file (Any size, 2, 4, 8 or 15 GB). Whole words or phrases of whole words in
  the add-on's name, description and file name, with the title's own words taken out first (hiding "Hindi" keeps
  "Hindi Medium"); a word put first also matches a language the add-on lists (a flag or a language name; the 20
  languages Dipash reads). Files with no size are kept. Season packs: a pack's size within the limit counts as within
  it; only a pack-listed size over it (no exact size from the add-on) counts as unknown and is kept. Applied, as on
  Android, to one-tap Play (hidden files never picked; a put-first file beats the usual order and needn't be in your
  audio language; with words put first, only such a file is taken at once), prepared links, downloads (the ↓ button's
  pick) and the source list: "N sources hidden by your filters" with Show them / Hide them, in red when they hide
  every source found, put-first files first in each add-on. One-tap's "why nothing played" line names the filters
  when they hid everything. Differs: Android opens the editor inline in Settings; the iPhone opens a page (iOS forms).
- **Device only, as Android**: Android keeps the filters out of backups, the sync file and Send my setup (checked in
  Backup.kt: no stream_filter keys), so the iPhone does too; restoring leaves them alone. They live in settings.json
  (`streamFilterHide`, `streamFilterPrefer`, `streamFilterMaxGb`).
- **The old one-tap Largest file (5, 8 or 10 GB in One-tap order) is gone**, folded into the filters' Largest file,
  which Android has instead: a saved 8 GB becomes 8 GB, a saved 5 GB becomes 4 GB (the nearest that isn't larger),
  once. One-tap's own rule stays "never over 10 GB". The difference to know: the filters' limit also hides the large
  files in the source list (with Show them), where the old one only steered one-tap.
- **Also from Android's one-tap (2.13.2 and the 2.13.14 review)**: an add-on that marks its ready links (⚡, +) leaves
  its unmarked ones not ready; "uncached", "not cached", ⏳ and ⬇ mean not ready; "uncached" is no longer read as
  cached. A season pack shown over 10 GB is no longer skipped by one-tap: it comes after files known to be within the
  limit and is never taken at once.
- **Choose another source** (player → Tools, and on the Smaller file page): saves the place, closes the player and
  opens this title's source list with the answers already in; the stream picked there starts where you were. Differs:
  Android offers it on the Smaller file page and its problem panel; the iPhone also has it in Tools (the owner asked
  for it there), shown only for videos from a title's sources.
- **Smaller file** (Tools → Picture and sound, only when there is something to offer): up to 3 lighter files of the
  same film or episode, ready to play now, at least a quarter smaller than the file playing (whose size must be known;
  a pack's size is unknown here), naming the title, passing the title check, not 4K or REMUX, not hidden by the
  filters, same request headers; same audio language first, then the largest. Rows show quality, size, source and
  service, and the language when it differs. Worked out from the add-ons' latest answers when Tools opens (no new
  request). Choosing one gets its link while the film keeps playing (45 s at most), then the same VLC player opens it
  at the same moment; if it fails, ends at once or hasn't got going within 20 s, the old file comes back where it had
  got to (paused if it was paused) with "The smaller file didn't start, so this one carries on", and that file isn't
  offered again. **"Keeps stopping to load · Smaller file?"**: after 3 stalls within 2 minutes (not within 3 s of a
  seek), top right for 20 s, once per file, only when there is something to offer and no panel, lock or picture in
  picture is up; it never switches by itself. Differs: Android re-checks an added subtitle's timing after a switch
  (auto-sync); the iPhone has no auto-sync, so it only puts the subtitle files you added back on (with your timing).
- **Subtitles that come with an add-on stream** (`subtitles: [{url, lang}]`, web links, at most 30) go into VLC's
  subtitle list (not switched on by themselves), also after a Smaller file switch. Differs: VLC names these tracks
  itself (Android labels them "eng 1"), so one may show as "Track 3" and, naming no language, it is listed with the
  preferred ones rather than behind "Other languages". Untested with a real add-on that sends them.
- **A short "not available" clip counts as a failed source** (Android 2.13.2): when one-tap's link plays a video under
  a minute long (once playing, the length known) and a film or episode was expected, the player closes it and the next
  best source plays with "<add-on> sent a short "not available" clip instead of the video · playing …"; with nothing
  else, the list opens saying so. The clip's place is never saved, so the real video's saved place stays. As on Android
  the expected length is unknown for ordinary plays (only moments know it, and the iPhone doesn't pass it yet), so any
  clip under a minute from one-tap counts. Hand-picked streams are never switched.
- **Download notice** (Android has a progress notification, asking permission on the first Download): iOS has no
  ongoing notification, so the iPhone posts one when a download finishes ("Downloaded") or stops ("Download stopped")
  while Dipash isn't on screen. Permission is asked when you start a download (iOS shows the question only the first
  time); saying no just means no notices. iPhone and iPad only.
- **Apple TV** compiles with the shared changes (PlayFlow, PlayerModel, VLCController, AppModel, DownloadManager, Core).
  The TV's one-tap reads the same filter settings, but the TV has no screen to set them, so they're off there (its
  source list doesn't count hidden sources); the TV has no Smaller file or Choose another source (no Tools rows), and the stall prompt is iPhone-only.
  Add-on stream subtitles and the clip rule apply on the TV too.

## 0.13.0 (owner said "Build"): Home and Discovery on iPhone (catch-up batch 2)
Ported from Android 2.13.14 (Organise Home rows) and 2.13.16 (Discovery a, b, c). Core tests on Linux: 1709/1709 (103
new, `CoreTests/HomeDiscoveryTests.swift`). Both apps compile on GitHub's Macs; nothing was run on a phone.
- **Organise Home rows** (Settings → Appearance → Organise Home rows, and the link at the end of Home in both looks):
  every row Home can show, with Move up, Move down, Rename (inline, under the row; empty goes back to the row's own
  name, 40 characters at most) and Show/Hide; "Because you watched" can be moved and hidden but not renamed; Reset to
  default. The same row ids and JSON as Android (`continue`, `scenes`, `year`, `upnext`, `pick`, `picked`, `because`,
  `watchlist`, `movies`, `series`, `new`, `top`, `addon:<Android's catalogue key>`, `ready:…`), stored in
  settings.json and carried as `homeRows` (outside `settings`) in Back up to a file and Send my setup, both ways; not in
  the sync file or key vault. Unknown row ids (rows only Android or a TV shows) are kept in place through every change;
  a file without `homeRows` leaves the order alone; the default order isn't written (as Android).
- **Both looks follow the order.** Classic Home draws its rows in the user's order (renamed headings too); Your Year in
  Film's card is now a movable, hideable row there. Journal Home keeps its edition blocks and follows the order for its
  plain rows (One film tonight, series, saved for later, recommendations, ready-made rows, add-on rows), as Android;
  hidden rows take their blocks with them (Continue, Continue Series, Your scenes, the Year card, Trending Movies the
  spread, All-Time Greats the shelf and archive, New This Year the fresh list).
- **Hidden rows aren't fetched**: New This Year; the top-rated films unless One film tonight still needs them;
  recommendations when both Picked for you and Because you watched are hidden; add-on rows. The top-rated series
  catalogue the old Tonight's pick used is no longer asked at all. Showing a hidden catalogue again loads Home quietly.
  The add-on limit (12) counts shown rows in the user's order, and Organise says when more are shown than load.
  Moving or renaming a row doesn't fetch it again.
- **Ready-made rows** (16, all off by default, in Organise): the nine Cinemeta rows (no key) and six TMDB rows plus
  Popular films from your country, with Android's names, lines, sources and queries. "Add, needs key" without a TMDB
  key; an added row then says it needs a key on Home with "Add a key in Settings" (opens the TMDB key page). A row loads
  only when it comes near the screen (Home's rows are now a lazy stack), is kept for a day in Caches/home/ready-rows (60
  titles; TMDB rows read up to three pages; a failed later page keeps the earlier ones and asks again next time), shows
  its kept copy offline and "Couldn't load this row…" with nothing kept. No repeats: titles already on Home (banner, One
  film tonight, built-in, recommendation and add-on rows, earlier ready rows, and in the Journal the day's feature and
  The Unexpected Pick) are left out by name and year; a row left with fewer than 6 isn't shown and Organise says
  "Hidden for now: its titles are already on Home." Retries: on refresh, when a TMDB key is added and when Home comes
  back to the front. Differs: Android also retries the moment the network returns; the iPhone has no network watcher
  on Home, so it waits for one of those.
- **Popular films from your country**: the country is the phone's region (Settings → General → Language & Region),
  never its location; Organise shows "Country: India (this phone's region)" with Change, which opens a searchable list
  (this phone's region first, then every country by name). A made-up code falls back to the region, no region to the
  United States (said so). The pick travels with the layout; each country is cached apart; a late answer for the old
  country is ignored.
- **One film tonight** replaces Tonight's pick in its place and row id: one film, films only, from the watchlist, then
  favourites, never ones finished, marked watched, played to the end here (the finishes record) or part-watched; for a
  new user a highly rated film from All-Time Greats. Android's reason lines; the same film all evening until 5 am, a
  restart included (one small file, Application Support/tonight.json, not in backups, setup or sync); Another (at most
  3, skipping films started since); Play (one-tap, only when tapped) and Details (or the picture). It's chosen on the
  phone with no network call, and re-checked when the lists change and when Home comes back to the front. No repeats:
  a new banner leaves tonight's film out and a new choice leaves the banner's films out; the Journal's day feature is
  now the first banner title, and the page doesn't repeat tonight's film.
- **TMDB-only titles** (no IMDb id) open from TMDB's own details (title, year, running time, trailer) plus the usual
  TMDB extras (cast, makers, recommendations), as Android's Details.kt, instead of "isn't in the catalog yet". This
  covers ready-made TMDB rows, person pages (credits), Discover and every TMDB link. Play still goes through the add-ons,
  which mostly need an IMDb id, so such a title may find no sources (as on Android).
- **Rows appear one by one**: each Cinemeta catalogue's row shows as it arrives; the banner is built from Cinemeta's
  rows at once and TMDB's trending titles join only if they (and their IMDb ids) are ready within 1.5 s, keeping the
  slide on screen. Before, Home waited for all five feeds.
- **Logo contrast**: a title logo with too little contrast against the page (WCAG under 2.5:1, measured on a 48 px copy
  once per logo) is drawn in the page's text colour (Android's LogoContrast), in Home's iPad banner and on title pages.
- Shared with the Apple TV build (compiled there, not used on its screens): HomeModel (incremental loading, hidden-row
  rules, tonight; the TV Journal's feature is now the first banner title, as Android), AppModel, Theme (RemoteImage's
  tint) and the new Core files. The TV's own Home still has its fixed rows and no Organise screen or One film tonight
  row (Android TV has both); left for a TV batch.
- Untested (no device): everything above on a real iPhone/iPad, the nine Cinemeta genre lists with real data, the
  country row with a real key, an evening across 5 am, a backup round trip with Android's file, and the logo tint with
  real logos.

## 0.13.0 (owner said "Build"): Memories on iPhone (catch-up batch 1)
Ported from Android 2.13.15 (Memories 1–3). Core tests on Linux: 1606/1606 (119 new, `CoreTests/MemoriesTests.swift`).
Both apps compile on GitHub's Macs; nothing was run on a phone.
- **Saved moments in Back up to a file and Send my setup**, in Android's shape (`moments`: the moment's JSON without
  `uri`/`origin`, optional `picture` as base64 JPEG). Never in the file: stream links, add-on names, moments of the
  user's own files and links. Settings → Sync & backup shows "Include the moments' pictures (adds about 1.2 MB)" when
  there are pictures (on by default, as on Android) and the "N moments from your own files or playlists can't be
  included" note. Send my setup adds pictures up to 4 MB, newest first. Restore follows Android's rules: same id, or
  the same title within two seconds of the same place, is kept as it is and only gains a missing picture; unsafe ids
  get a fresh one and picture paths always stay in the moments folder; non-JPEG or over-1 MB pictures and broken
  entries are skipped alone; the summary says "N saved moments". Not in the sync file or key vault (as Android).
  A file over 64 MB is refused with Android's message.
- **Pictures are JPEG now.** VLC writes its snapshots as PNG whatever the file is called, and Android only takes JPEG,
  so a moment's picture is turned into a 480 px JPEG (quality 0.8) just after it is taken, and once, in the
  background, for pictures saved before this version. Export also converts any picture still in PNG.
- **Finishes** (`finishes`: key, at, title, minutes; IMDb titles only): recorded when playback becomes finished
  (not on marking by hand, a Trakt import or a place handed over from another device); a rewatch finished again
  counts again; Year in Film counts a title once per year. Marking not watched, Remove from Continue and Clear watch
  history forget them. They travel in backups, Send my setup and the sync file, merge without duplicates, and a file
  without them is read from its finished history entries that have a running time (Android's rule). On first launch the
  record is filled once from finished history with a running time (like Android's database update; same limit: a title
  marked watched by hand after part of it was played has a running time, so it may be in that first fill).
  Differs: the iPhone's own "finished" rule is unchanged (under 5 % and 10 minutes left, or the credits), Android's is 90 %.
- **Moments keep release and year.** Playing a moment again waits up to 8 s for an add-on to list the same file
  (same name ignoring case and punctuation) and plays it with "The same file as your saved scene"; otherwise one-tap
  runs as usual with the year known (so a sequel or remake is less likely). Older moments without them work as before.
  Not ported: Android's player note when the opened file is more than 3 min and 4 % longer or shorter.
- **Moment cards** (Library → Moments: the share button on each card, or the long-press menu): preview first, Tall or
  Square, "Include the line and your note", Safe Story Mode (an episode names only "S1 E10", words start off). The
  picture is the saved frame, else the poster, else the time. Share draws the card again with ImageRenderer at exactly
  1080 × 1920 or 1080 × 1080, saves it as `moment-card.png` in the app's temporary folder (replacing the last; older
  ones go after an hour) and opens the share sheet with the picture alone. Your own files get a readable title and
  the file's year. Untested: the shared picture against the preview on a real phone, and the fonts in ImageRenderer.
- **Your Year in Film** (`Core/YearReview.swift` for the maths, `UI/YearInFilmPage.swift`): cover, numbers ("hours,
  estimated"), the short list, Bookends, The calendar, What you reached for, Familiar faces (TMDB key), The long haul,
  Kept close, Moments, Earlier years and the notes, with Android's thresholds and words. Genres come from Cinemeta,
  people from TMDB with the user's key, kept in `Application Support/Dipash/year/facts.json` (looked up 4 at a time,
  saved every 8). Opened from Library ("Your Year in Film", always) and from a Home card in December and January
  ("Open your 2026" / "Not now", remembered per year) on the classic Home (under Your scenes) and the Journal Home
  (near the top). The card is a self-contained row (`YearHomeRow`) ready for Organise Home rows in batch 2. Differs:
  the cover always uses Android's strong scrim (Android lightens it after reading the picture's brightness) and has no
  poster-colour glow. The older "Your <year> in film" Museum page is unchanged (it is shared with Apple TV).
- **Library empty states**: "No favourites yet" and "Your watchlist is empty", each with Discover, and "No moments yet".
  The iPhone keeps all shelves on one page, so these are small cards rather than Android's full-page states, and the
  watchlist text says "Tap + on any title" (the iPhone's button is a +).
- Shared with Apple TV (compiled there too): Core files, `AppModel.swift`, `PlayFlow.swift`, `PlayerModel.swift`. The
  cards, the Year page and the Home card are iPhone/iPad only; Apple TV moments now keep release and year and JPEG
  pictures, and its backups/sync carry finishes.

## 0.12.0 (iPhone/iPad build 30; owner said "Build"): Cinema Journal on iPad

Owner: "Do iPad and Apple TV Journal both." The Cinema Journal was iPhone only because its pages were laid out for a
phone's width; this brings it to iPad with layouts of its own (Android has no tablet Journal to copy, so the iPad
design follows the iPhone Journal). Compiled by the iOS check workflow; not tried on a real iPad yet.
- **Turning it on:** Settings → Appearance shows "Cinema Journal design" and the Journal colours on iPad too (the
  caption says "Kept on this iPad only"). Apple TV is unchanged by this (its own Journal work is separate).
- **When the iPad layouts apply:** by size classes, not by device: regular width and regular height (an iPad full
  screen, or a wide Split View pane). Narrow Split View and Slide Over get the iPhone layouts. Every iPhone, portrait
  or landscape (compact height), keeps exactly the iPhone layouts; the phone code paths are unchanged.
- **Page measures (iPad):** content centred up to 1180 pt wide with 20 pt more margin each side; running text kept to
  a column of about 680–720 pt.
- **Section bar and swiping:** the four words stay together in the middle (640 pt) instead of spreading across the
  screen. The sideways swipe between sections and Collection's tabs is the same code as on iPhone.
- **Journal (Home):** bigger masthead; the day's feature with its picture on the left and its words beside it when
  the page is at least 900 pt wide (landscape, or a 12.9/13-inch iPad upright), else the picture across the page and
  the words in a column; the curator's shelf with its numbered contents beside the posters; "Three films" with the
  wide picture and the two posters side by side; the archive in four staggered columns (three under 900 pt); "New
  this year" in two columns; larger cards in Continue, Your scenes and the rows; the special edition, double feature,
  unexpected pick and three reasons kept to a column; Somewhere on Earth with its photo beside the places. Top Rated
  ("Discover more") has larger posters.
- **Discover:** heading and search field in a column; the six moods in two columns; the gallery goes one wide picture
  beside its story, then three posters, then four; search results (Films, Series) in two columns; the filter pills
  keep a phone's spacing.
- **Title page:** the title, actions, story, Before You Watch, the Beyond the Frame teaser and "Directed by" keep to a
  720 pt column set to the left; the tall iPad picture stays; episodes in two columns. In narrow Split View the
  Journal title page now uses the phone picture and layout (the classic page keeps its old device rule).
- **Person page:** the Journal biography keeps to a 720 pt column.
- **Beyond the Frame:** a 16:9 opening picture (a phone's 4:5 would be taller than the screen) with a larger title;
  chapters in a centred 960 pt column with their text kept to 680 pt; Casting and crew with the faces on the left and
  the story beside them; Sound and vision with the composer and album cards on the left, where to listen and the
  story beside them; stills and photo moments across the whole screen (the moment's quote kept to a readable
  measure); After the Credits and the director's genre bars kept narrower. TMDB lists opened from it have larger
  posters.
- **Rabbit Hole:** the chain on the left and "Pick a door" beside it.
- **Unchanged on iPad:** Collection (Library, Watching, Passport, Sources) and Settings use the same lists as the
  classic iPad app.
- **Shared code touched:** `UI/Theme.swift` gains `Theme.journalDevice` (true on iOS, false on tvOS) and passes it
  where it passed `isPhone`; tvOS behaviour is the same as before. Core is unchanged (its `phone:` parameter now
  means "the Journal is offered on this device").
- **Still to check on a real iPad:** every Journal page in portrait and landscape on an 11-inch and a 13-inch iPad;
  Split View at 1/2 and 2/3 and Slide Over (the switch between iPad and iPhone layouts as the pane is resized);
  that swiping between sections doesn't fight horizontal rows or the system's edge gestures; the feature picture's
  crop beside its words; the glow behind the wider Home; Stage Manager window sizes.

## 0.12.0 (Apple TV build 14; owner said "Build"): Cinema Journal on Apple TV

Owner: "Do iPad and Apple TV Journal both". The Google TV Journal (Android 2.13.12) ported to the Apple TV app. Compiles
in the iOS compile check (both apps); **not tried on an Apple TV yet**, so focus and layout are written for the Siri
Remote but unchecked on a real screen. Nothing new is fetched beyond what the iPhone Journal already asks for.
- **Switch:** TV Settings → Appearance → Cinema Journal design, then Journal colours (Ink, Paper, Noir, Your theme).
  The same `journal` / `journalPalette` settings as the iPhone, kept on this Apple TV only (not in backups, the setup
  transfer or sync: Portable leaves them out). With it off, every TV screen is as before (the TV's only visible change
  is the new Appearance section in Settings). Paper is a light page, so the TV asks for the light system style only
  while the Journal shows Paper; otherwise it stays dark as before.
- **Side menu (top tabs):** JOURNAL, DISCOVER, SEARCH, WATCH, LIBRARY, SETTINGS in capitals. Apple TV keeps Discover and
  Search as separate tabs (Google TV folds them into one).
- **Journal Home:** the masthead (Dipash., today's date, THE DAILY EDITION · Nº day of the year), the day's feature
  (Tonight's pick, else the first banner title) with WATCH FILM (RESUME FILM, or SEE EPISODES for a series), SAVE /
  SAVED ✓ and FULL STORY → (the title page); then the anniversary special edition, Continue your story (in progress and
  next episodes), Your scenes (Apple TV's classic Home has them, so they stay), The curator's shelf, The double feature
  (with the director's page), From the archive, The unexpected pick, Recently released, One film three reasons,
  Somewhere on Earth (places open their films: no maps or web pages on TV), then the classic TV rows (popular films and
  series, your watchlist, more "Because you watched", new this year, top rated, add-on catalogues) with no film
  repeated, and "— End of today's edition —". Blocks come from `Core/TVJournalPlan.swift`; the extras are the iPhone
  Journal's (`JournalEditions`, once a day, cached).
- **Focus on Home:** each block's heading is brought to the top when the remote enters the block, and moving up into
  the feature always scrolls the page right back to its top, so the masthead and the whole feature are in view (the
  Google TV report: the top cover stayed cut off after scrolling down and up). The first focus is WATCH FILM. Needs
  checking on a real Apple TV: that the scroll after each move doesn't fight the system's own focus scrolling, and that
  Back from a title page returns to the same card.
- **No idle animation:** the page tint is one still wash from the feature's colours (`TVJStillTint`); no carousel.
- **Title page:** with the Journal on, the kicker (THE FEATURE PRESENTATION / SERIES), the title in the serif face (no
  logo), genres, the facts and certificate, brass WATCH FILM / RESUME / PLAY S1 E3, SOURCES and SAVE (the same play,
  sources and watchlist actions); the story as a pull quote with FULL STORY ↓ (only when the text is cut off),
  DIRECTED BY (names open person pages when TMDB knows them), Before You Watch (films not watched yet), the Beyond the
  Frame entry (only with enough material), DOWN THE RABBIT HOLE →, THE EPISODES heading. Safe Story Mode hides later
  episodes' pictures and names on the Journal page (the classic TV page is unchanged). Row headings on every TV screen
  turn into brass small capitals.
- **Beyond the Frame on TV:** the phone's material and chapters (`FramePlan`), renumbered without the YouTube clips:
  "In this issue" jumps to a chapter; each story's opening line large, OK opens the whole passage in a full-screen
  reader; the money (and the year's biggest earners), people, Director's Signature, sound, the book, places, the
  timeline, quotes, the verdict, honours, After the Credits (locked until watched, then a spoiler warning, then
  REVEAL), the collection, studios and keywords (open TMDB lists), where to go next, the Rabbit Hole and the sources.
  Text and pictures without an action are reading stops (a brass line when focused, no button look) so the remote can
  scroll through. Left out on TV: Wikipedia, YouTube, Spotify, Apple Music, MusicBrainz, Open Library and maps links,
  the reading-progress line and the glow animation.
- **Rabbit Hole on TV:** the chain on the left, the doors on the right with their why. OK goes through a door (focus
  returns to the new doors), Back steps back up the chain and leaves from the first step, OPEN THE FILM / THEIR PAGE.
- **Search, Discover, Library, Watch, person, Settings:** "Find your next obsession." headings; search results as an
  editorial list in two columns with the number of matches; Discover's moods as the numbered "Tonight I want" list;
  Library and Watch under THE COLLECTION, with the cinema passport (countries, languages, decades, stamps and
  collected stamps, every line reachable by the remote) opened from Library; the person page's job kicker and
  biography pull quote with FULL STORY → (the reader); the Settings list headed PREFERENCES / Settings.
- **Shared files touched:** `UI/Theme.swift` (`isPhone` is true on tvOS, so the Journal's palette and switch apply on
  Apple TV; the iPhone and iPad are unaffected) and a new `Core/TVJournalPlan.swift` (pure, no UI).
- **To check on a real Apple TV:** every button and card reachable; the masthead fully back in view after scrolling
  down and up; Back from title pages, Beyond the Frame, the reader and the Rabbit Hole; Paper's light page with the
  system tab bar; text sizes from the sofa; the passport's grids.

## 0.12.0 (in build 29): the wrong film from a collection or a sequel a year apart

Same fix as Android after 2.13.13 (owner: "Wrong results, infact it played wrong file only"; Sorcerer's Stone, 2001, was
listed and played for Chamber of Secrets, 2002).
- **StreamMatch (films):** a different part or sequel number is another title even a year apart. When the year isn't
  written exactly, a file title lacking 2 or more (or half) of the title's distinguishing words while adding others is
  "Probably another film". Collections aren't judged this way.
- **One-tap Play, Prepare links, downloads:** a clearly wrong film is never chosen, even when it is all there is. The
  source list opens with "Every file found looks like another title…". Files that only lack the title's words can
  still be chosen when nothing else is.
- **Collection torrents:** without a file index or file name, TorBox, Real-Debrid, AllDebrid and Premiumize choose this
  film's file instead of the largest; if the pack lacks it, nothing plays.
- **Prepared links** are keyed per title and episode too (before, only by torrent and file index).
- **Only large right files:** one-tap Play starts nothing and says "Only large files found for this film (over 10 GB, 4K
  or REMUX), so nothing played. Pick one below." (StreamList.whyNothing).
- **Language chip:** a MULTI release with no language named reads "Multi audio" instead of one language guessed from a
  single flag.
- Core tests: runWrongFilmTests (the screenshot names, all Harry Potter and Lord of the Rings films against each other,
  false alarms, a collection pack).

## 0.12.0 (in build 29): themes and the dice

Android 2.13.12 and 2.13.13's themes, on iPhone and iPad. Not compiled yet (there is no Mac here) and not tried on a
phone. The logic is in Core and tested on Linux: Core tests 1384, all passing (133 new, CoreTests/ThemesTests.swift,
mirroring Android's ThemesTest, JournalFollowsThemeTest and GlowAndRatingInkTest).
- **Palettes and accents:** the same 23 palettes as Android (Obsidian, Midnight and Lumière unchanged, then AudioHub's:
  Ivory & Gold, Paper & Ink, Atelier, Studio, Violet, Aurora, Forest, Mocha, Nord, Plum, Sepia, Paper white, Blossom,
  Mint, Linen, Cloud, Apricot, Sage, Lilac, Stone & Brass), with the same names, ids and colour values; 12 come dark,
  16 light. 27 accents (the six old ones and AudioHub's 21); light palettes use each accent's deeper tone, and accents
  with no deeper tone are greyed there. Paper & Ink and Ivory & Gold keep their own accent; six light palettes bring
  theirs along. Text on the accent is the palette's own when it reads at 4.5:1, else black or white (as Android).
- **Settings → Appearance:** Theme (Light, Dark, Black, Auto, as preview tiles; Black is the dark palette on true black),
  Dark palettes and Light palettes as swatch rows (the side on screen first; the one kept for each side is ringed, a
  tick on the one showing), Accent, and the Theme dice. A tap on the dice picks a random readable palette and accent
  (never the palette on screen, never your accent), shows it at once and names it ("Plum · Emerald") with Undo for six
  seconds; a long press goes back. The old Theme picker and accent dots at the top of Settings are gone; they are in
  Appearance now.
- **A look change redraws every screen** (as before). So that Appearance doesn't fall back to the Settings list after
  each tap, the Settings page path is kept in AppModel and the page scrolls back to the part you used. This should also fix
  the Journal switch and Journal colours sending you back to the Settings list.
- **The Journal follows a theme choice:** with the Journal on, picking a theme, accent or mode, or rolling the dice,
  also switches Journal colours to "Your theme" in the same settings write. Tapping Ink, Paper or Noir goes back to them
  and keeps the theme you picked. The dice's Undo and long press bring back the Journal colours from before the roll. A
  backup restore or sync never switches them. While Ink, Paper or Noir shows, no mode, palette or accent looks chosen,
  and the caption says a pick switches the Journal. Journal colours are now four preview tiles instead of a picker.
- **Glow:** in the Journal with "Your theme" on dark pages, the cover's deep shade is mixed half and half with the same
  shade of the palette's own accent, so Forest and Violet look different under the same cover (Journal Home, title
  pages and Beyond the Frame). Ink, Paper, Noir and the classic look are unchanged.
- **Scores:** on light pages the rating numbers darken in the same hue until they read at 4.5:1 against the page with
  the cover's tint at its strongest; the badges keep their brand colours; dark pages are unchanged.
- **Settings and backups:** settings.json keeps the look on one line ("Black,Plum,Sepia") and still writes the nearest old
  `theme`; older files load as Android's fromLegacy does. Backups, setup transfer and the sync file's vault carry
  `lookMode`, `paletteDark` and `paletteLight` (Android's names) plus `theme` as the nearest old value, so a look moves
  between Android and iPhone both ways; an older backup with only `theme` keeps the other side's palette chosen here;
  unknown names from a newer version fall back without a crash.
- **Differences from Android:** iPhone colour mixes for the black palettes and the themed glow use Oklab like Android's,
  but the existing iPhone glow strengths are kept, so the glow is not pixel-identical to Android's. Apple TV has no
  Appearance screen, so it gets no new controls; it draws whatever look a sync brings, as before. The palettes' muted
  accent, error and success tones aren't ported (the iPhone draws nothing with them).

## 0.12.0 (in build 29): Moment button, swipe in the Journal, regex check, Home from the last launch

- **Covers (added after the merge):** a cover already saved on the phone (the HTTP disk cache) appears at once without the fade; a cover that keeps failing is tried 4 times while on screen, then waits until it next appears (it used to retry every 15 s for as long as it stayed on screen). Android does the same since 2.13.12.

From Dipash for Android 2.13.12 and 2.13.13. Not built, not tried on an iPhone, and the SwiftUI parts were written
without a compiler (there is no Xcode here). The pure parts are tested on Linux (Core tests 1315, all passing; 64 new).
- **Moment on the playing screen (owner: "save the moment should be on playing screen").** A labelled Moment action
  (bookmark icon) in the row under the timeline, at every control level, after Lock. One tap saves the moment (place,
  frame picture, and the subtitle lines when there are any) without pausing or opening a panel, and shows
  "Moment saved · 1:02:03 · in Library". The unlabelled bookmark in the top bar is gone, so there is one place.
  Tools → Time Machine → Save this moment stays. With no subtitle lines the moment is still saved, without words
  (`SceneText.momentWords`). With every action shown (12, Expert) each still gets about 54 pt on an iPhone SE held
  sideways (667 pt); labels can shrink to 80%. The Library's Moments line, the empty Moments page and the capsule
  editor's hint now point to Moment. Apple TV keeps Save this moment in its Tools (no new button); it shares the
  player model, so its note now reads the same.
- **Swipe in the Journal (iPhone).** A sideways swipe on a section page moves between Journal, Discover, Collection and
  Settings, and through Collection's tabs (Library, Watching, Passport, Sources), so a swipe past Collection's first or
  last tab carries on to Discover or Settings. Android's rules: 72 pt or a fling (700 pt/s the same way); only a
  clearly sideways drag (at least twice as wide as tall); not from the 24 pt edge strips; a touch that starts on
  anything that scrolls sideways (poster rows, the banner, chips) or on a control (slider, switch, text field) stays
  theirs, so a row at its end stays a row; pages opened from a section, sheets and the player don't react. A UIKit pan
  recogniser (UI/JournalSwipeView.swift) on the screen's own view; the rules are in Core/JournalSwipe.swift.
  Differences: the sections cross-fade (0.2 s) instead of sliding, and Collection's tabs change without a slide. The
  classic look's tabs are unchanged. Not yet tried with a finger: whether a vertical list moves slightly during a
  sideways swipe (the page's own scrolling is allowed alongside), and whether any page has a wide hidden scroller
  that would stop the swipe there.
- **Regex braces.** Android crashed on `\{[^}]*}` because ICU rejects a bare "}". NSRegularExpression is ICU too (it
  doesn't crash, the pattern silently matches nothing). A new Core test reads every pattern literal in the iPhone and
  Apple TV sources (NSRegularExpression, `.regularExpression`, Regex, and the app's pattern helpers; about 100
  patterns), checks the braces as ICU does, and compiles each one. None needed fixing: DialogueIndex already escapes
  its brace.
- **Home from the last launch.** Home shows the last loaded feeds at once (banner, Tonight's pick, the four Cinemeta
  rows), then replaces them as the catalogues arrive (HomeFeedCache: catalogue data only, 50 per row, in this device's
  Caches folder, so not backed up; at most 14 days old; Settings → Privacy → Clear image and page cache deletes it).
  Pull to refresh works as before. Also on Apple TV, which shares HomeModel.
- Not ported: rows appearing one by one as each catalogue arrives, and the 1.5 s limit on TMDB trending for the
  banner (the saved Home covers the wait at launch).

## 0.12.0 — Cinema Journal (iPhone; not built yet: owner: "Now these changes needs to go to iphone first", scope "Whole Journal", "iPhone only")

The whole Cinema Journal from Dipash for Android 2.13.5–2.13.11, on iPhone only. Nothing here has been tried on an
iPhone yet. It compiles: the iPhone and Apple TV apps both built for the simulator on GitHub Actions (the hand-started
"iOS compile check", run 50640884524). Not on TestFlight yet: Codemagic refused to build ("Please enable billing").
The pure parts are tested on Linux (Core tests 1251, all passing; 248 new). Nothing was tried against the live services
from the sandbox (TMDB, Wikipedia, Wikidata, Commons, MusicBrainz, Open Library, iTunes Search).
- **The switch:** Settings → Appearance → Cinema Journal design (off by default), and Journal colours: Ink (default),
  Paper (light), Noir, Your theme. Kept on this iPhone only (not in backups, setup transfer or sync). On iPad and Apple TV
  it isn't offered and a saved "on" does nothing. Off: every page is as before.
- **Four sections** instead of the five tabs: Journal · Discover · Collection · Settings, small capitals with a brass rule
  over the one you're in. Collection has Library · Watching · Passport · Sources (Watching: Continue Watching, then
  Recently Played "Finished, or stopped in the first 30 seconds"; Sources: open a video, play a link, servers, playlists).
- **Journal Home:** masthead (date, "The Daily Edition · Nº <day of year>"), the day's feature (Watch film, Save, "Read the
  full story →"), Continue your story, Your scenes (poster beside the saved frame), The curator's shelf, A world worth
  exploring, From the archive (top rated, 15+ years old), Recently released, then the remaining rows; a film isn't
  repeated. The feature's colours glow behind the page at the Journal's strength (still; no drift animation on iPhone).
- **Discover, search, title pages, person:** as Android's Journal: "Find your next obsession.", "Tonight I want" (the six
  existing moods), a mixed-size gallery; search as an editorial list; THE FEATURE PRESENTATION / SERIES, the title in
  the display face, brass WATCH FILM / RESUME S1 E2, the story as an article with a pull quote, "Show complete
  synopsis", DIRECTED BY, THE EPISODES with season words, "Discover more <genre> →"; "Show complete biography".
- **Beyond the Frame** (from a Journal title page with enough real material): Wikipedia sections as stories, Wikidata
  facts (places with Commons photos and Apple Maps links, awards, based on, composer, budget and box office in their
  own currency), TMDB stills, clips, review and crew, MusicBrainz/Cover Art Archive album with listen links (iTunes
  Search for Apple Music when there's no exact link), Open Library book. Cached a week; only ids and names are sent.
- **Phase 1:** Before You Watch (title page, films not yet watched), After the Credits (locked until watched, spoiler
  warning first), the timeline, Director's Signature, chapter numbers, the photo moment and the reading line.
- **Phase 2:** the Rabbit Hole (from the Universe row and the end of Beyond the Frame; each step says why; only Wikidata
  subjects and settings without a TMDB key); Home: anniversary special edition, Double Feature, Unexpected Pick, One
  Film Three Reasons, Somewhere on Earth; Passport collected stamps (shown in both looks). Network and battery as Android
  2.13.11: Home's blocks once a day in memory, at most 12 new passport lookups and one discover page a day, Beyond the
  Frame fetched for at most three films a day; the Rabbit Hole looks up only when you tap. Passport facts are now
  version 2 (looked up again once, refreshed every 60 days).
- **Differences from Android:** no slow drift of the glow; a person's credits are kept 14 days (the existing store);
  people search in Discover needs a TMDB key, as before. Skipped as on Android: rare-keyword ranking (common TMDB tags
  are left out instead), natural-language search, recent searches.

## 0.11.0 — Batch G (owner: "Build G")

Nothing here has been tried on an iPhone, iPad or Apple TV: the SwiftUI was written without a compiler here (checked
by the Codemagic build). The pure parts (Core/SceneText.swift, Core/WhoCards.swift, the Moment and settings JSON) are
tested on Linux (60 new checks). No new network requests: pictures are the saved frames and the addresses the app
already uses; Who's who uses the cast list Who's in this already loads.
- **Your scenes (Home, iPhone/iPad and Apple TV):** a row after Continue Watching, only when there are saved moments,
  newest first, up to 20. 16:9 card: the moment's frame picture (<id>.jpg; frames are now decoded small, off the main
  thread, like network pictures), else the title's backdrop; the name small over the bottom of the picture; below it
  the subtitle line in quotes, else the note, else the time (2 lines), and "1:42:10 · S1 E2". Tap/select plays from
  that place (the existing moment playback, now shared as PlayCoordinator.play(moment:)). Long-press (iPhone/iPad):
  Play from here, Show the scene (hidden without saved lines), Add/Edit note, Delete; on Apple TV a long select:
  Play from here, Show the scene, Delete. Show the scene lists the saved lines with times; choosing one plays from
  that line. "See all" opens every moment (iPhone/iPad: a Moments page with Library's moment cards; Apple TV: a Your
  scenes page — the TV had no moments list before). Library's moment cards also got Show the scene.
- **Moments keep the words:** `line` (the cue covering the moment, else the nearest that started in the 4 s before;
  tags and ASS overrides stripped, one line, at most 140 characters) and `scene` ([{ms, text}], cues starting 10 s
  either side, at most 12, the nearest kept) in moments.json, the same names as Android. Old files load; unknown
  fields are ignored; moments stay on the device. **Limit:** the words come only from a subtitle file the player can
  read (one added from the online subtitle search, or "Get subtitles to search"); VLC can't hand over the text of
  subtitles inside the video, so those moments have no line. An added subtitle file is now read when it is added
  (once, off the main thread), not only when Find a line opens. Subtitle timing shifts are taken into account.
- **Smaller player panels:** iPhone landscape: a strip on the right, min(380 pt, 34 % of the width); iPad: min(420 pt,
  34 %); iPhone upright: a sheet from the bottom, 45 % of the height. Dark glass (.ultraThinMaterial + 55 % black),
  full height, rounded on the inner side; the film beside it is no longer dimmed. Tapping the film closes it; swiping
  right (the sheet: down) closes it — **only by the panel's title bar or its left edge (the sheet: its grabber and
  title)**, so the sliders on the Colour and Sound pages keep working. All page content is unchanged. Apple TV: the
  strip is 30 % of the width (at least 520), translucent, rounded inner corners; Menu still goes back a page, then
  closes.
- **Who's who cards:** when a subtitle line on screen names one of the first 15 billed characters (TMDB character
  names: full name and first word ≥ 3 letters, "(voice)"/"uncredited" removed, split on " / ", generic and
  everyday-word rules as specified; whole words, case and accents ignored), a card slides in at the right, upper
  third: round 56 pt photo, the character (bold), "played by <actor>"; 4 s, then out (Reduce Motion: fades). Ring
  style: a 44 pt photo with a soft gold ring that pulses twice, 6 s; tap it for the card. Tapping the card opens Who's
  in this at that person (the person page needs TMDB). Never in the first 20 s or the last 10 %; one at a time, 40 s
  apart, a waiting card dropped once 60 s late; each person once per playback, and per title (a series by its show)
  not again within 24 h (who-shown.json, this device only). Hidden while the controls or a panel are open, while
  locked and in picture in picture (a card due then waits, as above). Runs on the player's existing tick, only on a
  new cue, and only with the setting on, a readable subtitle file, subtitles turned on and a TMDB key — without a
  key nothing shows and nothing is fetched. With a key, the cast is fetched once when subtitles are read (the same
  request Who's in this makes). Apple TV: the card/ring never takes the remote; Up and Menu work as usual.
  **Limits:** a card hidden because the controls opened while it was showing isn't shown again; the same subtitle
  limit as above (subtitles inside the video can't be read).
- **Setting "Who's who on screen":** Card (default) / Ring / Off — Settings → Player, the player's Cinema Tools
  (Viewing; Apple TV: left/right on the row) and Apple TV Settings → Playback. `whoCards` ("slide" | "ring" | "off")
  in the settings JSON (backups, setup transfer, sync), both directions.

## 0.10.0 — Batch F (owner: "Build F")

Nothing here has been tried on an iPhone, iPad or Apple TV: the SwiftUI was written without a compiler here (checked
by the Codemagic build). The pure parts (Core/Capsules.swift) are tested on Linux, including a capsules array in
Android's JSON shape. No new network requests: posters are the addresses the app already uses.
- **Memory Capsule (iPhone/iPad to make and edit):** one keepsake per title (series: the show key, e.g. tt123) —
  favourite saved moment, a line, up to 3 feelings (Moved, Thrilled, Haunted, Joyful, Thoughtful, Tense, Comforted,
  Heartbroken, Amazed, Inspired, Unsettled, Nostalgic), a 1–10 rating (clearable), a note to your future self (up to
  1,000 characters), and "Seal it" (until a year from now, or a picked date; sealed capsules show only "Sealed until
  <date>", tap → "This capsule opens on <date>.", can't be edited, can be deleted with confirmation; footnote
  "Sealing just hides it from you until the date; it isn't encrypted."). Save is enabled once one field is filled.
  Stored in Application Support/Dipash/capsules/capsules.json, the shared JSON (key, title, type, year, poster,
  createdAt, updatedAt, watchedAt, momentId, momentMs, line, lineMs, feelings, rating, note, sealedUntil; epoch ms).
- **Where:** a small "Save a memory of <Title>?" card (Save a memory / Not now) on the title page after a film, or
  the last episode of a series' latest season, finishes in the player (the app's existing finished rule). It is
  offered once per title (marked as shown when it first appears; "Not now" hides it; kept in
  capsule-prompts.json as capsulePromptsDismissed, local only). Any time: title page ⋯ → **Memory capsule** for
  titles with a capsule, finished, or with any watch history (opens the capsule if there is one, else the editor).
  **Limits:** the card shows on the title page only (not on Home when playback started from Continue Watching — it
  then shows when you open the title page in the same app session); a series' finale is decided with the episode
  list the title page loads. Marking as watched by hand doesn't offer the card.
- **Find the line (editor):** searches with the same DialogueIndex as Find a line, only when this title's lines were
  already read in the player during this app session (Find a line / Ask the Movie / a subtitle file added); the line
  and its time are filled in. Otherwise only the text field shows. Nothing is downloaded for it.
- **Favourite moment:** picked from this title's saved Moments (picture and time); none: "Save a moment while
  watching (Tools → Time Machine → Save this moment) and it will appear here."
- **Viewing:** a card with a blurred wash of the backdrop, poster, title, year, "Watched <date>" (the newest finished
  film/episode), the moment picture (tap plays from it), the line in large serif quotes with its time (tap plays a
  film from that time with one-tap; a series' line has no episode, so it opens the title page), feelings, rating,
  the note in serif italic, Edit / Delete.
- **Sync:** capsules go in backups, setup transfer, Connect sync and the sync file under "capsules" (array), both
  directions; unknown fields ignored; merged by key, the newer updatedAt winning. Deleting a capsule is not passed
  on (another device that still has it brings it back on the next sync) — the spec has no deletion marker.
- **Cinema Museum (Library → Museum segment):** "On this day" card when something was finished on this calendar day
  in an earlier year (most recent year; "A year ago today you watched X" / "3 years ago today …", "…and 2 more");
  tap → capsule, else title page. Also at the top of Home's rows (× hides it for the day), only when it exists.
  One gallery per year, newest first, "<n> films · <m> series · <h> hours" (hours from recorded lengths of finished
  items and positions of unfinished ones, by the day last watched; left out when unknown). Posters (row on iPhone,
  grid on iPad) newest finished first, a badge for titles with a capsule (a lock when sealed); tap → capsule, else
  title page. The year header opens **Your <year> in film**: favourite feelings, the 3 highest-rated capsules, first
  and last film of the year (only lines with data; sealed capsules are left out). Most-watched person: **not done**
  (no cast list per title is kept on the device; it would need network). Empty: "Your museum fills up as you finish
  films and series." Dates come from watch history's last-updated time, so a rewatch moves a title to the newer day.
- **Apple TV:** Library ends with the Museum shelf (On this day card, galleries per year with badges, year page),
  capsule viewing (sealed ones locked) with "Edit on your iPhone" and a Title page button; Home shows the On this
  day card with "Hide for today". No creating, editing or deleting on TV.

## 0.9.0 — Batch E (owner: "Build Batch E")

Nothing here has been tried on an iPhone, iPad or Apple TV, and no request has gone to Wikidata from this code: the
SwiftUI was written without a compiler here (checked by the Codemagic build), and the Wikidata parser was written
against the documented SPARQL JSON shape and tested with hand-made answers. Free sources only (TMDB with your key,
Wikidata, Wikimedia Commons, Wikipedia links); nothing about you is sent, only the ids being looked up. Wikimedia
requests (Wikidata and Commons photos) carry the agent "Dipash/0.9.0 (movie app)".
- **Connections (title page, TMDB key; under Cast):** "Also together in…" with a **Show connections** button: only
  when tapped, the TMDB credits (combined_credits) of up to 8 people — the director (creator for series), the top 6
  cast, then a writer, the composer and the cinematographer — are fetched in parallel (one request each, kept in
  memory and in Caches for 14 days). Up to 10 cards (poster, title, year, "Christopher Nolan · Michael Caine") for
  titles where at least two of them worked, most shared people first, then popularity, then votes. This title,
  talk shows, news and "Self"/"Himself"/"Herself" credits are left out. None: "No other titles where two of these
  people worked together." **From your history:** "Cillian Murphy was also in Peaky Blinders, which you finished",
  up to 5 lines, worked out on the phone from finished titles (finished films, series with a finished episode) and
  credits already fetched (no request of its own); a finished title is matched by its TMDB id when Déjà vu looked it
  up, else by name, type and year.
- **How are these two connected? (⋯ menu on the title page, TMDB key; iPhone/iPad only):** search a second title
  (Cinemeta, films and series), then the people in both with their part in each ("Michael Caine was in both",
  "Alfred in Batman Begins · Miles in Inception"). If nobody is in both: the top 8 people of each (at most 16 credit
  requests, cached as above) and up to 5 links through a third title, e.g. "Tom Hardy (Inception) and Charlize Theron
  (Mad Max: Fury Road) were both in The Italian Job", only when the credits say so. Nothing: "No direct link found
  between these two." Cost: 2 Cinemeta searches per query (after a 350 ms pause), then 1–2 TMDB requests, plus up to
  16 when there is no direct link.
- **Déjà vu (iPhone/iPad, TMDB key):** when a title is finished (player or Mark as watched), its TMDB keywords and id
  are stored once, for good (2 requests: find and keywords; Application Support/Dipash/keywords.json). Opening a
  finished title's page stores them from the page's own TMDB answer for free. The title page of a title you haven't
  finished shows **Why you might like it** under the facts — "Shares time travel and black hole with Interstellar
  and Tenet, which you finished" — only with 2+ shared keywords with one finished title, the stop list left out
  (based on novel or book, sequel, duringcreditsstinger, aftercreditsstinger, woman director, remake, biography,
  3d, anime, live action); the 2 rarest shared keywords that one finished title has both of, and up to 2 finished
  titles having both, the ones sharing most first. The page's keywords come with its existing TMDB request
  ("keywords" was already asked for films and is now asked for series too). The first time it's needed, while fewer
  than 20 finished titles have keywords, keywords for up to 20 most recently finished titles are fetched once (up to
  40 requests). **Not done:** reason lines under recommendation cards (each card would need its own keywords
  request); a recommended title shows the line on its own page instead. The Apple TV doesn't show or fetch it.
- **Behind the film (title page, no key needed):** a collapsed row; opening it makes ONE Wikidata SPARQL request by
  IMDb id (P345), kept 7 days per id (Caches). Lines only when there is data: "Based on: Dune by Frank Herbert"
  (P144 with its author P50), "Inspired by:", "Filmed in:", "Set in:", "About:" and "Original language:",
  up to 5 values each (as on Android); footer "From Wikidata" and **Read on Wikipedia** (English article,
  opens the browser). Nothing: "Nothing recorded for this title yet." Labels are English first, then a fixed list of
  other languages (the label service can't pick "the item's own language" itself); unlabelled items are left out.
- **Photos from Wikidata:** when Cast or Makers have TMDB people without a photo, ONE SPARQL request (P4985 TMDB id →
  P18 image, at most 30 ids) gives Commons photos (Special:FilePath, 300 px). Answers, including "no photo", are
  kept 30 days per person (Caches); failed requests aren't. They sort with the photos (PeopleOrder). A person page
  showing such a photo says "Photo: Wikimedia Commons" (from the cache; no request there).
- **Apple TV:** Behind the film (no Wikipedia link: tvOS has no browser), Connections "Also together in…" with Show
  connections, and the photo fallback on the title page; the photo credit on the person page. Not on TV: From your
  history, How are these two connected? (picking a second title with the remote was awkward), Déjà vu.
- Core: Core/Connections.swift, Core/DejaVu.swift, Core/Wikidata.swift; screens: UI/ConnectionsViews.swift,
  DipashTV/TVDetails.swift. 861 Core tests pass (86 new in CoreTests/BatchETests.swift).

## 0.8.0 — Batch D (owner: "Build D")

Nothing here has been tried on an iPhone, iPad or Apple TV, and Ask the Movie has never run against Apple's model:
the SwiftUI and FoundationModels code was written without a compiler here and is checked by the Codemagic build.
- **Find a line (iPhone, iPad, Apple TV; Player → Tools → Find a line):** a field; as you type (after 200 ms, from two
  letters) up to 50 subtitle lines with those words show in time order as "12:34  line", the words highlighted. Case,
  accents and punctuation don't matter; every word must be there, in any order. Lines after the current moment carry a
  small "ahead" label. Choosing one goes there (Time Machine remembers the jump) and closes the panel. Times follow
  Subtitle timing, so a shifted subtitle seeks to where its line shows. On Apple TV the field takes the TV keyboard or
  the iPhone keyboard and the lines are a focusable list.
  - **Where the lines come from:** VLC can't hand over the text of subtitles inside the video, so only a subtitle FILE
    is read: the newest one added in the player (Find online / Search subtitles online). Without one: "No subtitle file
    for this video yet" and **Get subtitles to search**, which runs the same online search as Find subtitles (add-ons,
    OpenSubtitles with your key, your subtitle language first), tries the best three and keeps the first that reads,
    for searching only: it is never turned on. Nothing found: "Couldn't find subtitles to search for this video."
    Videos without an IMDb id (links, files) get the message without the button.
  - Read once, off the main thread, when Find a line or Ask the Movie first opens; kept in memory while the player is
    open. Core/DialogueIndex.swift reads SRT, WebVTT and ASS/SSA dialogue (tags, `{\an8}`-style blocks and HTML
    entities removed, speaker dashes kept, UTF-8 / UTF-16 / Windows-1252) — there was no subtitle parser in Core before.
    Loader: UI/PlayerDialogue.swift (shared with Apple TV). iPhone page: UI/PlayerLines.swift; TV page: DipashTV/TVFindLine.swift.
- **Ask the Movie (iPhone and iPad with iOS 26 and Apple Intelligence; not on Apple TV):** Player → Tools → Ask the
  Movie, on Apple's on-device model (FoundationModels). Three quick questions ("What's happened so far?", "Who's who?",
  "Remind me what just happened") or your own ("Ask about what you've seen…"); the answer appears below when it's
  ready (not streamed, to keep to the API calls we're sure of), with Stop. Footer: "Answers come only from the dialogue
  up to now, worked out on this iPhone. It can't see the picture, so it may miss things." (says iPad on an iPad).
  - The row shows only when the model is available. Apple Intelligence off: greyed out with "Turn on Apple Intelligence
    in Settings"; model still downloading: "Apple Intelligence is still getting ready"; device not eligible or older
    iOS: no row. Code behind `#if canImport(FoundationModels)` and `if #available(iOS 26.0, *)`.
  - **Spoiler-proof by construction:** only lines that started by now (allowing for Subtitle timing) are ever put in
    the prompt. Early on, all of it goes in word for word. Later: the last ~3,500 characters word for word and the
    earlier dialogue in ~5,000-character parts (cut between lines), each summarised once by the model ("Summarise this
    film dialogue in 3–5 sentences…") and kept in memory per video and part while the player is open, so later
    questions only summarise new parts. If the summaries don't fit (about 4,096 tokens in all, counted at 3.5
    characters a token, 450 kept for the answer) the oldest are merged with another summary pass; if the model still
    says it's too long, it tries once more with half as much. A part the model's safety rules refuse to summarise is
    left out. Instructions: answer only from the dialogue, "The dialogue so far doesn't say." when it doesn't, never
    guess about later events, under ~120 words, names as written. Same lines as Find a line (same "Get subtitles to
    search"). Core: `AskContext` (Core/DialogueIndex.swift); model calls: `AskMovieModel` (UI/PlayerLines.swift).
  - Battery and privacy: the model runs only while answering a question you asked; leaving the page stops it. Nothing
    runs in the background and nothing leaves the device. Summaries aren't saved to disk (unlike Android's cache).
  - Unknowns: real answer quality, how long summarising a whole film takes on a device, and whether 3.5 characters a
    token holds for subtitle text.
- **Already in this version (committed earlier):** cast and crew rows put people without photos last, and only the
  Director job leads the crew row (Core/PeopleOrder.swift); trailers are only the studio's own TMDB official videos.
- 775 Core tests pass (50 new in CoreTests/DialogueTests.swift).

## 0.7.9 — Apple TV catch-up (owner: "Build remaining TV work")

Nothing here has been tried on an Apple TV; it compiles on Codemagic (`tvos-check`).
- **Cinema Tools in the TV player (Tools, next to Audio and Subtitles):** speed (left/right in 0.05 steps, presets, your own speeds), picture modes (Fit, Fill, Zoom, Stretch, 16:9, 4:3, Original; these did nothing on TV before because the view size wasn't passed in, now fixed), sound (Dialogue Focus, equaliser, bass, loudness boost, audio delay), colour, subtitle size and timing (with sync by ear), A-B repeat, sleep timer, Time Machine and bookmarks, chapters. Values change with left/right on the remote; a click puts them back to normal. Menu goes back a page, then closes. Left out: touch-only tools (pinch, pan, brightness, Frame Explorer, share frame), Who's in this, Playback info, Cast, and the subtitle look options that reopen the video.
- **Subtitle search on TV:** Subtitles → Search subtitles online, same search and languages as iPhone (`SubtitleFetch`, Core/RemoteTools.swift).
- **Watch tab:** Jellyfin and Emby (sign in or Jellyfin Quick Connect), Plex (code at plex.tv/link), WebDAV, IPTV playlists with groups, search and the TV guide, Play a link, Continue Watching and Recently Played. Plays through the same path as iPhone, with the server's headers and resume point. Files that were on the phone are hidden (tvOS has no Files app).
- **Discover tab:** Popular, Top rated, New this year, genres, your add-ons' lists, moods, decades; with a TMDB key also streaming services by region and languages. Grids load more as you reach the end.
- **Person pages:** from Cast and "Made by" on a title page (TMDB key): photo, facts, biography, Known for and filmography by department. Title pages also gain Recommendations and More like this.
- **Accounts on the TV:** TorBox, Real-Debrid (key or device code), AllDebrid (key or PIN), Premiumize and TMDB, typed with the TV keyboard or the iPhone keyboard; saved in the Keychain, never shown. "Use for torrents" when two or more are connected.
- Repeated requests happen only while a sign-in code is on screen; they stop when the page closes.
- **Still not on Apple TV:** downloads (tvOS can delete app storage at any time), picture in picture, top-shelf Continue Watching (needs an App Group set up in the Apple Developer account first).
- 721 Core tests pass.

## 0.7.8 — Start labels and staggered warnings (iPhone, iPad, Apple TV; Android 2.4.2 the same)

- **Rating warnings come in one after another:** at the start of a video the rating and its board appear first, then each warning line fades and slides up 180 ms after the one above (three warnings take about half a second), then "Warnings from …". With Reduce Motion on, they appear together. One-off animations only. Core: `Stagger`; view modifier `staggerIn` (UI/StartLabel.swift).
- **Small lines at the lower centre while a video starts, each a real state, never a timer (Core/StartSteps.swift):**
  - "Hunting for sources…": one-tap Play is asking the add-ons (PlayCoordinator.finding). Shown at the lower centre of the app, since the player opens only once a stream is chosen. The slow-case bar (torrent downloading, fresh link) is unchanged.
  - "Got one · warming it up": the player is open and VLC is opening the stream.
  - "Here we go · rolling the movie" / "· starting the episode" / "Here we go" (other videos): VLC has opened it and knows its tracks, but there's no picture yet.
  - Gone with the first picture (or once time moves, for audio), and on a failure. A fast start can skip straight past a step.
  - Cost: none worth counting. The player's existing twice-a-second check sets the step and stops checking once the picture is up; no new timers or network calls.
- 682 Core tests pass. Not yet seen on a device.

## 0.7.7 — Batch B

- **Picture colour (Tools → Colour):** brightness, contrast and saturation, −50 to +50, the same setting as Android (kept for every video, on this device). VLC's adjust filter runs only while colour is on and changed: it processes every frame again, so it costs battery, and it's off by default.
- **Subtitle look in the player (Tools → Subtitles → Look):** size changes at once (VLC 4's live text scale). Colour, box, edge, position and bold can only be set when VLC opens a video (VLCKit 4 has no live text-renderer controls), so they're saved and "Apply now" reopens the same link at the same moment (about a second); otherwise they apply from the next video.
- 668 Core tests pass. None of Batch B has been tried on a device.
- **Chromecast (Google Cast), iPhone and iPad; same as Android's Phase 17:** Player → Tools → Cast to a TV lists the Chromecasts on this Wi-Fi. Choosing one sends the video there from the current place, using Google's Default Media Receiver (no Dipash receiver app, no account). The player then closes and a bar above the tabs shows what's playing and where, with play/pause and stop; tapping it opens full controls (timeline, back/forward by the seek step, stop). Progress is saved every 15 s, so Continue Watching is right afterwards. Only plain web links can be cast: a stream that needs a login header, a file on the phone or a downloaded video is refused with the reason ("This stream needs a login the Chromecast can't send", "Files on this phone can't be cast"). Subtitles aren't sent. Not on Apple TV.
  - Pod `google-cast-sdk` `~> 4.8.0`, iPhone/iPad target only; code behind `#if canImport(GoogleCast)` (UI/CastManager.swift, UI/CastViews.swift); rules in Core/CastRules.swift (tested). Info.plist adds `_googlecast._tcp` and `_CC1AD845._googlecast._tcp` to Bonjour services, and the local-network message mentions casting.
  - Cost (speed, battery): the Cast library makes the app bigger (several MB) and is loaded with the app, but it is only started the first time the Cast sheet opens, and it looks for devices only while that sheet is open. While casting, progress is saved every 15 s and the position is read once a second only while the full controls are on screen.
  - Not yet tried with a real Chromecast; the Cast API calls were written without a compiler and are checked by the Codemagic build.
- **Timeline preview pictures (iPhone and iPad):** while the timeline is dragged, the card above it (time and chapter, already there) also shows the picture for that moment when the video comes from your own Jellyfin server with trickplay pictures (Jellyfin 10.9+) or a Plex server with timeline pictures (BIF), as on Android. Nothing is generated on the phone and there's no second decoder: the server's pictures are fetched only while dragging, only the newest moment is fetched (moments passed over while one loads are skipped), and up to four Jellyfin sheets are kept while the player is open (the Plex file is downloaded once, the first time the timeline is dragged). Add-on and debrid streams show the time and chapter only, as on Android. The last Jellyfin sheet is often shorter; tiles use the server's own picture size, so it isn't stretched. Core: `Trickplay`, `MarkerParsing.jellyfinTrickplay/bifIndex/bifRange`, `ThumbnailSpec` (Core/MediaServers.swift); loader `TimelinePictures` (UI/PlayerModel.swift). 18 new Core checks. Not tried against a real Jellyfin or Plex server yet.

## 0.7.6 — Batch A

- **Content advice at the start of a video (iPhone, iPad and Apple TV; Android 2.4.1 the same):** under the age rating, one line per warning from the rating board, e.g. "**Violence** · Strong", "**Language**", with a white bar on the left and the board's name next to the rating ("UA 16+ · CBFC"). A level appears only when the board's own words carry one (mild, moderate, strong, intense, very strong, graphic, extreme); none is made up. When the rating's own board gave no warnings and another country's are shown, a small line says "Warnings from BBFC". Free data only (TMDB passes on each board's descriptors); no new network calls. Core/ContentAdvice.swift, same rules as Android's ContentAdvice.kt.
- **Streams looked up as soon as a title page opens:** already in the app (DetailsView → PlayCoordinator.prefetch); the checklist said otherwise and is corrected.
- 630 Core tests pass. Not yet seen on a device.
- **Dolby Vision labels, streaming services by region in Discover, gesture on/off settings:** checked against Android and already in the iPhone app (built in earlier versions); ios/PARITY.md was out of date and is corrected. DV: "DV P7", "Plays as HDR10", "DV only · colours may be off" (Core/StreamInfo.swift). Discover: TMDB watch providers for the chosen country, with a TMDB key only (Core/Browse.swift, UI/DiscoverView.swift). Gestures: double-tap, swipe seek, hold 2×, brightness/volume, pinch, two- and three-finger taps, swipe-down action (UI/PlayerSettingsViews.swift). Gesture switches stay on each device, as on Android (neither app carries them in setup transfer or backups).
- Also found already done while checking: New this year, region picker, service/channels/large-size/low-quality badges, Blocked-on-Real-Debrid "Try anyway", VP9/FLAC/Opus, screen lock. Swipe down offers Hide or Close (Android's rotation-lock/PiP choices aren't on iOS).
- Test added: gesture switches saved and loaded, region carried in setup transfer .

## Apple TV, first version (0.7.5, target DipashTV)

The owner asked for it ("Build both"). Compiles for tvOS 17 on Codemagic (workflow `tvos-check`); sent to TestFlight with `tvos-testflight`. Nothing here has been tried on an Apple TV yet.
- **One app on the App Store:** same bundle id (com.dipash.app) as iPhone and iPad (universal purchase). The Apple TV platform has to be added to the app in App Store Connect before TestFlight accepts a build.
- **Shared with iPhone:** all of Core, plus AppModel, HomeModel, PlayFlow (one-tap Play, binge match, start watchdog), PlayerModel and VLCController (VLCKit 4 is one framework for iOS and tvOS), ConnectService, Theme. iPhone-only parts (brightness, pinch zoom, the touch gesture layer, haptics, long-press menus, swipe-back) are behind `#if os(iOS)`; nothing on iPhone changed.
- **TV screens (DipashTV/):** tabs along the top: Home (hero, Continue Watching, Up Next, Cinemeta and add-on rows), Search (TV keyboard, dictation or the iPhone keyboard), Library (Continue Watching, Watchlist, Favourites), Settings. Title page with Play/Resume, Sources and Watchlist; seasons and episodes for series. The source list plays a chosen source (debrid torrents resolved as usual).
- **Player for the Siri Remote:** click or play/pause pauses; left/right seeks, and keeps pressing goes faster (10 s, then 30 s, then 1 min: `RemoteScrub`, tested in Core); up/down shows the controls; Menu closes a panel, then the controls, then the player. Controls: play/pause, back/forward, Audio, Subtitles (with earlier/later timing), Next episode. Skip intro/credits and the next-episode countdown take focus when they appear, so one click does them. Age rating shows top-left as the video starts.
- **Setting up:** Settings → Set up from your phone: the TV shows a code, the phone (Settings → Sync & backup → Send my setup) types it and sends add-ons, accounts, settings, library and history over the local network, encrypted. Add-ons can also be added by address. Dipash Connect on the TV lets a paired phone be the remote and move what it's playing to the TV.
- **Not on Apple TV in this first version:** most of these arrived in 0.7.9 (see above).
- **Icon:** layered Apple TV icon and top-shelf images made from the iPhone icon (gold D on the dark background).

## 0.7.0 — real Picture in Picture (VLCKit 4) and fixes from device testing

Merged from the PiP test branch (`ios-pip-test`, test builds 0.6.90 and 0.6.91).

Tested on a device by the owner:
- **Picture in Picture works** (0.6.91 on iPad): VLC's own PiP for every file VLC plays, MKV included, not only the links Apple's player can open. Once the first frame is on screen, the PiP button starts it (tap again to bring it back); before that, the Apple player's PiP is offered for links it can open. Leaving the app while a video plays moves it into PiP by itself. PiP has play/pause, ±skip and a timeline.
  - 0.6.90 showed no PiP: VLC was given the SwiftUI-hosted view itself as its drawable and never set PiP up. 0.6.91 gives VLC a plain object that puts VLC's video view into the player's view (the shape VLCKit's PiP example and VLC for iOS use), and PiP appeared.
  - 0.6.91's test-only PiP report and VLC log capture are taken out again in 0.7.0.

Player library: MobileVLCKit 3.6 → VLCKit 4.0.0a26 (Podfile `pod 'VLCKit', '4.0.0a26'`, `import VLCKit`). VLCKit 4 is pre-release (alpha): check playback, subtitles and sound in everyday use.
- Player code ported to VLCKit 4: tracks are VLC 4 track objects (picked by position in the list, language added to the name when VLC's name doesn't say it), the equaliser is VLC 4's equaliser object, Fill uses VLC 4's "fit the larger side" instead of a crop string, Playback info reads the selected tracks and VLC 4's statistics, and the end of a file is detected from VLC 4's Stopped state (VLC 4 has no Ended state). Subtitle size moved from the removed relative font size to VLC 4's subtitle text scale (same four sizes).
- Nothing user-visible is removed. Frame capture is skipped when there is no picture (VLCKit 4 would otherwise crash). Core (the Linux-tested logic) is unchanged by the player move.

Fixes from the owner's screenshots (built in 0.6.91; whether each one looks right on the device hasn't been confirmed yet):
- Encrypted DNS (owner saw "OpenDNS couldn't be reached" and ~30 s stream starts): before, encrypted DNS was switched on first and then checked, so for up to ~14 s every add-on, debrid and artwork lookup waited on a resolver that wasn't answering. Now the phone's own DNS stays on while the resolver is asked a real DNS question, and encrypted DNS is switched on only once it answers. The check runs again when the network changes.
- Title logo: the text name (the logo's stand-in while it loads) stayed under the see-through logo; it now goes away once the logo has loaded (title page and Home banner).
- Person page: filmography years wrapped ("202" / "6"); the year column is now one line, sized to "2026"/"Soon" at the current text size, so rows line up.
- Title and person pages: no dark band at the top (see-through top bar, iOS 26 edge blur off); the title page backdrop reaches up under the status bar and back button.
- iPad landscape: title and person pages kept the portrait width after rotating (centred column, dark sides); their width is now measured and follows rotation.

Added in 0.7.0 after the merge (owner asked for items 2, 5 and 6 of the pending list; nothing below has been tested on a device):
- **Offline downloads (iOS only for now; Android not started).**
  - Start one with the ↓ button on a title page (the film, or the next episode), "Download" in an episode's long-press menu, or long-press a source in the source list → Download (that exact source).
  - Only debrid sources: torrents through TorBox / Real-Debrid / AllDebrid / Premiumize, or an add-on's debrid link. Other add-on links are refused with the reason. The ↓ button picks the stream one-tap would pick among those (same size limit and order); when none fits, the source list opens.
  - iOS background download (URLSession background session): keeps going with the app closed; two at a time, the rest wait. Pause keeps what has arrived; carry on resumes from there. A link that expires (401/403/404/410/451) gets one fresh link automatically (the torrent is resolved again, or the add-on's address asked again).
  - Library → Downloads: progress, pause / carry on / try again, delete (with confirmation), space used. Tap a finished one to play it.
  - Play on a downloaded film or episode plays the file on the device at once, with no internet, resuming from your place; "All sources" still streams.
  - Settings → Play: "Download on Wi-Fi only" (on by default) and space used. Files live in Application Support/Dipash/Downloads, left out of iCloud backups.
  - Not done: Android; download quality choice beyond the one-tap rules; a cap on total space; auto-delete after watching.
- **Encrypted DNS fallback:** if the chosen service doesn't answer, Cloudflare, Google and OpenDNS are tried in turn (all encrypted) before the phone's own DNS. Settings → Network shows which one is in use now and says when it switched. The default stays OpenDNS.
- **Start-time breakdown:** Playback info has a new Start section: time to find a stream, to get the link from the debrid service, and for the player to show a moving picture, plus the total; when a start takes over 5 s it names the slowest step (and the slowest add-on); each add-on's answer time is listed. Measured on the device for each start; nothing is sent anywhere.

- Fix after the 0.7.0 device test: the loading circle blinked all the time during normal playback. VLC 4 moves its clock about once a second and the player checks twice a second, so every other check looked like a stall. Buffering now means the clock has been stuck for over 1.5 s (reset while paused). Built in 0.7.1.

- Fix after the 0.7.0 device test: the dark strip above title pages was still there. The earlier fix measured the top gap from inside a view that ignores the top area, so it read zero and changed nothing. Title and person pages now have no system top bar at all: a round back button floats over the picture (swipe-from-the-edge back still works), and the status bar height is measured outside the scroll view, the way Home's banner does it. Built in 0.7.1.

- Fix after the 0.7.0 device test: in iPad landscape the title page still had dark strips at both sides (Home didn't). The page kept a width measured earlier (the portrait width, 768 pt). Title and person pages now read the width straight from the screen on every layout, the way Home does, with nothing stored. Built in 0.7.1.

- Home on iPad: the DIPASH mark now sits on the same row as the top tab bar (Home / Discover / Watch / Library / Settings), centred in the band below the status bar, instead of just under it. On iPhone (tabs at the bottom) it stays just under the status bar. Built in 0.7.1.

- Home banner redesign (owner: the title and text covered the whole picture). On iPad the logo, the year/genre line, two lines of the story and the buttons now sit at the lower left on a soft shade, at most 440 pt wide, so the picture stays open; the logo is left-aligned and a bit larger with a light shadow. On iPhone the layout stays centred, with a smaller logo (240 × 72). Watch now no longer gets the system's dark halo behind it. Some backgrounds come with the film's title already printed on them (from metahub); those can still show their own text behind the logo. Built in 0.7.1.
- Home on iPad: the dark band under the tab bar. Its colour changed with each picture, so it was the background showing through: the slide strip (a page TabView) kept its pictures below the top safe area. The banner now slides in a paging scroll view, which does run under the tab bar and status bar. iOS 26's top scroll-edge shade is also turned off on Home. Built in 0.7.1.
- Title page: the gold "Scene after the credits" badge is gone (owner); the synopsis follows the buttons directly. The player still offers its small "stay for the scene" note when the credits start. Built in 0.7.1.

- After 0.7.1 (owner: "colours too dull", with another app's title page as the example). Home and title pages now sit on a coloured wash taken from the cover: the picture's upper colour at the top easing into its lower colour further down, with a soft brighter glow where the picture fades in. Colourful pixels count more than grey ones, so the wash takes the picture's real colour. The colours are deep (white text stays easy to read) and change with the cover over about a second. The shades under the banner text are now black, so they blend into the wash instead of greying it. Title pages take the colour from the background picture (it was the poster) and the picture is a little taller (480 pt on phones, 540 on iPad). Light theme keeps two pale pools of colour. Built in 0.7.2.

- Title page restyled after the owner's example app: the logo (larger, with a soft shadow) and the genres sit over the bottom of the picture; a wide white Play button with a ⋯ menu (all sources, favourite, mark watched, trailer); a row of labelled round buttons (My List, Download, Sources, Trailer, Favourite); then bold facts (year, length, seasons, age rating), the scores, the director and the story cut to three lines with Show more. Once the picture scrolls away a slim bar shows the logo in the middle and My List on the right, over a blurred band in the page's colour. Home's Watch now is white to match. The colour wash is a little brighter. Built in 0.7.2.

- Backups (sync file, setup from another device) now carry the one-tap order and its rules under Android's names (oneTapOrder, oneTapRemux, oneTap4K, oneTapWebOnRd), both ways; unknown steps are dropped and a backup without them leaves the order alone. Built in 0.7.2.

- Home banner kept simple, as on Android (owner): logo, one line of facts and the buttons, centred on iPad too; no story text on the cover. Built in 0.7.3.

- Faster start (owner, after another app's "Prepare links"): **Prepare links**, always on with no setting (owner's choice): while a title's page is open Dipash asks the debrid service for the playable link of the top two ready-to-play choices, in Play's own order, so Play starts with no Link wait. Only torrents the service already has are prepared (an uncached one would start a download on the service); this can add them to the TorBox/Real-Debrid account before Play is tapped; nothing is downloaded to the phone. Prepared links are used for 20 minutes; a refused one gets a fresh link through the player's relink. Also: Play settles on the best stream 1.5 s after the tap instead of 2.5 s when the first choice isn't in, and the player starts after 1 s of buffered video instead of 1.5 s (large buffer unchanged). Built in 0.7.3.

- Long-press menu on every cover (owner: "long pressing covers does nothing"): Play (films), Add to / Remove from My List, favourites, Mark as watched (films) and Share (IMDb or TMDB link). Titles from TMDB lists are looked up to their IMDb id first, so the title page shows the same state. Library's covers use the same menu (it includes the removal they had). Built in 0.7.4.

- Trailers & teasers on title pages (owner): every YouTube trailer and teaser TMDB lists (English, Hindi or no language), trailers first, official first, newest first, at most 20, as 16:9 pictures with a play mark and a TRAILER/TEASER tag; a tap opens YouTube. Needs the TMDB key. Parsing tested on Linux (547 Core tests pass). Built in 0.7.4.

- Faces no longer cut in cast and crew photos and on the person page (owner): the crop keeps the top of the tall TMDB portrait in view instead of the middle. Cast and crew photos are larger (88 pt) with no box around each person (owner). Built in 0.7.4.

- People without a photo (owner: "these missed covers look bad"): cast and crew with a photo come first (directors stay first); the rest show their initials on a soft colour picked from the name instead of a flat dark circle. Built in 0.7.5.

- Faster start on iPad with add-on links (owner: "Streams 0 s · Video 11.5 s" with a Comet | TB link). Debrid add-ons hand out a link to their own server, which asks the debrid service and forwards to the file; VLC asks for the file several times while opening it (start, end, start again) and went through that forwarding each time. Dipash now follows the link once (asking for one byte and reading only the headers) and gives VLC the file's own address: ahead of time for one-tap Play's top two ready-to-play choices while the title page is open (Prepare links, kept 20 minutes), otherwise right after the tap (shown as "Link" in Playback info → Time to start). A refused address is followed again on the retry. The add-on's request headers now go to the player for these links too. Also: one-tap settles on the best stream 1.5 s after the tap even if the cache check hasn't answered (it could wait 3 s; Android waits 1.5 s). Built in 0.7.5; not measured on a device.

- Streams for another title (owner: "Werewolf by Night" and a 1977 Hulk TV film listed for The Incredible Hulk, 2008; add-ons match torrents by name and sometimes accept a loose match). A stream is treated as probably another title when its file name or description names a different IMDb id, or (with a file name to judge by) for films names a year more than one off (years in the title itself don't count), or has none of the title's words. One-tap Play, Prepare links, the expired-link retry and Download never pick these, unless every stream looks like that (e.g. files under another name); the source list puts them last with "Probably another title · reason". Tested with the owner's examples and false-alarm cases (1917, Blade Runner 2049, accents, series, no file name, non-Latin titles). 559 Core tests pass. Built in 0.7.5.

- Start watchdog (owner: "build on those two"). When one-tap Play picked the stream and no picture has appeared after 20 s (no panel open, not in Apple's player), the player closes and the next best source plays by itself, once, opening with "Comet took over 20 s to start · playing …". The slow source is set aside for that video. A hand-picked stream is never switched; with nothing else, the list opens and says why. 20 s rather than Android's 15 s because VLC opens files more slowly. Built in 0.7.5.

- Binge match: the next episode prefers the same release as the one before (same release group from the file name, same quality), so audio, subtitles and picture stay the same. Only a tie-break after ready-now, language, the one-tap order and its rules. Remembered per show while the app runs; used by one-tap Play, Prepare links and the retries. Built in 0.7.5.

- Start-time memory: Playback info → Start shows "Usually starts" per add-on (link + video, the middle of the last 8 starts on this device), quickest first. Kept on the device only. 580 Core tests pass. Built in 0.7.5.

- When it ends, and a clock (owner): a tap on the time right of the timeline moves from time left to the total length to "Ends 23:42" (allowing for speed, 12/24-hour as the device), kept for every video. A clock at the top of the player, off by default (Tools → Controls, or Settings → Player). Built in 0.7.5.

- Subtitle menu shows your languages (owner): only subtitles in the subtitle, audio and fallback languages, plus tracks that name no language and the one in use; the rest under "Other languages · N more". 592 Core tests pass. Built in 0.7.5.

- One-tap add-on install links (owner, after Nuvio's "Install to Nuvio"): an add-on page's Install button (stremio:// links) or a dipash://install?url=… link opens Dipash with an "Add this add-on?" sheet: name, version, what it offers and the site it talks to. Added only on Add; an installed one offers Update. If the Stremio app is also on the device, iOS may open that instead (iOS picks one app per link type). 603 Core tests pass. Built in 0.7.5.

- Subtitle auto-sync is Android only for now: it listens to the sound the player decodes, and VLC on iOS doesn't hand that sound to the app. Doing it on iOS means taking over VLC's sound output, a bigger and riskier change. Sync by ear and manual timing remain.

Core: 545 Linux tests pass (28 new for downloads, start timing and the DNS order). The screens and the download transfer are only checked by the Codemagic build.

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
