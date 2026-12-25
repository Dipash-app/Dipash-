# Dipash iOS vs Android: parity checklist

Checked on 6 December 2026 against iOS 0.5.0 and the current Android app. This comes from reading the code of both apps; nothing was run on an iPhone.

The theme, accent and rating-badge rows were updated after 0.12.0 (themes and the dice); the totals below are still from 6 December.

**Status key:** Done = works the same · Partly = exists but differs · Missing = not on iOS · Not possible = blocked by iOS or the player library.

| Area | Done | Partly | Missing | Not possible |
|---|---|---|---|---|
| Home, title pages, people, library | 40 | 53 | 55 | 2 |
| Player and playback | 23 | 28 | 44 | 1 |
| Discover, Watch, sources and services | 28 | 31 | 48 | 0 |
| Settings, sync, devices and accounts | 42 | 25 | 23 | 1 |
| **Total (444 features)** | **133** | **137** | **170** | **4** |

## Bugs found on iOS (fix first)

1. **Cast photos don't show.** The cast card turns any failed image load into a blank and never retries; the page redraws several times while loading, which cancels the loads. Android retries.
2. **Slow stream start on iPhone.** iOS looks up streams only when you tap Play (Android starts when the title page opens). It also waits 3.5 s after the first add-on answers, holds other answers while the cache check runs, and the player buffers 3 s (10 s on "Large") before the first frame. Android starts after 1 s.
3. **Add-on request headers are dropped**, so links that need them fail.
4. **Backups made on iOS can't be restored on Android.** They also include add-on links, which can contain keys. Restoring one replaces everything instead of merging.
5. **The key vault turns Android's "Cream" subtitle colour into another colour** and sends that back to Android.
6. **Encrypted DNS has no fallback**, and home-network server names don't resolve with it on.
7. **Trakt shows "Signed in" after it has actually signed out** (a failed token refresh).
8. **Discover grid can go empty** if you change a filter while a page is loading.
9. **Debrid account page shows "Checking…" forever** when the lookup fails.
10. **Add-ons turned off on Android are hidden on iOS** and can't be turned back on.
11. **Add-on URLs with `?…` in them break** when installed.
12. **One-tap drops slow add-ons** 3.5 s after the first answer (Android waits up to 25 s).
13. **Library hint says "Tap the bookmark"**, but the button is now +.
14. Smaller: Safe Story Mode blurs spoiler pictures instead of hiding them; deleting a Moment has no confirmation; title and person pages have no Try again button; birth dates aren't formatted; the remote ignores your seek-step setting.

Also seen on Android: every restore or key-vault apply resets the subtitle font, box, height, weight and spacing.

## Your reports, confirmed in the code

- Coloured IMDb/TMDB badges: iOS draws grey boxes, and only when there's an MDBList key. Android uses each site's colours and shows IMDb and TMDB without a key.
- Details button on Home: Android uses an icon-only ⓘ.
- Continue watching: Android uses portrait posters with an "S1 E2" tag.
- "Finding the best file" screen: iOS shows a full-screen card; Android shows only a spinner on Play.
- Source name in the player: shown on the same line as the episode text. To be removed.
- Real Picture in Picture: the current iOS player library (MobileVLCKit 3.6) can't do it. It needs the newer VLCKit 4, which is still pre-release, plus an audio setting iOS doesn't have yet.
- One-tap order: Android has no setting for it either; the order is fixed in code. A settings page would be new on both apps.

## Biggest missing groups

- **Player:** nearly all gestures (swipe to seek, hold for 2×, brightness/volume swipes, pinch zoom, screen lock), subtitle timing, picture modes, fine speed and remembered speed, Time Machine, A-B repeat, Frame Explorer, playback stats, "Who's in this", the age rating plate, lock-screen and Bluetooth controls, Google Cast.
- **Home:** Continue Series, Tonight's pick, "Because you watched", "Picked for you", New This Year, add-on catalog rows, series and trending in the banner, loading placeholders.
- **Title page:** trailer, Universe Navigator and collection row, season info, TMDB episode details, the "Starting…" spinner on Play.
- **Discover:** streaming services by region, moods, decades, languages, "Best of".
- **Watch:** your own sources (M3U/IPTV with TV guide, Jellyfin, Emby, Plex, WebDAV, SMB) and playlists. All missing on iOS.
- **Sources list:** filter chips by add-on, coloured quality badges, refresh, the "needs a debrid account" banner.
- **Settings:** theme and accent colour, "Use for torrents", equaliser presets and bass, player gesture settings, Invisible Assistant, Real-Debrid sign-in with a code.
- **Whole features:** Cinema passport, light and other themes, bundled fonts, haptics.

---

## Home, title pages, people, library

Android paths are relative to `android/app/src/main/java/com/dipash/app/`. iOS paths are relative to `ios/Dipash/`.
Status key: **Done** means the iOS version matches closely enough. **Partly** means it exists but differs (the Notes say how). **Missing** means there is no iOS code for it. **N/A** means it is not possible or not meaningful on iOS (the Notes say why). **iOS extra** marks things only iOS has; they are listed for context and not counted.

### The four user reports

| Report | Confirmed? | Explanation |
|---|---|---|
| Cast photos don't show on iOS | **Yes. Likely bug** | The data path is right: `Core/Tmdb.swift:164` builds `w185` profile URLs, the same as Android `core/data/metadata/Tmdb.kt:435`. The failure is in the image view. `UI/Theme.swift:70-73` (`PersonCard`) uses a bare `AsyncImage` that turns *any* non-success phase, including `.failure`, into `Color.clear`, and never retries. SwiftUI's `AsyncImage` inside a `LazyHStack`/`ScrollView` is known to cancel its load (NSURLErrorCancelled → `.failure`) when the parent body re-renders mid-load. `DetailsView.loadPeople()` (`UI/DetailsView.swift:243-249`) sets six `@State` values one after another (cast, directors, ageRating, creditScenes, recommendations, similar), and `loadScores`/`load` land at about the same time. So the new cards' image loads get cancelled, and only the initials are left. Posters survive the same cancellation because `Artwork` (`UI/Theme.swift:30-54`) falls back to a second `AsyncImage` (`alt`); `PersonCard` has no second chance. Second cause: `loadPeople` swallows every TMDB error with `try?` (`DetailsView.swift:243`), so any failure leaves Cinemeta names with no photos and no message. Android uses Coil through `Artwork` (`core/design/components/Artwork.kt`), which retries with backoff for as long as the image is on screen. Fix: give `PersonCard` the same retry/fallback as `Artwork` or use a caching loader (Nuke `LazyImage`, Kingfisher), and set the TMDB state in one assignment. |
| IMDb/TMDB badges coloured on Android, not on iOS | **Yes. iOS built them plain** | Android `feature/details/Details.kt` `RatingBadges` + `ratingStyle()` draws each site in its own colours: IMDb yellow `#F5C518` chip with black text; TMDB navy `#0D253F` with cyan `#01B4E4`; RT Fresh/Rotten `#FA320A`; Audience `#FFB400`; Metacritic green/yellow/red by score; Letterboxd; Trakt red; MAL blue. Without MDBList it still shows IMDb + TMDB badges from Cinemeta/TMDB. iOS `UI/DetailsView.swift:260-276` draws every score as a grey outlined box (`Theme.text` value over a `Theme.secondary` short name), with no colours. They appear only with an MDBList key (`DetailsView.swift:26,253-255`). Without one, iOS shows only "★ 7.8" in the meta line (`DetailsView.swift:90`). |
| Home hero Details button is icon-only "i" on Android | **Yes** | Android `feature/home/HomeScreen.kt:344-349`: `RoundIcon(Icons.Outlined.Info, "Details")`, a 48 dp translucent circle placed *after* the + button. iOS `UI/HomeView.swift:135-138`: a capsule with the text "Details" and an `info.circle` icon, placed *between* Play and +. |
| Continue Watching uses portrait posters on Android, landscape on iOS | **Yes** | Android `ContinueCard` → `ProgressPosterCard` (`core/design/components/Playback.kt`): a 2:3 poster at the same 120 dp width as the other rows, with an "S1 E2" corner tag, a progress line over a dark gradient, and "1h 28m left" under the name. The poster comes from title metadata (`HomeViewModel` `posters`). iOS `UI/HomeView.swift:174-180`: a 240×135 landscape `background` image with a 3 pt gold bar along the bottom edge and no corner tag. Its text reads "N min left", without hours. |

### Home (Android `feature/home/HomeScreen.kt`, `HomeViewModel.kt`; iOS `UI/HomeView.swift`)

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Hero carousel (swipeable pager) | `HomeScreen.kt` `Hero` / `HorizontalPager` | Done | iOS uses a `TabView` page style (`HomeView.swift:88-104`). |
| Which titles the hero shows | `HomeViewModel.featured` + `HeroPicker`: 7 titles, 2 of them series, from TMDB trending (with a key) + popular + new; only titles with wide artwork; finished films left out; a new set each day and a new order each launch | Partly | iOS shows the first 8 Cinemeta popular **films** (`HomeView.swift:18`). No series, no TMDB trending, no daily mix, finished films not left out. |
| Hero auto-advance | Every 8 s; stops while dragging or while TV focus is on the hero | Done | iOS slides every 7 s and stops during playback or in the background. iOS adds a Settings toggle (`carouselAutoSlide`). |
| Hero page indicator | Custom dots; the active one grows to a 16 dp pill in the accent colour (animated) | Partly | iOS uses the system white page dots (`HomeView.swift:93-94`). |
| Brand mark on hero | "DIPASH", small, 4 sp letter-spacing, white 85 % (`HomeScreen.kt:266-271`) | Partly | iOS shows "Dipash" in a 28 pt gold serif with a shadow (`HomeView.swift:21-23`). |
| Hero artwork fades into the page | `fadeOutBottom(0.45)` + top scrim + fade into the glow colour | Done | iOS uses a gradient to the background colour (`HomeView.swift:116`). |
| Hero height by width | Phone 1.28×width (440–600 dp); wide 0.5×width (380–560) | Partly | iOS uses a fixed 540 (phone) / 600 (iPad). |
| Hero logo, or the name if there is no logo | `HeroLogo` (shows the name until the logo loads; skips images under 4 px) | Done | `HomeView.swift:118-125`. |
| Logo contrast fix (logo tinted in the text colour if contrast is under 2.5:1) | `LogoContrast` (`HomeScreen.kt:402-421`) | Missing | Dark logos can be unreadable on iOS (matters little while iOS is dark-only). |
| Hero meta line | year · 2 genres · "Series" · ★ rating | Done | iOS order is year · ★ · genres. There is no "Series" word because iOS shows only films. |
| Hero overview on wide screens (3 lines) | `if (wide && overview)` | Missing | Not shown on iPad. |
| Hero main button | "Watch now" (film: one-tap play) / "Episodes" (series: opens the page); spinner + "Starting…", tap again to stop | Partly | iOS has a "Play" capsule (`HomeView.swift:131-134`) with no spinner state and no cancel on the button. A FindingOverlay is shown instead. |
| Hero watchlist button | Round 48 dp translucent icon, +/✓ crossfade, haptic | Partly | iOS has the same circle (`HomeView.swift:139-144`) but no crossfade and no haptic. |
| Hero Details button | Icon-only ⓘ round button, last in the row | Partly | It is a labelled capsule, second in the row. See the reports table. |
| Hero buttons centred under the artwork | Yes | Done | |
| Hero loading placeholder | Shimmer blocks (logo, meta, button) | Partly | iOS shows a plain surface rectangle (`HomeView.swift:54-56`). |
| Ambient glow behind Home | `AmbientGlow` + `rememberArtworkTint`: two slow-drifting light pools in the banner's colour, at 10 fps, pausing while scrolling, after 2 min, and when system animations are off | Missing | No iOS code. |
| Continue Watching row | `ContinueCard` (portrait `ProgressPosterCard`) | Partly | Landscape on iOS. See the reports table. |
| Continue Watching card corner tag "S1 E2" | Yes | Missing | iOS puts the episode in the text line instead. |
| Remaining time label | "1h 28m left" / "12m left" (`remainingLabel`) | Partly | iOS: "N min left" (no hours), `HomeView.swift:182`. |
| Continue Watching covers from title metadata | `HomeViewModel` `posters` map | Partly | iOS uses the stored `background`, then `poster`. |
| Remove from Continue (long-press) | Not on Home (Remove is in the Watch tab) | iOS extra | iOS has a context menu "Remove from Continue" (`HomeView.swift:188`). |
| Continue Series row | `upNext`: next unwatched episode of shows you've started; "Next · S2 E3" tag; episode name; one-tap autoplay | Missing | |
| Tonight's pick | `BackdropCard`: 16:9 card, gold "TONIGHT'S PICK" label, serif title, meta; a top-rated title that changes daily | Missing | |
| "Because you watched …" rows | TMDB recommendations for the last 2–3 titles watched or saved | Missing | |
| "Picked for you" row | `HomeViewModel.picksFor`: titles recommended for more than one seed | Missing | |
| Your Watchlist row | Yes | Done | Label "Your watchlist". |
| Trending Movies row | Popular films, hero titles left out | Done | "Popular films" (`movies.dropFirst(8)`). |
| Trending Series row | Yes | Done | "Popular series". |
| New This Year row | `Feed.Year(current year)` | Missing | |
| All-Time Greats row with subtitle "The highest rated films" | Yes | Partly | Row present ("All-time greats"); no subtitle. |
| Add-on catalog rows | Up to 12 rows from installed add-ons, subtitle "From <add-on>" | Missing | iOS Home is Cinemeta only (`HomeView.swift:58-71`). |
| TMDB scores filled in for unrated titles | `fillRatings` (with a key) | Missing | |
| Row loading placeholders | Three shimmer header + 6-poster placeholder rows | Missing | |
| Artwork prefetch (next backdrops and posters) | `PrefetchArtwork` / `ArtworkPrefetch` | Missing | |
| Error state + Try again | `ErrorState` | Done | `HomeView.swift:26-33`. |
| Pull to refresh | Not on Android | iOS extra | `.refreshable`. |

### Shared design components and theme (Android `core/design/`, `core/design/components/`; iOS `UI/Theme.swift`)

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Themes | Light / Dark / Black / Auto, a dark and a light palette kept apart, AudioHub's 23 palettes (`Themes.kt` `LookMode`, `AppPalette`, `Look`), theme dice | Done (after 0.12.0, not built yet) | `Core/Looks.swift`, `Core/Palette.swift`, `UI/AppearanceViews.swift`; same names and colours as Android 2.13.13. |
| Accent choices | 27 accents: Dipash's six and AudioHub's (`Theme.kt` `Accent`), deeper tones on light palettes | Done (after 0.12.0, not built yet) | `Core/Palette.swift` `AccentChoice`. |
| Obsidian palette values | bg `#09090D`, surface `#15161D`, elevated `#1F2029`, accent `#E6C27A`, text `#FBF9F5`, secondary `#BEC0C9` | Partly | iOS `Theme.swift:5-10`: bg ≈`#0B0B0F`, text ≈`#F1EEE7`, secondary ≈`#9E9C99`. Secondary text is noticeably darker and warmer on iOS. Gold matches. |
| Typography | Manrope for the interface + DM Serif Display for hero titles (`Theme.kt`) | Partly | iOS uses SF + the system bold serif (`Theme.display`). Neither bundled font is used. |
| Shapes | Posters 12, cards 16, panels 22; buttons are pills or circles | Partly | iOS posters use 12, but action buttons are 14 pt rounded rectangles on the title page instead of circles. |
| Spacing (20 dp screen margin, 36 dp between sections, 120 dp poster) | `Spacing` | Done | iOS: 20 margin, 28 section gap, 116 poster. |
| PosterCard: 2:3 poster, name, **meta line "2024 · ★ 7.8"** with an accent star | `Cards.kt` `PosterCard` + `MetaLine` | Partly | iOS `PosterCard` (`Theme.swift:95-108`) shows the name only, with no year or rating line. |
| Press feedback on cards (scale 0.96; 1.06 + accent ring when focused) | `pressable` | Partly | iOS uses `.buttonStyle(.plain)` (system opacity dim only). |
| Shared-element "poster flies to title page" | `SharedArt` / `sharedArt` + `SharedTransitionLayout` (`navigation/DipashNav.kt`) | Missing | Possible on iOS 18 with `.matchedTransitionSource` + `.navigationTransition(.zoom)`. |
| Artwork placeholder | Gradient picked from 5 colour pairs by title + the title's name always underneath | Partly | iOS uses one gradient. The name appears only after both images fail (`Theme.swift:25-58`). |
| Image fade-in | 280 ms | Done | iOS 0.2 s on the first image. |
| Retry with backoff + TMDB alternative artwork for missing Cinemeta images | `Artwork.kt`, `ArtworkFallback` (1.5 s doubling to 15 s) | Missing | iOS tries `url` then `alt` once, then gives up. This is the root of the cast-photo bug. |
| Size-appropriate image requests (Amazon `_V1_SX`, TMDB `wNNN`) | `ImageUrls.sized` | Missing | iOS downloads the original size. |
| SectionHeader with subtitle | `Common.kt` | Done | `SectionTitle`. |
| Pill (genres, filters) with animated selection | `Common.kt` `Pill` | Done | `Chip`; no animation. |
| Segmented control | `Segmented` | Done | System `Picker(.segmented)`. |
| EmptyState (icon in a ringed circle, title, message, optional button) | `Common.kt` | Missing | No iOS equivalent. Screens show plain text or nothing. |
| ErrorState ("Couldn't load this" + Try again) | `Common.kt` | Partly | Only Home has a retry button. Details and Person show plain error text (`DetailsView.swift:55`, `PersonView.swift:55`). |
| Shimmer loading blocks | `Artwork.kt` `Shimmer` | Missing | iOS uses `ProgressView` or a plain rectangle. |
| PersonCard (round photo, name, role) | `People.kt` (84 dp circle; initials if no photo) | Partly | `Theme.swift:63-93`: 78 pt circle inside a bordered card, with a gold ring. Photos fail; see the reports table. |
| BackdropCard | `Cards.kt` | Missing | Used for Tonight's pick. |
| ProgressPosterCard | `Playback.kt` | Missing | iOS has only the landscape Continue card. |
| Haptics on watchlist/favourite toggles | `HapticFeedbackType.LongPress` | Missing | Possible with `.sensoryFeedback`. |
| TV / D-pad focus system (focus ring, focus memory, initial focus, menu key = long-press, Right on ⓘ moves to the next hero slide) | `Focus.kt`, `Buttons.kt`, `HomeScreen.kt` | N/A | iOS targets iPhone/iPad, not tvOS. Keyboard focus could be added but has no Android-TV equivalent. |

### Title page / Details (Android `feature/details/Details.kt`, `feature/universe/Universe.kt`; iOS `UI/DetailsView.swift`)

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Backdrop artwork fading into the page + top scrim | `Backdrop` | Done | `DetailsView.swift:74-79`. |
| Ambient glow in the poster's colour | `AmbientGlow(rememberArtworkTint(poster))` | Missing | |
| Poster → backdrop shared transition | `sharedArt(sharedKey)` | Missing | |
| Logo or name | `HeroLogo` with contrast tint | Partly | No contrast tint. |
| Centred layout on phones (logo, meta, age, badges, buttons centred; story left-aligned) | `centre = !split` | Partly | Logo and meta are centred. Buttons fill the width; score row and age line are left-aligned. |
| Tablet layout (≥ 760 dp: narrower left-aligned column) | `SPLIT_MIN_WIDTH` | Missing | iPad shows the phone layout. |
| Meta line | year · runtime · "N seasons" · 2 genres joined with " / " | Partly | iOS: year · runtime · ★ rating (`DetailsView.swift:90`). No season count or genres. |
| Age rating plate (outlined code + the board's reasons) | `AgeBadge` (from TMDB `certification`) | Done | `ageLine` (`DetailsView.swift:278-287`) adds the country code. On Android it sits under the meta line; on iOS it comes after the buttons and scores. |
| Rating badges in each site's colours | `RatingBadges` / `ratingStyle`, `RatingInk` | Done (after 0.12.0, not built yet) | `Core/Looks.swift` `RatingStyle`, `RatingInk`: on light pages the numbers darken until they read at 4.5:1; badges keep their colours. |
| IMDb + TMDB badges without an MDBList key | Falls back to Cinemeta's IMDb score + TMDB `vote_average` as "73%" | Missing | iOS shows no badges without MDBList. |
| Badges shrink to fit one line (down to 72 %), then scroll with faded edges | `RatingFit` + fade | Partly | iOS scrolls with no shrink and no edge fade. |
| MDBList daily-limit note | — | iOS extra | `scoreNote`. |
| Main Play button label | "Watch now" / "Resume S1 E3" / "Play S1 E3" (`NextUp.pick`) | Done | iOS: "Play"/"Resume" + episode label (`DetailsView.swift:115-122`). |
| Play button spinner "Starting…", tap again to cancel | `startingId` | Missing | iOS shows a separate FindingOverlay. |
| Stream prefetch when the page opens | `onPrefetch(playTarget)` | Missing | Already on the iOS batch-3 plan in `DEVELOPMENT_STATUS.md`. |
| Age rating and credit scenes passed to the player | `copy(rating=…, creditScenes=…)` | Partly | iOS fetches them separately in the player (`PlayerScreen.swift:529`). |
| All sources button | Round ≡ icon | Done | Rounded-square ≡ (`DetailsView.swift:123-128`). |
| Watchlist button (+/✓, accent tint when added, haptic) | `RoundIcon` | Partly | Rounded square, always gold, no haptic. |
| Favourite button (heart, filled + accent when on) | Its own `RoundIcon` | Partly | Hidden in a "…" menu (`DetailsView.swift:134-148`). The icon shows a filled heart once favourited. |
| Mark film as watched | Not on the title page | iOS extra | In the "…" menu. |
| Trailer button (opens YouTube) | `RoundIcon(ic_trailer)` from `trailerYoutubeId` | Missing | Cinemeta trailers are not parsed on iOS (`Core/Cinemeta.swift`). |
| After-credits scenes pill (★ + line in an accent-tinted capsule) | `extras.creditScenes` | Partly | Gold text label with no capsule (`DetailsView.swift:29-31`). |
| Overview | Yes | Done | |
| Genre pills opening a genre browse page | `FlowRow` of `Pill` → `browse/genre` | Done | Horizontal scroll instead of wrapping. Only Cinemeta genres link (`DetailsView.swift:33-44`). |
| "Directors & makers" row | TMDB crew: Director, Screenplay, Writer, Novel, Composer, DoP, Creator; one box per person with combined roles in UPPERCASE accent. Without TMDB: directors + 4 writers | Partly | iOS has only Director (films) or Creator (series), and no writers (`Core/Tmdb.swift:166-175`, `DetailsView.swift:46`). |
| Cast row (20 with TMDB, 8 from Cinemeta) | `PeopleRow`: 108 dp bordered boxes, 64 dp round photo, initials fallback, character name | Partly | Layout matches (`DetailsView.swift:167-188`). **Photos don't load (bug).** |
| Person boxes open the person page (TMDB only) | `onPerson(id)` | Done | |
| "Photos: add a TMDB key" hint | — | iOS extra | |
| Episodes heading + season pills (Specials for 0) | `Episodes` | Done | |
| Season the page opens on | First season in the list | iOS extra | iOS opens on the season of the next episode (better). |
| Season info card (season poster, name, year · N episodes · N watched, overview) | `SeasonInfo` from TMDB | Missing | |
| TMDB fills in episode names, overviews, stills and dates Cinemeta lacks | `loadExtras` merge | Missing | |
| Help line "Tap to play · list button for all files · hold to mark watched." | Yes | Missing | |
| Episode row | 132 dp 16:9 still; watched = dark overlay + accent ✓ badge + dimmed name + "Watched" in accent; 2-line overview | Partly | iOS: 140×79 still with a gold ✓ but no dim overlay or "Watched" text (`DetailsView.swift:301-334`). iOS adds a progress bar. |
| Per-episode "all files" button | 40 dp circle ≡ | Done | Rounded square. |
| Long-press to mark an episode watched (+ Trakt) | `combinedClickable(onLongClick)` | Done | Context menu with Choose a source / Play / Mark watched. |
| Safe Story Mode for episodes | Picture withheld (solid box "E5"), "Hidden until you get here" | Partly | iOS **blurs** the still (`DetailsView.swift:311`), which can still hint at content. The text matches. |
| Universe Navigator (franchise row) | `UniverseRow` from the TMDB collection | Missing | iOS fetches no `belongs_to_collection`. |
| – header: collection name + "Release order · 3 of 5 watched" | `Universe.line` | Missing | |
| – progress bar of watched/released | `LinearProgressIndicator` | Missing | |
| – cards: number badge, ✓ badge, accent border on this/next film, unreleased films dimmed to 45 % | `UniverseCard` | Missing | |
| – card line: "This film · next" / "Next to watch" / "Coming 2027" / "Watched" / year | `UniverseCard` | Missing | |
| Collection row fallback ("N films") | `TitleRow(col.name…)` | Missing | |
| Recommendations row | "Recommendations" (`PosterRow` with meta line) | Done | "Recommended" with `RefPosterCard`, opened through `RefDetailsView`. |
| More like this row | Yes | Done | |
| Opening titles only TMDB knows (no IMDb id) | Falls back to TMDB details | Partly | iOS says "isn't in the catalog yet" (`PersonView.swift:83-90`). |
| Titles from add-on catalogs (non-IMDb ids, e.g. kitsu) | Details from the add-on (`fetch()`) | Missing | iOS loads Cinemeta only (`DetailsView.swift:292`). |
| Scrolled header bar (solid bar with back + title once past the artwork) | `AnimatedVisibility(scrolled)` | Partly | System inline nav bar with back chevron; no title appears on scroll. |
| Floating back button over the artwork (dark translucent circle) | Yes | Done | System back button (platform style). |
| Loading placeholder | Shimmer blocks | Partly | `ProgressView`. |
| Error + retry | `ErrorState` | Partly | Text only, no retry. |
| Tab bar hidden on the title page | Bar only on tab routes | Done | `.toolbar(.hidden, for: .tabBar)`. |

### Person page (Android `feature/person/Person.kt`; iOS `UI/PersonView.swift`)

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Centred header on an accent-tinted gradient | Yes | Partly | iOS header is left-aligned with no gradient. |
| Photo | 164 dp circle with a 2 dp accent ring (TMDB `h632`) | Partly | 120×170 rounded rectangle (`PersonView.swift:18-20`). Same AsyncImage risk, softened by the `Artwork` fallback. |
| Name | headlineMedium, centred | Done | Serif 26. |
| Job line ("ACTOR", "DIRECTOR", "MUSIC", …, uppercase accent) | `PersonFacts.job` | Partly | iOS shows TMDB's raw department ("Acting") in gold. |
| Life line "Age 63 · Born 12 Nov 1960" / "Born … · Died …, aged 51" | `PersonFacts.lifeLine` | Partly | iOS shows "Born 1960-11-12" (raw ISO date, `PersonView.swift:24`). No age, no death date (`deathday` is not parsed in `Core/Tmdb.swift:186-206`). |
| Place of birth | Yes | Done | |
| Facts strip: Films · Series · Active (e.g. "1973–now") · Known for | `Fact` row | Missing | |
| Biography: 4 lines, tap to expand, "Read more"/"Less", animated | Yes | Done | 5 lines with a More/Less button. |
| "Known for" poster row | `p.knownFor` | Missing | |
| Filmography header with "N titles" | Yes | Partly | iOS shows "All (N)" in its picker. |
| Filmography department tabs ("Acting · 42", "Directing · 3"…) | `PersonFacts.tabs` | Partly | iOS uses an All / Films / Series segmented filter. |
| Filmography as dated rows (year column in accent, "Soon" for future titles, small cover, title, role · Series) | `CreditRow` | Partly | iOS shows a poster grid ordered by popularity, with year · role under each poster. No chronological list. |
| Talk and award shows filtered out | `PersonFilter` | Done | `Tmdb.swift:198`. |
| "No titles listed on TMDB." | Yes | Missing | |
| Error + retry | Yes | Partly | Text only. |
| Back button | Floating translucent circle | Done | System back. |

### Library (Android `feature/library/Library.kt`, `Moments.kt`; iOS `UI/LibraryView.swift`)

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Large "Library" title | `ScreenTitle` | Done | `navigationTitle`. |
| Cinema passport entry card ("Your cinema passport · Countries, languages and decades you've watched" ›) | `PassportEntry` | Missing | |
| Shelves Watchlist / Favourites / Moments (segmented) | `Shelf` + `Segmented` | Partly | iOS shows them all in one scroll as sections. |
| Type filter All / Movie / Series | `Pill`s | Done | Segmented All / Films / Series (iOS also filters Moments and Continue). |
| Poster grid (adaptive, PosterCard with meta line) | `LazyVerticalGrid` | Partly | Grid matches; no year/rating line. |
| Watchlist empty state (icon, "Your watchlist is empty", Discover button) | `EmptyState` | Partly | iOS shows a one-line subtitle, "Tap the **bookmark** on a title…" (`LibraryView.swift:29`). This is wrong: the button is "+". No Discover button. |
| Favourites empty state ("No favourites yet" + Discover) | Yes | Missing | The section is simply hidden. |
| Moments empty state (explains the bookmark button in the player) | Yes | Missing | The section is hidden. |
| Continue Watching in Library | Not here (it's in the Watch tab) | iOS extra | |
| Long-press "Remove from watchlist/favourites" on a poster | — | iOS extra | |
| Moment card | Full-width row: 136 dp 16:9 frame (saved frame or backdrop), ▶ + time pill, name, episode line, note in italic accent quotes | Partly | 200×112 cards in a horizontal row. The note replaces the episode line and is not styled as a quote. |
| Edit note button + dialog (placeholder "Favourite dialogue, beautiful shot…", length cap) | Icon button + `AlertDialog` | Done | Context menu + alert with a cap message. |
| Delete moment with confirmation dialog | Icon button + confirm | Partly | Context-menu Delete with **no confirmation**. |
| Tap a moment: plays from that second (one-tap for add-on titles, direct for links and files) | `onMoment` | Partly | iOS does the same for add-on titles and links. A local file shows an alert instead of playing (`LibraryView.swift:122-124`). |

### Movie / Cinema Passport (Android `feature/passport/Passport.kt`, `core/data/passport/Passport.kt`)

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Passport screen with back header "Cinema passport" | Yes | Missing | No passport code on iOS. |
| Stat tiles: Films · Series · Countries · Languages | `Stat` | Missing | |
| Note: countries/languages/decades need a TMDB key | `Note` | Missing | |
| 13 stamps in a 3-column grid (First ticket … Golden age), earned = ★ + accent ring, otherwise "have / need" | `StampTile` | Missing | |
| Countries list with flags and proportional bars (top 30) | `CountRow` | Missing | |
| Languages list with bars (top 20) | `CountRow` | Missing | |
| Decades bar chart ('70s, '80s…) | Yes | Missing | |
| Empty note "Finish a film or an episode…" + loading shimmer | Yes | Missing | |

### Navigation shell (Android `navigation/DipashNav.kt`; iOS `UI/RootView.swift`)

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Five tabs: Home, Discover, Watch, Library, Settings | `Tab` | Done | Same order. |
| Tab bar style: outline icons, filled + accent when selected, small animated marker, hairline divider | `BottomBar` | Partly | System `TabView` with SF Symbols in gold; no marker. |
| Side rail on wide screens (≥ 720 dp) | `SideRail` | Partly | iPad gets the system tab bar. Could use `.tabViewStyle(.sidebarAdaptable)`. |
| Screen transitions (320 ms fade) | `NavHost` | N/A | iOS uses the native push animation (platform convention). |
| Light status-bar icons over artwork | `isArtworkScreen` | Done | Always dark mode. |
| Genre → browse page | `browse/{type}/genre/{g}` | Done | `GenreView`. |
| Person page from the player ("Who's in this") | `pendingRoute` | Missing | Player area. Noted only because it lands on the Person page. |


## Player and playback

Scope: Android `core/player/*` (PlayerActivity.kt, GestureLayer.kt, TapTracker.kt, PlayerLogic.kt, PlayerMath.kt, NavTools.kt, ExpertTools.kt, DeviceTools.kt, Sound.kt, SubtitleLook.kt, DolbyVisionFallback.kt, Assistant.kt, AgeRating.kt, AgePlate.kt, CinemaPanel.kt, ScreenPresentation.kt, PlaybackService.kt, TvKeys.kt), `core/data/playback`, `core/data/moments`, `core/cast`, `feature/cast`, plus the one-tap flow (`feature/streams/Streams.kt`, `feature/streams/StreamPicker.kt`, `core/data/addons/StreamPrefetch.kt`, `feature/details/Details.kt`). Compared with iOS `UI/PlayerScreen.swift`, `UI/ApplePlayer.swift`, `UI/PlayFlow.swift`, `Core/StreamPicker.swift`, `Core/Markers.swift`, `Core/Moments.swift`, `Core/Settings.swift`. I judged from the code, not from DEVELOPMENT_STATUS.md.

Status key: **Done** = the same behaviour; **Partly** = it exists but differs (the difference is noted); **Missing** = not on iOS; **Not possible** = blocked by iOS or VLC. Nothing on iPhone has been run yet, so all of this comes from reading code.

### 1. One-tap Play and start-up

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| One-tap stream rule (TorBox 1080p ≤10 GB > TB 720p > RD 1080p non-WEB > RD 720p > others; never REMUX/4K/CAM/>10 GB) | feature/streams/StreamPicker.kt | Partly | Ported in Core/StreamPicker.swift, with an extra size limit and language list (`pickerPrefs`). Android also skips Dolby Vision-only files on phones that can't show them (`info.dvOnly && !dv`); iOS has no such filter, so a DV profile-5 file can be picked and VLC will show it with wrong colours. |
| Look up streams when the title page opens | Details.kt:367 `LaunchedEffect(playTarget.videoId){ onPrefetch }` → Streams.kt:190 → StreamPrefetch.kt | Done | DetailsView `.task(id: playTarget)` → PlayCoordinator.prefetch (lookups kept 10 minutes; top choices' links prepared). |
| Shared stream results (10-min cache, 6 titles; one-tap, source list and relink all reuse them) | StreamPrefetch.kt:111-112 | Done | PlayCoordinator `lookups` (10-minute life), used by Play, the source list and relink. |
| All add-ons asked at the same time | core/data/addons/Addons.kt:190-209 (20 s timeout each) | Done | Task group in PlayFlow.swift:154-157 (20 s HTTP timeout). |
| Debrid "is it cached" check running alongside the add-on answers | StreamPrefetch.kt:73 (`checks += scope.launch`) | Partly | iOS waits for `tb.cachedHashes()` inside the arrival loop (PlayFlow.swift:165-170). While it runs, no other answers are handled and the settle timer hasn't started yet. Cache check covers TorBox and Premiumize (AppModel.swift:191). |
| Wait policy: take the ideal stream at once, else the best after a short wait, else wait up to 25 s for the first playable one | Streams.kt:160 (2.5 s from the tap), Streams.kt:210-214 | Partly | iOS waits 3.5 s after the *first* answer (PlayFlow.swift:41, 176-180), then cancels the slower add-ons and picks from what arrived (`group.cancelAll`). There is no 25 s fallback: if nothing has arrived by then, the list opens. |
| Feedback while starting | A spinner on the Play button; tapping again cancels (Streams.kt:147, DipashNav.kt:354). No separate screen. | Partly | iOS shows a dimmed full-screen `FindingOverlay` card ("Finding the best stream…", status text, Cancel) (PlayFlow.swift:261-280, RootView.swift:17). The user's notes ask for Android's behaviour: no "finding" screen. |
| Explaining why one-tap couldn't pick (no debrid, nothing under 10 GB, no streams) | Streams.kt:216-226 (notice above the list) | Partly | iOS opens the source list with no reason (PlayFlow.swift:190-193). |
| Torrent → debrid link, with progress | Streams.kt `resolveTorrent` | Done | PlayFlow.swift:199-240 (status shows "adding…" / "downloading n%"). |
| Expired or refused link: fresh link from the same source, then the next good source, then the list | PlayerActivity.kt:2669 `handleError` → RESULT_RELINK → Streams.kt `relink` | Partly | The flow is ported (PlayFlow.swift:77-118), but it runs on *any* VLC error (PlayerScreen.swift:256-265), because VLC doesn't report HTTP codes. It also waits a fixed 600 ms first (PlayFlow.swift:89). Android only relinks on 400/403/404/410 and retries connection drops in place (PlayerLogic.kt `PlayerErrors`). |
| Source line under the title ("1080p · WEB-DL · 4.2 GB · TorBox"), plus "playing 1080p HDR HEVC 12 Mbps" once decoding starts | PlayerActivity.kt (`streamLine`, its own row; `showPlaying` at :1028) | Partly | iOS puts the episode line and the source on one line with `lineLimit(1)` (PlayerScreen.swift:310-311), so the service name, which comes last, is cut off first. The top bar holds 8 icons, which leaves little room. There's no line for what is actually decoded. This explains the user's "no source name in the top-left" report. |
| Add-on request headers (`behaviorHints.proxyHeaders`) sent with the video | PlayerActivity.kt:869-872 `setDefaultRequestProperties(... + playable.headers)` | Missing | Parsed (Addons.swift:137) but never given to VLC. VLC 3 can only send `:http-user-agent` and `:http-referrer`, so other headers can't be sent. |
| Subtitles that come with an add-on stream | PlayerActivity.kt `buildItem()` (`playable.subtitles`) | Missing | iOS doesn't read the `subtitles` array of stream objects. |
| Buffer size setting | PlayerLogic.kt:239 `BufferSize` Normal 30–90 s / Large 60–240 s + 192 MB; playback starts at 1 s, resumes after a stall at 4 s (PlayerActivity.kt:887) | Partly | Only `:network-caching` 3000 ms / 10000 ms (Settings.swift:117, PlayerScreen.swift:32). In VLC this is also the delay before the first frame, so "Large" makes the start ~10 s slower. |
| Resume | ResumeChoice (local position vs the user's server, server capped at 0.8 s), "Resuming at 12:34" note, last stop shown in Time Machine | Partly | Resumes from the library at position −3 s (Library.swift:71-74; `resume` setting). No note on screen. Server resume isn't relevant (no Jellyfin/Plex on iOS). |

### 2. On-screen controls

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Play/pause and back/forward buttons | dipash_controls.xml `cin_rew`/`cin_ffwd` | Done | PlayerScreen.swift:329-336. |
| Seek step setting | PlayerPrefs.seekStepSec | Done | 5/10/15/30 (Settings.swift:46). |
| Hold back/forward to keep seeking (speeds up; one seek on release) | PlayerActivity.kt:2254 `holdToSeek`, PlayerLogic.kt `HoldSeek` | Missing | |
| Timeline scrubbing | Media3 DefaultTimeBar | Done | SwiftUI Slider, seeks on release. |
| Preview card while scrubbing (time, chapter name, server thumbnail) | PlayerActivity.kt:1673 `showPreview` | Done | UI/PlayerControls.swift `scrubCard`: time and chapter; the picture from Jellyfin trickplay or Plex BIF (`TimelinePictures` in UI/PlayerModel.swift, parsing in Core/MediaServers.swift), newest request only. |
| Chapter ticks on the timeline | PlayerActivity.kt `loadMarkers` (`setExtraAdGroupMarkers`) | Missing | |
| Time left; tap for total | `cin_remaining` | Partly | iOS shows elapsed and time left, with no toggle. |
| Control levels Simple / Cinema / Power / Expert | NavTools.kt `ControlMode`, PlayerActivity.kt:1621/1639 | Missing | iOS has one fixed set of 8 top icons. |
| Immersive Cinema Mode (no title bar, controls hide after 2 s, no notes) | PlayerActivity.kt `applyImmersive` | Missing | |
| Side panel menus that slide in over the playing video (Cinema Tools and sub-pages) | CinemaPanel.kt | Partly | iOS uses SwiftUI `Menu` pop-ups and sheets. They work, but they aren't the same panel. |
| Controls hide by themselves | `show_timeout` 3.5 s | Done | 4 s (PlayerScreen.swift:613-619). |
| Buffering spinner | `show_buffering="when_playing"` | Done | Guessed from "time didn't move" in a 0.5 s poll (PlayerScreen.swift:50). |
| Short notes on screen | `flashNote`/`showIndicator` | Done | `flash()` capsule. |
| Screen stays on only while playing or buffering | PlayerActivity.kt:2621 `updateScreenOn` | Partly | `isIdleTimerDisabled` stays on for the whole player session, paused or not (PlayerScreen.swift:215). |
| TV remote / keyboard keys (centre = play, left/right = seek) | TvKeys.kt, PlayerActivity.kt:2059 | Missing | Could be done for iPad keyboards with `.onKeyPress`. |

### 3. Gestures

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Tap to show/hide controls | GestureLayer.kt | Done | |
| Double-tap left/right to seek, adding up (+10, +20, +30 s), with further taps in a streak seeking at once | TapTracker.kt, PlayerActivity.kt:2081 | Partly | `onTapGesture(count: 2)` (PlayerScreen.swift:286-294): each double tap is a separate ±step, the label never adds up, and there are no streak taps. SwiftUI also delays every single tap while it waits for a possible second one. |
| Swipe sideways to seek (full width = 90 s) | GestureLayer.kt, PlayerLogic.kt `SwipeSeek`, PlayerActivity.kt:2112 | Missing | |
| Hold for 2× | PlayerActivity.kt:2136 | Missing | VLC `rate` makes it easy. |
| Brightness swipe (left half) | PlayerActivity.kt:2092 | Missing | Possible with `UIScreen.main.brightness`. |
| Volume swipe (right half) | PlayerActivity.kt:2102 (system volume) | Done | VLC's own volume (UI/PlayerModel.swift `gestureVolume`), not the system volume. |
| Pinch to zoom and pan | PlayerActivity.kt:2151 | Done | UI/PlayerGestures.swift, PlayerModel `gesturePinch` (transforms the video view). |
| Two-finger tap = pause | PlayerActivity.kt:2171 | Done | UI/PlayerGestures.swift |
| Three-finger tap = subtitles on/off | PlayerActivity.kt:2191 | Done | UI/PlayerGestures.swift |
| Swipe down in the middle: Hide / lock rotation / PiP (off by default) | PlayerActivity.kt:2178, PlayerLogic.kt `SwipeDownAction` | Partly | `SwipeDownAction` (Core/PlayerLogic.swift), UI/PlayerGestures.swift; off by default. iOS offers Hide controls or Close player (no rotation lock or PiP choice). |
| Gesture on/off settings | Settings.kt:375-380 (6 toggles) | Done | UI/PlayerSettingsViews.swift: double-tap, swipe seek, hold 2x, brightness/volume, pinch, two-finger, three-finger, swipe-down action. As on Android, these stay on each device (not in setup transfer or backups). |
| Screen lock (hides controls, blocks Back, unlock button) | PlayerActivity.kt:2585 `lock` | Done | UI/PlayerModel.swift `lock` / `unlock` |

### 4. Speed

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Speed presets | PlayerLogic.kt `Speed.presets` 0.5–2× (7, includes 1.75) | Partly | 0.5, 0.75, 1, 1.25, 1.5, 2 (PlayerScreen.swift:370). |
| Fine slider 0.25–3× and ±0.05 buttons | PlayerActivity.kt:1712 | Missing | |
| Up to 3 saved speeds; long-press Speed to cycle through them | PlayerLogic.kt `SpeedPresets`, PlayerActivity.kt:2292 | Missing | |
| Remember speed per film or series | PlayerPrefs.rememberSpeed | Missing | |

### 5. Audio

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Audio track menu | PlayerActivity.kt:1755; labels like "Hindi · DD+ 5.1" (PlayerMath.kt `audioLabel`) | Partly | Uses VLC's raw track names (PlayerScreen.swift:324). |
| Preferred audio, then dubbed fallback | PlayerActivity.kt (`setPreferredAudioLanguages`) | Done | `applyTracks()` PlayerScreen.swift:549-565. |
| Remember audio/subtitle choice per series | Settings `rememberTracks` | Done | |
| Dialogue Focus | Sound.kt `SoundProcessor` (centre channel up, mid/side for stereo) + EQ | Partly | A VLC 10-band EQ curve instead (PlayerScreen.swift:76-84). |
| Night mode | Sound.kt compressor; can be switched in the player | Partly | VLC `compressor` filter, set only when the player is created (Settings.swift:113-115). Not in the player menu. |
| Equaliser presets (Flat/Movie/Music/Voice) and Bass | Sound.kt `SoundEffects`, `EqCurve` | Missing | Possible with VLC's equaliser. |
| Loudness boost | `LoudnessEnhancer` 0–10 dB slider | Partly | VLC volume 100–200 % in 4 steps, Settings only (PlayerScreen.swift:162). |
| 5.1/7.1 to stereo with dialogue kept clear | Sound.kt (on by default) | Partly | iOS offers VLC's `headphone` virtual surround, which is different. |
| Skip silence | `skipSilenceEnabled` | Not possible | VLC has nothing equivalent. |
| Pause when headphones unplug; resume if they return within 10 min | DeviceTools.kt `HeadphoneResume`, PlayerActivity.kt (`headphoneWatch`) | Missing | Would need `AVAudioSession.routeChangeNotification`. |
| Invisible Assistant (learns audio language, speed, intro skipping) | Assistant.kt | Missing | |

### 6. Subtitles

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Subtitle track menu, including Off | PlayerActivity.kt:1831 | Done | VLC lists "Disable" (id −1). |
| Subtitles on at start in the user's language | `autoSubtitles` | Done | `subtitlesAuto`. |
| Load a subtitle file from the phone | `pickSubtitle` (OpenDocument) | Missing | Possible with `.fileImporter` + `addPlaybackSlave`. |
| Find subtitles online | PlayerActivity.kt:1970 | Done | SubtitleSearchView (PlayerScreen.swift:712+). |
| Subtitle timing ±0.1 / ±1 s, for the series or one file | PlayerActivity.kt:1865, DolbyVisionFallback.kt `SubtitleDelayRenderer` | Missing | VLC has `currentVideoSubTitleDelay`, so this is easy. |
| Sync by ear (tap when the line is spoken and when it appears) | PlayerLogic.kt `SyncByEar` | Missing | Depends on subtitle delay. |
| Repeat last line (long-press Subtitles) | PlayerActivity.kt:2017, :2300 | Missing | VLC doesn't give cue times; a "back 5 s" version is possible. |
| Subtitle style changed live from the player (size, font, colour, edge, box colour and darkness, bold, line spacing, height, sample line) | PlayerActivity.kt:1921, SubtitleLook.kt | Partly | Settings only, applied when VLC is created (Settings.swift:98-116). No change while playing, no box colour (fixed `background-color=0`), no line spacing (VLC can't). |
| Subtitles move up while the controls show | PlayerActivity.kt `updateSubtitlePosition` | Missing | VLC's `sub-margin` is fixed at creation. |

### 7. Picture

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Picture modes Fit/Fill/Zoom/Stretch/16:9/4:3/Original/Custom; Fit button cycles, long-press opens the list | PlayerLogic.kt `PictureMode`, PlayerActivity.kt:1739, applyPicture | Missing | VLC `videoAspectRatio`, `cropGeometry` and `scaleFactor` cover it. |
| Colour (brightness/contrast/saturation; off for HDR) | ExpertTools.kt `ColorAdjust`, PlayerActivity.kt:1550 | Missing | MobileVLCKit 3 has `adjustFilterEnabled`, `brightness`, `contrast` and `saturation`. |
| Hardware/software decoder switch | PlayerActivity.kt:1747 | Missing | Possible with a VLC `--codec` option (needs a player restart). |
| Dolby Vision profile 7 fallback; "no picture on this phone" panel | DolbyVisionFallback.kt, PlayerActivity.kt `showNoPicture` | Partly | VLC plays the base layer by itself, but there's no warning when a file has no picture or the wrong colours. |
| Playback info panel and stats overlay (codec, HDR, fps, bitrate, decoder, dropped frames, buffer, network) | ExpertTools.kt `Diagnostics`, PlayerActivity.kt:1569 | Missing | `VLCMedia.statistics` gives most of these. |

### 8. Episodes, markers and credits

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Skip intro/recap/preview button | NavTools.kt `CornerLogic`, PlayerActivity.kt `nextTick`; markers come **only from Jellyfin/Plex** (sources/Source.kt:96) | Partly | iOS reads the file's own chapter names (Markers.swift:173-218, PlayerScreen.swift:185, 449). This works on debrid files, where Android shows nothing. There's no auto-skip. |
| "Next episode" pill at the credits or near the end (90 % in / last 90 s) | NavTools.kt `CornerLogic.at` | Partly | iOS has a next-episode button in the bottom bar the whole time (PlayerScreen.swift:351-354) and a "Skip credits" pill, but no pill near the end. |
| Next-episode countdown | 10 s at the credits, with Stay; **off by default** (PlayerActivity.kt:1662) | Partly | 8 s card that starts only **after the video ends**, **on by default** (`autoplayNext = true`, PlayerScreen.swift:254, 433-447). Cancel closes the player. |
| Next episode starts the usual one-tap search | RESULT_NEXT → app | Done | `play.playNext` (PlayFlow.swift:121-127; waits 700 ms first). |
| Chapter list to jump to | PlayerActivity.kt:1159 | Missing | iOS already reads `vlc.chapters`. |
| After-credits alert ("★ Stay · scene after the credits") | PlayerActivity.kt:1437, `CreditsCue` | Done | PlayerScreen.swift:528-543, same CreditsCue (Markers.swift:241). On Android `creditScenes` never reaches the player (no intent extra in PlayerActivity.intent), so both apps look it up on TMDB. |
| Age rating plate at the start (6 s, top-left, reasons, hides under the controls and comes back) | AgeRating.kt, AgePlate.kt, PlayerActivity.kt:160 | Missing | `Tmdb.playerFacts` already returns the rating, but PlayerScreen.swift:530 keeps only `.scenes`. |
| Episode list inside the player | — | (not on Android) | Neither app has one. |

### 9. Finding your place and other tools

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Save a moment (Moment under the timeline, one tap, playback carries on; frame picture; Library → Moments) | PlayerActivity.kt `saveMoment`, dipash_controls.xml `cin_moment`, core/data/moments/Moments.kt | Done | PlayerControls.swift `actions` (Moment), PlayerModel.swift `saveMoment`; same JSON format (Moments.swift). After 0.12.0, not built yet. |
| Moments: note, delete, play from the exact spot (fresh link) | DipashNav.kt:241-261, feature/library/Moments.kt | Done | LibraryView.swift:53+, `PlayCoordinator.play(_:startMs:)`. |
| Time Machine (30 s / 1 / 5 / 15 min of watching ago, bookmarks, last time, before your jumps) | ExpertTools.kt `WatchTrail`/`Bookmarks`, PlayerLogic.kt `SeekHistory`, PlayerActivity.kt:1370 | Missing | |
| A-B repeat | NavTools.kt `AbRepeat`, PlayerActivity.kt:1253 | Missing | |
| Frame Explorer (step by frames, save/share a frame, thumbnail strip) | PlayerActivity.kt:1275 | Missing | VLC has `nextFrame` and `saveVideoSnapshot`. |
| Sleep timer (15–90 min, at the credits, end of video; 30 s fade; pause and save) | NavTools.kt `DreamTimer`, PlayerActivity.kt:1205 | Done | Moments.swift:88 `SleepTimer`, PlayerScreen.swift:382-498. Android also shows the countdown on the button. |
| "Who's in this" (cast of this episode/film, person page, known for, open in the app) | PlayerActivity.kt:1460-1522 | Missing | |

### 10. System, devices and errors

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Picture in Picture | Any file; button, auto on leaving, back/play/forward buttons in the window (PlayerActivity.kt:2744-2771) | Partly | Only by handing over to AVPlayer for mp4/m4v/mov/m3u8 (Markers.swift:259-268, ApplePlayer.swift); not for MKV. See the PiP note below. |
| PiP when leaving the app | `onUserLeaveHint` (PlayerActivity.kt:2757), setting `pipOnLeave` | Partly | Only once the Apple player is open (`canStartPictureInPictureAutomaticallyFromInline`). |
| Notification, lock-screen, Bluetooth and watch controls | PlaybackService.kt (MediaSession), DeviceTools.kt `SessionPlayer` | Missing | No `MPNowPlayingInfoCenter` or `MPRemoteCommandCenter` anywhere in iOS. |
| Google Cast (Default Media Receiver; device search only while the page is open; mini bar; full controller; progress saved every 15 s; rules for what can't be cast) | core/cast/CastHub.kt, CastRules.kt, CastOptionsProvider.kt, feature/cast/CastControls.kt, PlayerActivity.kt:2531 | Done (0.7.7, untested on a Chromecast) | google-cast-sdk ~> 4.8.0 (iPhone and iPad only). Core/CastRules.swift (same rules and words), UI/CastManager.swift, UI/CastViews.swift; Tools → Cast to a TV opens a sheet (not a Tools page). Library started on first use; search only while the sheet is open. |
| Second screen (USB-C/HDMI shows the video only; the phone keeps the controls and subtitles) | ScreenPresentation.kt, PlayerActivity.kt:2429-2489 | Partly | iOS mirrors the whole screen over an adapter. A video-only external screen would need a separate external-display scene. |
| Play on another device (Dipash Connect handoff) | PlayerActivity.kt:2490 | Done | MoveToDeviceView (PlayerScreen.swift:677). |
| Remote control from a paired phone | PlayerActivity.kt `remote` | Done | `PlayerRemote` (PlayerScreen.swift:637). |
| Trakt scrobble start/pause/stop | PlayerActivity.kt `report` | Done | PlayerScreen.swift:245-249, 224. |
| Open in another player (VLC, MX…) | PlayerActivity.kt:2729 | Missing | Possible through URL schemes (e.g. `vlc-x-callback://`, `infuse://`). |
| Problem panel (plain reason, Try again, Choose another source, Other player, Switch decoder, Close) | PlayerLogic.kt `PlayerErrors`, PlayerActivity.kt:2705 | Partly | Either an automatic relink or a generic "Can't play this / Close player" alert (PlayerScreen.swift:272-274). |
| Retry dropped connections by themselves (2–30 s backoff, at once when the network returns) | PlayerLogic.kt `retryDelayMs`, PlayerActivity.kt `network` callback | Missing | iOS treats every failure as a dead link. |
| Save progress (every 15 s and on pause; watched at 90 %) | PlayerActivity.kt `save`, core/data/playback/Playback.kt | Done | Every 5 s and on close (PlayerScreen.swift:234-235, 621-627); watched rule in `LibraryData.isFinished`. |

**Not counted:**
- **Background audio.** Android pauses when the player leaves the screen unless PiP is on (PlayerActivity.kt:2780). iOS declares `UIBackgroundModes: [audio]` (project.yml:40) and relies on VLC to keep playing. No `AVAudioSession` setup exists in the iOS code, so this is unverified.
- **AirPlay** is iOS-only.
- **Safe Story Mode** is on the title page, not in the player. Both apps have it (iOS DetailsView.swift:235).

**Counts (96 Android player and playback features): Done 23 · Partly 28 · Missing 45** (1 of the Missing is "Not possible": skip silence).

### Why iOS starts slower

In rough order of impact:

1. **No look-up when the title page opens.**
   - Android starts asking the add-ons as soon as the Play button appears: Details.kt:367 → Streams.kt:190 `prefetch` → StreamPrefetch.kt `get`. The result is kept for 10 minutes (StreamPrefetch.kt:111).
   - So when Play is tapped, the add-on answers (usually 1–5 s for Torrentio/AIOStreams/Comet) and the TorBox cache check are often already in.
   - iOS sends the add-on requests only at the tap (PlayFlow.swift:49-56 → 137-157). DetailsView.swift:116 calls `play.play` with nothing beforehand. This one gap usually costs several seconds.
2. **Longer and later wait.**
   - Android waits at most 2.5 s, counted from the tap (Streams.kt:160, 210). After a prefetch that time has usually passed already, so the best stream plays at once.
   - iOS waits 3.5 s, counted from the *first* add-on answer (PlayFlow.swift:41, 176-180). In the worst case that's the first answer time plus 3.5 s, unless an "ideal" stream turns up first.
3. **The cache check blocks everything else.**
   - iOS waits for `tb.cachedHashes(...)` inside the task-group loop (PlayFlow.swift:165-170). Later add-on answers sit in the queue, the settle timer starts only after the first check, and `ideal()` can't run.
   - Android runs each check in parallel (StreamPrefetch.kt:73).
4. **VLC buffers 3 s (or 10 s) before the first frame.**
   - iOS sets `:network-caching=3000` per media, or 10000 with Large buffer (Settings.swift:117, PlayerScreen.swift:32). In VLC this value is the PTS delay, so playback starts only after that much media is buffered. VLC's own default is 1000 ms.
   - ExoPlayer on Android starts after **1 s** and waits 4 s only after a stall (PlayerActivity.kt:887 `setBufferDurationsMs(min, max, 1_000, 4_000)`). Its "Large" setting raises only the read-ahead target, never the start threshold (PlayerLogic.kt:239-242).
   - Suggestion: about 1000–1500 ms for Normal and 3000 for Large, and add `:http-reconnect` so a dropped connection recovers.
5. **No reuse.**
   - "Choose a source" and relink ask every add-on again (PlayFlow.swift:58-62, 90-95).
   - Relink also sleeps 600 ms (PlayFlow.swift:89), and the next episode waits 700 ms (PlayFlow.swift:124).
   - Android reuses the shared results (Streams.kt `attach` → `prefetch.get`).
6. **Cold network in VLC.**
   - Android's player uses the app's own OkHttp client (PlayerActivity.kt:869, Http.kt:45), sharing its connection pool and the DNS-over-HTTPS cache, so the debrid host is often already resolved and connected.
   - VLC opens its own connections with the phone's DNS (EncryptedDns.swift:7 notes this): a fresh DNS lookup, TLS handshake and redirect chain for every video.
7. **Resume seek.**
   - iOS resumes with `:start-time` (PlayerScreen.swift:33), so VLC opens the file and then seeks. For MKV over HTTP that means extra range requests to the index and another 3 s fill.
   - ExoPlayer starts reading at the resume position (`setMediaItem(item, startMs)`, PlayerActivity.kt:1011). Smaller effect than the points above.
8. **Early link resolving: neither app does it today.**
   - Android also turns a torrent into a link only after picking (Streams.kt `resolveTorrent`).
   - For iOS to *beat* Android, it could pre-resolve the ideal candidate during the title-page look-up (TorBox `requestdl` / RD unrestrict) and follow its redirects ahead of time, so VLC connects straight to the final CDN host.
   - Cost: debrid API calls, and the torrent is added to the user's account even if they never press Play.

### What real Picture in Picture needs on iOS (MobileVLCKit 3.6)

- **Why it isn't possible today.** iOS PiP comes only from `AVPictureInPictureController`. That needs either an `AVPlayerLayer` (only AVPlayer: mp4/mov/HLS, which is why the Apple-player hand-off exists) or, since iOS 15, an `AVSampleBufferDisplayLayer` content source fed with frames through a playback delegate. MobileVLCKit 3.6 draws into a plain `UIView` (`player.drawable`, PlayerScreen.swift:122) with its own OpenGL ES video output. It has no PiP API and no public way to get the decoded frames.
- **Option A: VLCKit 4.** VLCKit 4.0 (pre-release; one `VLCKit` pod) adds PiP. Its video output renders into an `AVSampleBufferDisplayLayer`, and the drawable takes part in `VLCPictureInPictureDrawable` / `VLCPictureInPictureWindowControlling`, which work with `AVPictureInPictureController`.
  - Work: switch the pod and adapt to the API changes (tracks become `VLCMediaPlayer.Track` objects; equaliser, chapter and snapshot calls change). Then implement the PiP drawable, the playback-state delegate and the restore-UI callback.
  - Also: set `AVAudioSession` to `.playback` / `.moviePlayback` explicitly (nothing sets it today) and keep `UIBackgroundModes: audio` (already in project.yml:40).
  - Downside: pre-release library, and the app's VLC code needs to be checked again.
- **Option B: stay on 3.6 and copy every frame yourself.** Get decoded frames through libVLC's `libvlc_video_set_callbacks` (vmem). MobileVLCKit 3 doesn't expose this cleanly; it needs the libvlc C symbols bundled in the framework and access to the underlying `libvlc_media_player_t`.
  - Then wrap each frame in a `CVPixelBuffer`/`CMSampleBuffer`, push it to an `AVSampleBufferDisplayLayer`, and give that layer to `AVPictureInPictureController(contentSource:)`.
  - Cost: it gives up VLC's zero-copy VideoToolbox output (CPU copy and chroma conversion on every frame). Battery and heat suffer, 4K HEVC is unlikely to stay smooth, and subtitles must be blended into the frames.
- **Option C: remux to HLS for AVPlayer.** Repackage MKV into fMP4/HLS with a local server (e.g. ffmpeg-kit) and play it in AVPlayer, which then has native PiP and AirPlay video.
  - Limits: DTS/TrueHD audio and ASS subtitles aren't supported by AVPlayer, the extra on-phone work costs battery, and it's a large project.
- **Recommendation:** Option A is the only clean route. Until then, the current Apple-player hand-off (mp4/m4v/mov/m3u8 only) is the most that 3.6 can do.


## Discover, Watch, sources and services

Android paths are under `android/app/src/main/java/com/dipash/app/`. iOS paths are under `ios/Dipash/`. Status values: **Done**, **Partly**, **Missing**, **Not possible**. Rows marked n/a are not counted.

### Discover: search

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Search field at the top of Discover ("Movies, series, people…"), with a clear button | feature/discover/Discover.kt `SearchField` | Done | `.searchable` in UI/DiscoverView.swift:38. Without a TMDB key the prompt drops "people". |
| Waits 350 ms after typing stops | Discover.kt `debounce(350)` | Done | DiscoverView.swift:170 |
| Search starts only at 2 or more characters | Discover.kt `q.length < 2` | Partly | iOS searches from the first character. |
| People row (TMDB): only people with a photo or a known-for title, at most 20 | Discover.kt `people.filter{photo!=null‖knownFor!=null}.take(20)`, `PeopleRow` | Partly | The row exists, but there is no filter and no cap, and no known-for line under the name (`PersonCard`, UI/Theme.swift:63). |
| Movies and Series result grids | Discover.kt `ResultGrid` | Done | |
| Shimmer placeholders while searching | `ResultGridPlaceholder` | Partly | Spinner instead |
| "No matches" empty state, and a separate "Search unavailable" error | Discover.kt | Partly | Errors are swallowed (`try?`) and show as "Nothing found". |

### Discover: browse filters

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Type: Movies / Series | Discover.kt `FilterMenu(state.type.label…)` | Done | Labelled "Films" on iOS |
| Catalog: Popular, Top Rated | Discover.kt `CatalogChoice.Popular/TopRated` | Done | Core/Browse.swift:26 |
| Catalog: "New this year" | `CatalogChoice.New`, Browse.kt `Feed.Year(now)` | Done | Core/Browse.swift `CatalogChoice.newThisYear` |
| Catalog: streaming services (TMDB watch providers) for a region | Discover.kt `providers`, Browse.kt `byProvider` | Done | Core/Browse.swift `Tmdb.providers` / `parseProviders`, `with_watch_providers`; shown in Discover only with a TMDB key. |
| Streaming region picker (16 countries; default from phone locale; saved as `watchRegion`, also in backups) | Discover.kt `WatchRegions`, `setRegion` | Done | Core/Browse.swift `watchRegions`, UI/DiscoverView.swift; carried as `region` in setup transfer. |
| Catalog: installed add-ons' catalogs ("Your add-ons", "name · add-on") | Discover.kt `catalogEntries`, core/data/addons/Addons.kt `catalogs` | Done | Core/Browse.swift:30. Differences: iOS also lists catalogs that require a genre, it lists catalogs of add-ons disabled on Android (iOS has no disabled state), and Android only pages add-on catalogs that support `skip`. |
| Catalog: Moods (Thrilling, Peaceful, Emotional, Extraordinary, Funny, Mysterious). With TMDB: one quality-filtered discover query. Without: rating 6.5+, and titles already watched are left out | Discover.kt `Mood`, Browse.kt `tmdbMood`, `seen` | Missing | |
| Catalog: Decades (2020s…1960s) | Discover.kt `Decades`, Browse.kt `"decade"` | Missing | |
| Catalog: Languages (TMDB `byLanguage`) | Discover.kt `Tmdb.LANGUAGES` | Missing | |
| Genre filter (Popular, Top Rated, streaming services and Best of; greyed out for other catalogs) | Discover.kt `genreEnabled` | Partly | Works on Cinemeta lists and on add-on catalogs that list genres (DiscoverView.swift:65). Can't be combined with a year. |
| Year filter: "Best of" a year (this year back to 2000) or a decade (2010s…1950s). Sorted by rating with TMDB `bestOf`, otherwise Cinemeta year feeds kept to 7.0+ | Browse.kt `BestOf`, `FALLBACK_MIN_RATING` | Partly | iOS lists every year from 1950 and uses Cinemeta's year feed, most popular first. No decades, no rating sort or rating floor. |
| Year combined with genre ("Best Action Movies of 2025") | `BestOf(year,…,genre)` | Missing | iOS clears the genre when a year is picked, and the other way round (DiscoverView.swift:66, 72). It explains this on screen. |
| Menu section headers (STREAMING SERVICES · region, YOUR ADD-ONS, MOODS, DECADES, LANGUAGES, BEST OF…) and a tick on the selected item | `FilterMenu` header entries | Partly | Ticks yes, headers no (iOS has fewer entries) |
| Four pills sharing the row by weight; disabled pill dimmed | `FilterMenu` | Partly | iOS uses a horizontally scrolling row of `Menu`s |
| Caption under the filters ("Popular Action Movies", "Top Rated · Series") | Discover.kt `state.spec.title` | Partly | iOS shows a caption only when a year is picked |
| Endless scrolling (loads 9 items before the end) | Discover.kt `nearEnd` | Done | iOS loads at the last item. **Likely bug:** changing a filter while a page is loading can leave the grid empty. `reload()` calls `loadMore()`, which returns early because `loading` is still true (DiscoverView.swift:111-121). The old request is then thrown away (key mismatch, line 124), and nothing loads again because the empty grid has no `onAppear`. The user sees "Nothing in this list". |
| Covers fetched ahead of scrolling | Browse.kt `PrefetchPosters` | Missing | |
| Shimmer grid on first load | Discover.kt `Shimmer` | Partly | Spinner instead |
| Error with Retry; empty state | `ErrorState`, `EmptyState` | Done | |
| Browse pages pushed from elsewhere (genre, mood, decade, best-of, add-on catalog) | Browse.kt `BrowseContent`, navigation/DipashNav.kt `browse/{type}/{kind}/{value}` | Partly | iOS only has `GenreView` (UI/RootView.swift:78), for genre chips on title pages |

### Watch tab

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| "Open a video" tile (file picker; keeps read access so the file can be resumed) | feature/watch/Watch.kt `playableFromDocument` | Done | `.fileImporter` plus a bookmark (UI/WatchView.swift:105). Minor: the file size used in the key is read after `stopAccessingSecurityScopedResource()` (WatchView.swift:107-109). It can come back as 0, so two files with the same name get the same resume key. |
| "Play a link" tile and dialog: checks the link as you type, Play greyed out until valid | Watch.kt `LinkDialog` | Partly | Uses an alert. A bad link only shows an error after Play is tapped. |
| "Your sources" tiles (Jellyfin, Emby, Plex, WebDAV, SMB), showing "Connected" or a hint | Watch.kt `sources` | Missing | |
| "Playlists" tile ("M3U / M3U8" or "N saved") | Watch.kt `onPlaylists` | Missing | |
| "Continue Watching" section: every in-progress title, including add-on streams, as poster covers with an S/E tag, progress bar and time left | Watch.kt, core/design/components/Playback.kt `PlaybackCover` | Missing | iOS Watch only lists its own file and link videos. |
| "Recently Played" as a poster grid (3–8 per row) | Watch.kt `grid("r",…)` | Partly | iOS uses list rows (`RecentRow`) with an icon, progress bar and minutes left. Files and links only, no artwork. |
| Long-press menu: Play / Remove from Watch | Playback.kt `PlaybackCover` | Partly | Context menu offers Remove only |
| Empty state with a "Browse titles" button | Watch.kt `EmptyState(actionLabel=…)` | Partly | No button |
| Resumes where you stopped | PlaybackRepository | Done | `app.resumeMs(key)` |

### Sources / streams screen

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Header: backdrop art with gradient, back button, "S1 E2", episode name, show name | feature/streams/Streams.kt `Header` | Partly | iOS `SourcesView` is a sheet with an inline title (episode label or film name) and a Close button (UI/PlayFlow.swift:308) |
| Refresh chip (asks every add-on again) | Streams.kt `onRefresh` | Missing | |
| Filter chips: All, plus one per add-on with its stream count | Streams.kt `FilterChip` | Missing | |
| Notice line (why one-tap didn't play, "sync done", "Couldn't start it…") | `StreamsState.notice` | Missing | iOS opens the list without saying why (PlayFlow.swift:190-193). A relink failure uses an alert. |
| "No stream add-ons installed" empty state with a "Manage add-ons" button | Streams.kt | Partly | Alert "Add a stream add-on first: Settings → Add-ons". No list and no button. |
| Banner "Torrent streams need a debrid account… Tap to connect" | Streams.kt `hasTorrents && !debridConnected` | Missing | |
| Header per add-on with "Searching…", the error, or "No streams" | Streams.kt | Done | "Loading…", the error, or "Nothing found" |
| Placeholder cards while an add-on answers | `StreamSkeleton` | Partly | One spinner row |
| Streams ordered by preferred audio language within each add-on | Streams.kt `languageRank` | Missing | `languageRank` was not ported to Core/StreamInfo.swift |
| Card heading, e.g. "1080p · TorBox ⚡ Instant", "· not cached", "Torrent · needs a debrid account", "YouTube", "Opens in browser" | Streams.kt `heading()` | Partly | iOS shows the tag's service, "⚡ Ready" and "Torrent" (PlayFlow.swift:323-325). For untagged torrents it doesn't name the service that will be used. It can't tell "not cached" from "unknown", and has no needs-debrid text. |
| Details text up to 4 lines (falls back to the stream name) | Streams.kt `StreamCard` | Partly | 2 lines, description or file name, never the name |
| Badges as one scrollable line of chips, coloured by kind (accent, DV purple, HDR amber, language teal, warnings red, service green) | Streams.kt `BadgeChip` | Partly | Plain text joined by " · " in one colour |
| Badges: resolution (4K), size, source, DV, HDR, codec, audio, language | core/data/addons/StreamInfo.kt `badges` | Done | Core/StreamInfo.swift:23 |
| Files over 10 GB shown with a quieter size badge | `BadgeKind.SizeLarge` | Done | Core/StreamInfo.swift `badgeList` |
| Streaming-service badge (Netflix, Prime Video, Disney+, Apple TV+, Max, Hulu, Peacock, Paramount+, JioHotstar) | StreamInfo.kt `service` | Done | Core/StreamInfo.swift `service` |
| Audio channels badge (5.1 / 7.1) | StreamInfo.kt `channels` | Done | Core/StreamInfo.swift `channels` |
| Dolby Vision profile: "DV P7", "Plays as HDR10", warning "DV only · colours may be off" | StreamInfo.kt `dvProfile7`, `dvOnly` | Done | Core/StreamInfo.swift `dvProfile7`, `dvOnly`, `badgeList`; one-tap skips DV-only (StreamPicker.swift). Tested in Batch3DiscoverTests. |
| "Low quality" warning on CAM/TS | StreamInfo.kt | Done | Core/StreamInfo.swift `badgeList` |
| "Blocked on Real-Debrid" badge, and a "Try anyway" dialog before playing a WEB release on RD | StreamInfo.kt `blockedOnRealDebrid`, Streams.kt `blocked` dialog | Done | UI/SourcesList.swift `blocked` + "Try anyway" |
| Detects VP9, FLAC and Opus | StreamInfo.kt | Done | Core/StreamInfo.swift |
| YouTube (`ytId`) and `externalUrl` entries open in YouTube or the browser | Streams.kt `StreamEvent.Open` | Missing | Removed from the list (PlayFlow.swift:302) |
| Add-on action entries (Comet "Sync library"): run in the background with a "Syncing…" line, then the list refreshes. Also a silent auto-sync at most every 30 min | Streams.kt `runAction`, core/data/addons/StreamPrefetch.kt `syncQuietly` | Missing | Action entries are removed from the list |
| "Preparing stream" dialog with message, % progress bar and Cancel; the list stays underneath | `ResolveDialogs` | Partly | `FindingOverlay` shows status text with % and Cancel, no bar. The list sheet closes as soon as resolving starts (PlayFlow.swift:222). |
| "Can't play this stream" dialog with a "Connect" button when no debrid is connected | `ResolveDialogs` | Partly | Generic `app.alert`. The list has already closed, so the user has to reopen Sources. No Connect button. |
| Stream request headers (`behaviorHints.proxyHeaders`) sent to the player | Streams.kt `Playable(headers=…)` | Missing | **Bug:** headers are parsed (Core/Addons.swift:137) but `PlayerItem` has no headers field (PlayFlow.swift:16) and VLC gets no header options (UI/PlayerScreen.swift:30-33). Add-on links that need a Referer or User-Agent will fail. |
| Subtitles provided with a stream passed to the player | Addons.kt `subtitles`, `Playable(subtitles=…)` | Missing | Not parsed on iOS |
| Player info line ("1080p · WEB-DL · 4.2 GB · TorBox") | StreamPicker.kt `describe` | Done | |

### One-tap Play and choosing a stream

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Order: TB 1080p → TB 720p → RD 1080p (not WEB) → RD 720p → others. Never REMUX, 4K, over 10 GB, CAM/TS, YouTube or web links | feature/streams/StreamPicker.kt | Done | Core/StreamPicker.swift. iOS also has a user size cap. |
| Skips Dolby Vision–only files on phones without a DV decoder | StreamPicker.kt `info.dvOnly && !dv` | Missing | |
| Language rule ("English OK") | StreamPicker.kt | Done | iOS uses the preferred and fallback audio settings |
| Timing: take an ideal stream at once; else wait 2.5 s and take the best; else wait up to 25 s for the first playable stream | Streams.kt `autoPlay` | Partly | iOS waits 3.5 s after the first answer, then marks add-ons still loading as "Too slow" and ignores them. There is no long wait for a slow add-on's first playable stream (PlayFlow.swift:176-189). |
| Explains why when nothing fits ("No streams were found", "need a debrid account", "No TorBox or Real-Debrid stream in 1080p or 720p…") | Streams.kt `autoPlay` `why` | Missing | |
| Asks add-ons for streams when the title page opens (shared cache, 10 min, 6 titles) | StreamPrefetch.kt | Missing | Planned for batch 3 in DEVELOPMENT_STATUS |
| Spinner on the Play button while starting (`LocalStartingId`), no full-screen card | Streams.kt `starting` | Partly | iOS shows the `FindingOverlay` card (removing it is planned for batch 3) |
| Expired or refused link: fresh link from the same source, then the next good source, then the list | Streams.kt `relink` | Done | PlayFlow.swift:77 |
| "Use for torrents" chooser when 2 or more debrid services are connected (`preferredDebrid`) | feature/settings/Settings.kt, core/data/debrid/Debrid.kt `active()` | Missing | iOS order is fixed: TB → RD → AD → PM (UI/AppModel.swift:182) |
| Cached-torrent check as each add-on answers | StreamPrefetch.kt | Done | TorBox or Premiumize (`cacheService`) |
| One-tap Play on/off, largest-file setting | (not on Android) | n/a | iOS only (UI/SettingsView.swift:109) |

### Add-on management

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Install from a pasted URL (stremio://, bare host, with or without /manifest.json) | feature/addons/Addons.kt, core/data/addons/Addons.kt `normalise` | Done | **Bug:** Core/Addons.swift:106 adds "/manifest.json" to any URL that doesn't end in it, so `…/manifest.json?key=…` becomes `…?key=…/manifest.json`. It also doesn't strip `#fragment`. Android checks `substringBefore('?')` and strips `#`. |
| Install message ("Installed X" / error) and spinner | Addons.kt | Done | iOS adds a Paste button |
| Text: only install add-ons you trust; Dipash doesn't ship any | Addons.kt | Partly | iOS footer is about the keys inside links instead |
| "Installed · N" header | Addons.kt | Partly | No count |
| Add-on logo | `AddonRow` `Artwork(m.logo)` | Missing | |
| Name, "vX", and the host only (full URLs can hold keys) | `AddonRow` | Partly | Shows the version but no host |
| Description (2 lines) | `AddonRow` | Missing | |
| Resource labels (Streams · Catalogs · Details · Subtitles) in the accent colour | `ResourceLabels` | Partly | Raw names ("stream, catalog") |
| Enable/disable switch per add-on | `setEnabled` | Missing | Add-ons that arrive disabled from Android sync are kept in `addonsOff` but never shown, so they can't be turned on (UI/AppModel.swift:97-112) |
| Reorder (up/down buttons) | `move` | Done | Drag in Edit mode |
| Remove, with a confirmation dialog | `confirmRemove` | Partly | Swipe to delete, no confirmation |
| Reinstalling updates the add-on in place and keeps its position | `install` upsert | Done | AppModel.swift:154 |

### Debrid services

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| TorBox: API key sign-in; account email, plan and expiry; Sign out; footer about ⚡ cached marks | feature/debrid/TorBoxScreen.kt | Done | `KeySignInView`. **Bug:** if the account lookup fails, the page shows "Checking…" forever and hides the error (`user = try? await loadUser()`, UI/SettingsView.swift:551). Android shows the error. |
| Real-Debrid device-code sign-in (code shown large, "Open website", "Copy code", "Waiting for approval…", Cancel) | feature/debrid/RealDebridScreen.kt | Missing | iOS takes an API token only. It renews Android's device sign-in tokens if they are sent over. |
| Real-Debrid API token | RealDebridScreen.kt "Or use an API token" | Done | |
| Real-Debrid account: Premium / "Free account: most streams need premium" in red, expiry, fidelity points, "Signed in with an API token / device code" | RealDebridScreen.kt | Partly | Plan and expiry only |
| AllDebrid: PIN sign-in (code, approval page, waiting, Cancel) and API key | feature/debrid/MoreDebridScreens.kt | Done | `AllDebridPinSection` |
| Premiumize API key | MoreDebridScreens.kt | Done | |
| Connected / not-connected status in the Settings list | Settings.kt `NavRow` | Done | |
| Cached checks (TorBox, Premiumize); RD and AD report unknown | core/data/debrid/*.kt `cachedHashes` | Done | Core/Debrid.swift:65, Core/MoreDebrid.swift:157 |
| Torrent resolving with progress; file choice (file name → file index → SxxEyy → largest); deletes the torrent on failure | core/data/debrid/*.kt, Debrid.kt `DebridFiles.pick` | Done | |
| Debrid cloud library / downloads lists | Neither app has them | n/a | Android reaches debrid clouds only as a WebDAV source (see below) |

### Personal media sources

| Feature | Android | iOS status | Notes |
|---|---|---|---|
| M3U/M3U8 playlists: add (optional name, address), saved encrypted, list, remove | feature/sources/Sources.kt, core/data/sources/M3u.kt | Missing | |
| Open a playlist: search entries, group headers, channel logos, first 2000 shown with a hint | Sources.kt `PlaylistsContent` | Missing | |
| TV guide (XMLTV from the playlist's guide address), loaded on request; "Now: … · Next HH:mm: …" per channel | core/data/sources/Epg.kt | Missing | |
| Jellyfin: sign in with address, user and password (only the session is kept); Quick Connect code | core/data/sources/Jellyfin.kt, feature/sources/SourceBrowser.kt `MediaServerForm` | Missing | |
| Emby sign-in | Jellyfin.kt `MediaServerKind.Emby` | Missing | |
| Plex: PIN sign-in on plex.tv, servers found automatically, local address tried first | core/data/sources/Plex.kt | Missing | |
| Browsing: libraries → poster grid → seasons → episode rows (S/E label, overview), spinner while opening | SourceBrowser.kt `NodeStyle` | Missing | |
| Watch progress reported to the server (start/progress/pause/stop); resume point read from the server | Source.kt `PlaybackReporter` | Missing | |
| Server intro/credits markers (Jellyfin segments, Emby chapters, Plex markers) and timeline pictures | core/data/sources/Markers.kt, `IntroProvider` | Missing | iOS uses only the file's own chapters (Core/Markers.swift) |
| WebDAV: several folders, login sent only to that server, folders without videos hidden (debrid clouds hold ebooks and audiobooks) | core/data/sources/WebDav.kt `FolderProbe` | Missing | iOS has WebDAV only for the sync file |
| SMB: find shared folders, guest login, workgroup/domain, several shares, reconnects after sleep | core/data/sources/Smb.kt | Missing | Possible on iOS (VLC plays smb://, or an SMB library), but not written |
| "Add another folder", "Remove <folder>", "Sign out"; "Try again" on errors; "Nothing to play here" | SourceBrowser.kt | Missing | |
| Source login headers for images and the player | Source.kt `SourceRegistry.headersFor` | Missing | |

**Counts (n/a rows excluded): Done 28, Partly 31, Missing 48, Not possible 0, out of 107 rows.**


## Settings, sync, devices and accounts

Android paths are relative to `android/app/src/main/java/com/dipash/app/`; iOS paths to `ios/Dipash/`. Android settings live in `feature/settings/Settings.kt` (sections) and `core/data/settings/SettingsRepository.kt` (values and defaults). On iOS they are in `UI/SettingsView.swift` and `Core/Settings.swift`. Status values: **Done**, **Partly**, **Missing**, **Not possible** (an iOS or VLCKit limit), **N/A** (not needed on iOS). Rows marked *(iOS only)* are extras with no Android setting, and are not counted.

**Counts (Android features, iOS-only extras not counted):** Done 42 · Partly 25 · Missing 23 · Not possible 1 (subtitle line spacing) · N/A 2. The one-tap order setting is counted separately: it is missing on both platforms.

### Appearance
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Theme | Mode tiles (Light, Dark, Black, Auto), dark and light palette swatches, theme dice with Undo and long-press back (Settings.kt `AppearanceLooks`, `ThemeDiceRow`) | Done (after 0.12.0, not built yet) | Settings → Appearance (`UI/AppearanceViews.swift`). With the Journal on, a pick or roll switches the Journal to "Your theme" in the same write; Undo brings its colours back; a restore never switches them. Backups carry `lookMode`, `paletteDark`, `paletteLight` and the nearest old `theme`. |
| Accent colour | 27 accents (`core/design` `Accent`) | Done (after 0.12.0, not built yet) | Greyed where the palette doesn't offer them; Paper & Ink and Ivory & Gold keep their own. |
| Cinema Journal design on TV (Google TV Journal: switch and colours, Journal Home, title page, Beyond the Frame, Rabbit Hole, Search, Library, Watch, person, Settings, passport) | feature/tv/TvJournalHome.kt, TvJournalDetails.kt, TvJournalMore.kt, TvPassport.kt, navigation/TvRail.kt | Done on Apple TV (after 0.12.0, compiles; not tried on an Apple TV) | TV Settings → Appearance (`DipashTV/TVSettings.swift`); `DipashTV/TVJournal*.swift`, `TVFrame.swift`, `TVRabbitHole.swift`, `TVPassport.swift`, `Core/TVJournalPlan.swift`. Kept on the device only, as on phones. Off: the classic TV screens. The passport exists on Apple TV only in the Journal (Google TV shows it in both looks). Outside links left out, as on Google TV. |
| Safe Story Mode | Toggle, off by default. Hides the names, descriptions and pictures of episodes past where you are | Done | `UI/DetailsView.swift:235` |
| Slide the Home carousel *(iOS only)* | — | iOS extra | `HomeView.swift:98` |

### Streaming
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Real-Debrid | Device-code sign-in ("Sign in with Real-Debrid") or an API token; shows fidelity points (`feature/debrid/RealDebridScreen.kt`) | Partly | Token only (`SettingsView.swift:586`). A device sign-in that came from Android does refresh by itself. |
| TorBox | API key (`TorBoxScreen.kt`) | Done | |
| AllDebrid | API key, or a PIN approved on alldebrid.com (`MoreDebridScreens.kt`) | Done | Key and PIN (`SettingsView.swift:601-663`) |
| Premiumize | API key | Done | |
| "Use for torrents" | Chips to pick the preferred service when 2 or more are connected (`preferredDebrid`, `Debrid.active()`) | Missing | The order is fixed: TorBox, Real-Debrid, AllDebrid, Premiumize (`UI/AppModel.swift:182`). The `debrid` value only passes through in sync. |
| Add-ons entry | "Stremio & Nuvio compatible · N installed" | Done | Add-on management itself belongs to the Sources audit. Android keeps an enabled flag; iOS has no on/off toggle, only install, reorder and delete. |
| **One-tap stream order setting** | **There is none on Android.** The order is hard-coded in `feature/streams/StreamPicker.kt`: TorBox 1080p ≤10 GB → TorBox 720p → Real-Debrid 1080p (not WEB) → Real-Debrid 720p → other services and plain links. It never picks REMUX, >10 GB, 4K, CAM/TS, Dolby Vision-only files on devices that can't show DV, or YouTube/web links. Ready-at-once streams come first, English first (hard-coded, not the language setting), then known size. The only user setting that affects it is "Use for torrents", which picks the torrent service. There is no one-tap on/off and no size limit | Missing on both | iOS already has more than Android here: a **One-tap Play on/off** toggle and **Largest file 5/8/10 GB** (`SettingsView.swift:108-117`, `AppSettings.oneTap/maxSizeGb`). iOS also sorts by preferred and fallback audio (`AppModel.pickerPrefs`). A full order editor (services, quality, size, REMUX/4K) is planned in DEVELOPMENT_STATUS "batch 3" but has not been written on either platform. |

### Language
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Preferred audio | Picker of 20 languages (`StreamInfo.LANGUAGE_NAMES`), default English. Streams in this language come first and the player starts with it | Done | iOS also has 20 languages, but Urdu replaces Turkish (`Core/Settings.swift` `Languages.all`). |
| Dubbed fallback | None + the same list, default **Hindi** (`audioLanguages = [en, hi]`) | Partly | iOS defaults to None (`fallbackAudio = ""`). |
| Separate subtitle language *(iOS only)* | — (Android's auto-subtitles use the audio languages) | iOS extra | `subtitleLanguage` |

### Subtitles (style)
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Size | S, M (default), L, XL (0.8 / 1 / 1.3 / 1.6×) | Done | Small, Normal, Large, Huge |
| Colour | White, Yellow, Cream, Cyan | Partly | iOS offers White, Yellow, Cyan, **Green**. Cream is missing; Green does not exist on Android. |
| Font | Sans, Rounded, Serif, Narrow | Done | |
| Edge | Shadow (default), Outline, Box, Raised, None | Partly | iOS offers Shadow, Outline, None, with the box as a separate setting. Raised is missing. |
| Box colour (Box edge only) | Black, Charcoal, Navy, Plum | Missing | The iOS box is always black (`--freetype-background-color=0`). |
| Box darkness | Slider 10–100 %, default 60 % | Partly | Only Off, Light (~43 %) or Dark (~78 %) (`SubBox`) |
| Weight | Bold (default) or Regular | Done | The iOS default is regular (`subBold = false`). |
| Line spacing | Normal, Relaxed, Wide | Not possible | Stated limit: VLC's freetype renderer can't change line spacing (`SettingsView.swift:174`). |
| Height | Slider 0–30 % of the picture, default 8 % | Partly | Three steps only: Bottom, A little higher, Higher (fixed `--sub-margin` 0/60/140 px). The default is Bottom. |
| Live preview | Yes | Done | |
| Turn on automatically | Toggle, off by default (uses the audio languages) | Done | Uses the separate subtitle language |
| OpenSubtitles key | Save, **Test key** (counts English results for The Matrix), Remove | Partly | No Test key (`SettingsView.swift:768`) |
| Find subtitles online (player) | Subtitle add-ons + OpenSubtitles, ranked by language and how well the release matches (`core/data/subtitles/Subtitles.kt`) | Done | `Core/Subtitles.swift` has the same ranking. |

### Sound
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Dialogue Focus | Toggle | Done | |
| Night mode | Toggle | Done | VLC compressor |
| Equaliser preset | Flat, Movie, Music, Voice | Missing | |
| Bass | Slider 0–100 (up to +8 dB) | Missing | |
| Loudness boost | Slider 0–100 (up to +10 dB, limited so it doesn't distort) | Partly | Off, +25 %, +50 %, +100 % VLC volume, with no limiter |
| Surround to stereo | Toggle, **on** by default: 5.1/7.1 mixed down with clear dialogue | Partly | iOS has "Surround for headphones" (VLC headphone virtualiser), **off** by default, which is a different effect. |
| Skip silence | Toggle | Missing | |
| Remember tracks | Toggle, on by default | Done | Plus "Forget remembered tracks" under Privacy |

### Player (settings only; the player itself is audited elsewhere)
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Seek step | 5, 10, 15, 30 s | Done | |
| Player buttons | Simple, Cinema (default), Power, Expert (`ControlMode`) | Missing | |
| Immersive Cinema Mode | Toggle | Missing | |
| Picture-in-picture when leaving | Toggle, on by default | Partly | VLCKit 3 has no PiP. iOS offers a PiP button through Apple's player for MP4/MOV/HLS only, and has no setting. |
| Resume when headphones reconnect | Toggle (within 10 min) | Missing | |
| Offer a connected screen | Toggle (USB-C/HDMI) | Missing | iOS mirrors or uses AirPlay by itself; there is no offer and no setting. |
| Next episode countdown | Toggle, **off** by default, 10 s | Partly | iOS defaults to **on** with 8 s (`AppSettings.autoplayNext = true`, `PlayerScreen.swift:254`). |
| Swipe sideways to seek | Toggle | Missing | |
| Hold for 2× speed | Toggle | Missing | |
| Brightness and volume swipes | Toggle | Missing | |
| Pinch to zoom | Toggle | Missing | |
| Two-finger tap to pause | Toggle | Missing | |
| Three-finger tap for subtitles | Toggle | Missing | |
| Swipe down in the middle | Off, Hide, Rotation, PiP | Missing | |
| Buffer | Normal (30–90 s ahead) or Large (1–4 min) | Partly | Normal or Large exist, but they map to a VLC network cache of 3 s or 10 s (`networkCachingMs`). |
| Invisible Assistant | Toggle, on by default. Learns audio language (same in 3 titles), speed, and intro/recap skipping (2 in a row); lists what it learned; "Forget what it learned" (`core/player/Assistant.kt`) | Missing | Nothing like it on iOS |
| Remember speed | Toggle, on by default (per series or film) | Missing | |
| Software decoder | Toggle | N/A | VLC already falls back to software decoding |
| Double-tap to seek, Resume where I stopped *(iOS only)* | — | iOS extra | |

### Metadata
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| TMDB key | Save (API key or read token), **Test key**, Remove (`TmdbScreen.kt`) | Partly | No Test key (`SettingsView.swift:228`) |
| What TMDB turns on | Cast, recommendations, collections, episode details, streaming services and region, language browsing, trending, age ratings, after-credits scenes (`core/data/metadata/Tmdb.kt`) | Partly | `Core/Tmdb.swift` does credits, people, age rating, credit scenes and recommendations only. The rest belongs to the Details/Discover audits. |
| MDBList key | Save, Test key (shows the scores), Remove | Done | Also caches scores for 7 days |
| "Artwork & details" provider line | Cinemeta, "with extra details from TMDB" | Missing | Information only |
| Where-to-watch region | Kept in settings (`watchRegion`, set from Discover) | Missing | Belongs to the Discover audit. The value passes through sync. |

### Network
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| DNS choice | OpenDNS (default), Cloudflare, Google, Phone; DNS-over-HTTPS with fixed bootstrap addresses (`core/network/AppDns.kt`) | Done | The same four choices, URLs and addresses (`Core/Settings.swift` `DnsChoice`, `App/EncryptedDns.swift`) |
| Fallback and home-network names | Uses the phone's DNS for a minute when the service fails; `.local/.lan/.home/...` and single-label names always go to the phone's DNS; answers cached for 10 min, IPv4 first | Partly | Likely bug: `EncryptedDns.swift:16` calls `requireEncryptedNameResolution(true, ...)`, which has no fallback to plain DNS, so lookups can fail if the resolver is blocked. There is no exception for local names, and iOS may prefer a resolver the network advertises over the chosen one. VLC's own video connections don't follow the setting (this is stated in the UI). |

### Sync & backup
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Set up from another device | 10-minute window while the screen is open, code pairing, receives keys, add-ons, settings, library and history, then "Restart Dipash" (`feature/connect/Setup.kt`, `core/data/sync/Vault.kt` `SetupBundle`) | Done | `UI/SyncViews.swift:4`. No restart is needed because accounts are reloaded. |
| Send my setup to another device | Pick a nearby device, confirm, pair if needed, send | Done | `SyncViews.swift:53` |
| Dipash Connect entry | Row that opens the Connect screen | Done | "Your devices" |
| Trakt entry | "Signed in as … / Optional" | Done | |
| Back up to a file | Dialog: library, history and settings. Add-on and playlist addresses are **opt-in** behind a warning checkbox; Android backup format v1 (`core/data/sync/Backup.kt`) | Partly | Likely bug: `AppModel.backupFile()` (`UI/AppModel.swift:365-375`) writes an **iOS-only format** (`version`, iOS `LibraryData` and `AppSettings` objects) that Android can't read. Android would "restore" 0 titles and reset its subtitle style. Add-on addresses are **always** included with no warning. `PortableBackup.exportFull` already writes the Android format and could be used instead. |
| Restore from a file | Merges ("adds to what's here; nothing is deleted"); restores add-ons and playlists | Partly | Android backups merge correctly (`PortableBackup.restore`). Likely bug: an iOS-format backup **replaces** the whole library and all settings (`AppModel.swift:390-396`), including Connect on/off and DNS. |
| Sync file: WebDAV / Nextcloud | Folder, user, password, passphrase (8+), "Include keys" on by default; PBKDF2 210k + AES-GCM; If-Match/ETag retry (`core/data/sync/SyncFile.kt`) | Done | `Core/SyncFile.swift` uses the same file format. |
| Sync file: Dropbox | User's own app key, PKCE, paste code, "Start again" (`Dropbox.kt`) | Done | There is no "Start again" button; if a code fails, iOS goes back to the app-key field. |
| Key vault ("Include keys") | Keys, add-ons and settings; the whole set, newest change wins | Done | `Portable.swift` `Vault`. Likely bug: `Portable.swift:122` overwrites Android's `subColor` "Cream" with the iPhone's own colour. The vault hash then changes and iOS stamps itself newer, so Cream is reset on Android. |
| Auto-sync when the app opens (15 min) and a status note | `syncIfDue`, sets "Sync file: <error>" on failure | Partly | `SyncFile.swift:166` uses `try?` and drops errors. `AppModel.syncNote` (`AppModel.swift:132`) is never shown anywhere. |

### Dipash Connect (devices, remote, Handoff)
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Visible to my devices | Toggle, off by default; listens only while the app is open (`core/connect/Connect.kt`) | Done | `DevicesViews.swift:18`, `ConnectService.swift`. The same Bonjour type `_dipash._tcp` and crypto (`Core/ConnectCrypto.swift`, `ConnectProtocol.swift`) |
| Pair a device (6-digit code, both directions) | "Pair a device" shows a code; "Pair" next to a nearby device asks for it | Done | Also accepts only local addresses (`ConnectService.isLocal`) |
| On this Wi-Fi (nearby list) | Discovery while the screen is open | Done | |
| My devices: Remote, Sync now, Forget, on/off-Wi-Fi dot | Yes | Done | Forget asks for confirmation on iOS. |
| Auto continuity sync | On app open, at most every 15 min, 12 s look, also right after pairing | Done | |
| Remote | Title, progress, play/pause, back/forward by **your seek step**, **−10 min / +10 min**, Stop | Partly | iOS uses fixed ±10 s (`DevicesViews.swift:148,153`, ignoring `seekStep`) and has no ±10 min buttons. It adds a seek slider that Android doesn't have. |
| Handoff: send from the player | "Play on another device" lists paired devices nearby | Done | "Continue on another device" (`PlayerScreen.swift:411,518`) |
| Handoff: receive | Saves the position, stops the local player, card "Starting here in 4…" with Not now / Play now (auto-starts) | Partly | iOS shows an alert that waits for "Continue here" and never auto-starts (`RootView.swift:50`). |
| This device's capabilities shared or shown | `DeviceProfile` (kind, HDR/DV, decoders, screens) | Partly | See "This device" below. |

### Trakt
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Your own Trakt app (Client ID/Secret, checked for 32+ characters) | `feature/settings/TraktScreen.kt`, `core/data/sync/Trakt.kt` | Done | `Core/Trakt.swift`, `DevicesViews.swift:194` |
| Device-code sign-in (Open Trakt, Cancel, waiting) | Yes, then imports | Done | |
| Scrobble start/pause/stop | Yes (Trakt marks watched at 80 %) | Done | `PlayerScreen.swift:224,247` |
| Push watched and watchlist changes | Yes | Done | `AppModel.swift:234,250` |
| Import history and watchlist (on sign-in, every 6 h, "Import now") | Yes | Done | |
| Token refresh a day before expiry; sign out; remove app keys | Yes | Done | Small bug: when a refresh fails, `Trakt.swift:204` signs out but `app.traktUser` isn't refreshed, so Settings still shows "Signed in" until a later refresh. |

### Privacy, diagnostics, this device
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Privacy statement | "No account, no analytics…" with the DNS note | Partly | Shorter footer text |
| Clear library | Removes watchlist **and favourites**, with confirmation | Partly | iOS "Clear watchlist" leaves favourites (`AppModel.swift:347`). |
| Clear watch history | With confirmation | Done | Also clears Recently played |
| Forget remembered tracks, Clear cache *(iOS only)* | — | iOS extra | |
| Diagnostics: Test image loading | Fetches metahub poster, backdrop and still, reports each redirect and the DNS service that answered | Partly | iOS checks Cinemeta, each add-on and each service instead (`SettingsView.swift:362`). There is no artwork or DNS report. |
| This device | What it can play as Android reports it: name/kind, picture (HDR/DV), hardware video decoders, screens | Partly | iOS shows the model, iOS version, app version and storage counts; nothing about playback capabilities. |
| Version footer | "Dipash x · Your Personal Cinema." | Done | |
| Sections remember which are open | Collapsible cards, kept per device | N/A | iOS uses navigation pages. |

### Security and key storage
| Feature | Android | iOS status | Notes |
|---|---|---|---|
| Encrypted secret store | AES-256-GCM, key in the Android Keystore, in-memory cache (`core/security/SecretStore.kt`) | Done | Keychain `AfterFirstUnlockThisDeviceOnly` (`Core/Secrets.swift`). It has no cache, so every read goes to the Keychain (speed only). |
| Same secret names everywhere; which ones move | `PortableSecrets.vault` / `setupOnly` | Done | The same lists, plus migration of older iOS names (`Portable.swift:5-35`) |
| Keys never in backup files | Yes | Done | |

### Other likely iOS bugs found (also noted above)
1. `UI/AppModel.swift:365-375`: the backup file is in an iOS-only format. Android can't restore it, and it always includes add-on URLs, which can contain keys.
2. `UI/AppModel.swift:390-396`: restoring an iOS backup replaces the library and all settings instead of merging them.
3. `Core/Portable.swift:122`: an Android subtitle colour the iPhone doesn't have (Cream) is overwritten, and the key vault then spreads that back to Android.
4. `App/EncryptedDns.swift:16`: encrypted DNS is *required*, with no fallback to the phone's DNS and no exception for home-network names. Android falls back.
5. `Core/SyncFile.swift:166` and `UI/AppModel.swift:132`: auto-sync errors and notes are never shown.
6. `UI/DevicesViews.swift:148,153`: the remote ignores the seek-step setting.
7. `Core/Trakt.swift:204`: when the token can't be refreshed the app signs out, but the UI isn't updated.
8. Defaults that differ from Android: next-episode countdown on (Android off), subtitles regular (Android bold), fallback audio None (Android Hindi), headphone surround instead of downmix-on.
9. Android-side bug seen on the way: `core/data/sync/Backup.kt` `restore()` rebuilds `SubtitleStyle` from size, colour and edge only. Every restore, and every vault settings apply, resets font, box, height, weight and spacing to their defaults.


