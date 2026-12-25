# Android phone → iPhone: what the iPhone still lacks

Checked on 25 December 2026, by reading the code of both apps side by side (Android 2.13.17, iPhone 0.12.0 build 30).
Nothing here was run on a phone. This replaces the old table (still in git history before this commit), which
listed about 140 things as missing that the iPhone has had for a while.

**In short:** almost everything up to Android 2.13.13 is on the iPhone. What's missing is mostly what Android got
after the iPhone's 0.12.0 (2.13.14–2.13.16: Organise Home rows, Stream filters, Smaller file, Memories, Discovery),
plus a handful of older player and subtitle tools. Batch 1 closed Memories, batch 2 Home and Discovery (sections 1–2) and
batch 3 most of Sources and one-tap (section 3) with Smaller file and Choose another source (section 4), and batch 4
the player when things go wrong and the subtitle tools (section 4).

Status words: **Missing**, **Partly** (what differs is said), **Not possible** (a concrete iOS or VLC limit is named).
Phones only, except the "iPhone → Apple TV" section near the end; see also the Apple TV sections of DEVELOPMENT_STATUS.md.

## 1. Home and Discovery (Android 2.13.14–2.13.16)
Mostly closed by the iPhone catch-up batch 2 (after 0.12.0, not built yet; see DEVELOPMENT_STATUS.md). What still differs:

| Feature | iPhone | Note |
|---|---|---|
| Ready-made rows asked again when the network returns | Partly | Asked again on refresh, a key added, or Home back in front; no network watcher on Home |
| Artwork fetched ahead (Home and Discover) | Missing | |
| "Save a memory of …?" card on Home | Partly | iPhone shows it on the title page only |
| Poster "flies" to the title page | Missing | Cosmetic |
| Rating badges shrink to fit before scrolling | Partly | iPhone scrolls at once |

Done in batch 2: Organise Home rows (move, rename, hide/show, reset; link at the end of Home and in Appearance); hidden
rows not fetched and the add-on limit counting shown rows; `homeRows` in backups and Send my setup both ways (unknown
row ids kept); the Year card as a movable row; ready-made rows (9 Cinemeta, 6 TMDB, off by default, daily cache, no
repeats, needs-key card) and Popular films from your country; One film tonight replacing Tonight's pick, no repeats
between banner, tonight and rows, the Journal's day feature as the first banner title; Journal Home following the
order with the One film tonight and ready-made blocks; TMDB-only titles opening from TMDB's details (title pages,
person pages, Discover); rows appearing one by one with the 1.5 s TMDB-trending limit; logo tinted when it's too dark
(or light) for the page. Apple TV: done in the TV Home batch (see "iPhone → Apple TV").

## 2. Memories (Android 2.13.x Memories 1–3)
Closed by the iPhone catch-up batch 1 (after 0.12.0, not built yet; see DEVELOPMENT_STATUS.md). Moved to "Done" below
the table; what still differs:

| Feature | iPhone | Note |
|---|---|---|
| A moment replays the same release | Partly | Same file (8 s wait) and the year are used; Android's "this file is 3 min longer/shorter" note in the player isn't ported. Local-file moments still show an alert |
| Your Year in Film page | Partly | No cover scrim tuned to the picture's brightness (always Android's strong scrim) and no poster-colour glow behind the cover |

Done in batch 1: saved moments in Back up to a file (optional pictures with the size, "N left out" note) and in Send my
setup (pictures up to 4 MB), both directions, Android's merge rules; the `finishes` record (recorded when playback
finishes, carried in backups, setup and the sync file); moments keep release and year; Moment cards (Tall/Square, words
switch, Safe Story Mode, PNG through the share sheet); Your Year in Film page, Library entry and the Dec/Jan Home card
(classic and Journal Home); Favourites and Moments empty states and the Watchlist empty state's Discover button. Apple TV:
done in the TV memories batch (see "iPhone → Apple TV").

## 3. Sources and one-tap (Android 2.13.14)
Mostly closed by the iPhone catch-up batch 3 (after 0.12.0, not built yet; see DEVELOPMENT_STATUS.md). What still differs:

| Feature | iPhone | Note |
|---|---|---|
| SMB shares | Missing | Licence concern with the SMB library; VLC can play smb:// itself, so it may be possible |
| Download progress notification | Partly | iOS has no ongoing notification like Android's; the iPhone posts one when a download finishes or stops while Dipash isn't on screen |
| Request headers beyond User-Agent and Referer | Not possible | VLCKit can't send them |

Done in batch 3: Stream filters (words to hide, words to put first incl. language flags, largest file Any/2/4/8/15 GB
with the season-pack rule) applied to one-tap, prepared links, downloads and the source list with "N sources hidden by
your filters · Show them/Hide them" and the "filters hide every file" line; device-only as on Android; the old one-tap
Largest file (5/8 GB) folded into it. Subtitles that come with an add-on stream (in the player's subtitle list). A short
"not available" clip counted as a failed source. Also from 2.13.2: links an add-on doesn't mark ready aren't taken as
ready, "uncached" isn't read as cached, and a season pack's size over 10 GB no longer hides an episode. From the player
table (section 4), removed there: Choose another source (Tools → Choose another source; Android has it on the Smaller
file page and the problem panel) and Smaller file with the "Keeps stopping to load · Smaller file?" prompt (added
subtitle files go back on after a switch; no subtitle re-sync, as the iPhone has no auto-sync). Apple TV: Stream filters (Settings →
Streaming), the source list's "hidden by your filters" line, Smaller file and the prompt done in the TV sources batch
(see "iPhone → Apple TV").

## 4. Player
| Feature | iPhone | Note |
|---|---|---|
| Subtitle auto-sync to the dialogue, Sync now, Undo | Missing | Hard with VLC (no access to decoded audio); Sync by ear is there |
| Live subtitle style beyond size | Partly | Colour, edge, box, position need "Apply now" (reopens the video) |
| Subtitles move up while controls show | Not possible (now) | VLCKit sets the margin only when a video opens |
| Repeat last line with a subtitle inside the video | Partly | VLC can't hand over built-in lines: back 5 s there; exact with an added file |
| "playing …" line: HDR and Mbps | Partly | VLCKit gives no colour transfer; its input rate is download speed |
| Online subtitles: TMDB-only titles, file name sent for release matching | Missing | |
| Volume swipe changes the system volume | Partly | iPhone changes VLC's volume |
| Swipe down: Lock rotation / PiP | Partly | iPhone offers Hide or Close |
| Surround to stereo with clear dialogue; loudness with a limiter | Partly | Headphone virtualiser; plain volume boost |
| Skip silence | Not possible (now) | VLC has no such filter |
| Decoder switch; Dolby Vision "sound only" panel | Missing | DV-only files are already kept out |
| Frame Explorer "Save frame" to Photos | Partly | Share sheet only |
| Who's in this → open their page in the app | Partly | Shown inside the player |
| Second screen shows only the video | Partly | iPhone mirrors |
| PiP on/off setting | Partly | Always on |
| Line spacing | Not possible | VLC's text renderer |

Done in batch 4: retry a dropped connection (2–30 s, at once when the network returns; a dead link is told apart by
asking the server once, since VLC doesn't say why); the problem panel (Try again / Choose another source / Open in
another player / Close, Android's reasons); Open in another player (VLC, Infuse, Outplayer, nPlayer, installed ones
only, plain web links only); Load a subtitle file; online subtitles inside the panel with "Ask again" and plain reasons;
the best online subtitle added quietly; Repeat last line; hold to keep seeking; chapter ticks; the stream and "playing"
line; "Resuming at"; Playback info "Chosen"; Night mode in the player (Apply now); watched at 90 %.

## 5. Settings, sync, devices
| Feature | iPhone | Note |
|---|---|---|
| Subtitle box colour, box darkness slider, height slider, Raised edge; Android defaults (bold, 8 %) | Partly | |
| Dubbed fallback default `en,hi` | Partly | iPhone default is empty |
| Test key buttons (TMDB, OpenSubtitles) | Partly | Checked on Connect instead |
| Handoff starts by itself ("Starting here in 4…") | Partly | iPhone asks with an alert |
| Restore: `moments`, `finishes`, `homeRows`; 64 MB cap | Done | Batch 1 and 2 |
| Frame meter; "what this device can play"; provider line | Missing/Partly | Minor |

## iPhone → Apple TV
What the Apple TV app still lacks next to the iPhone, by batch (checked 25 December 2026). **Done in the TV player
batch:** Night mode with Apply now, chapter ticks, the stream and "playing" line, Playback info with "Chosen" and Stats
on screen, Repeat last line (a row; no long press), online subtitles inside the panel with the quiet auto-add, Choose
another source as a Tools row, Who's in this with person pages. **Done in the TV Home batch:** Organise Home rows
(Settings → Appearance and the "Your Home" card, both TV Homes follow the order), the ready-made rows and the country
list, One film tonight, TMDB-only titles opening from TMDB's details, ready-made rows loading as they come near the
screen, logo contrast. **Done in the TV sources batch:** Stream filters (Settings → Streaming) and the "N sources hidden by
your filters · Show them" line in the TV source list, Smaller file in Tools, the "Keeps stopping to load · Smaller
file?" prompt (a click presses it while it shows, as on Android TV). **Done in the TV memories batch:** Your Year in
Film page, its Home card on both TV Homes and its row in Organise Home rows (same `year` id as the phone), the Library
entry, each Library shelf's empty state (and a Moments row), a moment shown as its card.

| Feature | Apple TV | Note |
|---|---|---|
| Featured as a row in Organise Home rows | Not on TV | On Apple TV those titles are the banner at the top of Home, not a row |
| Your Year in Film cover: scrim tuned to the picture, poster glow | Partly | As on the iPhone: always Android's strong scrim |
| Favourites: a heart on title pages | Missing | Favourites come from the phone with Set up from your phone; the empty shelf says so |
| Themes, looks and dice; language settings; OpenSubtitles, Trakt, MDBList keys; One-tap order; Send my setup | Missing | Older settings batch |
| Repeat last line by holding a remote button | Partly | A row in Subtitles and Tools |
| Moment cards | Partly | Shown large on the screen ("Show as a card"); tvOS has no share sheet, so no PNG is made or shared |
| Open in another player | Not possible | No dependable way on tvOS to hand a link to another app |
| Load a subtitle file | Not possible | No file picker on tvOS |
| Frame Explorer, Ask the Movie, Controls page | Not on TV | Touch and on-device-model features of the iPhone player |
| Download-finished notification, file backup | Not possible | No downloads or Files on the TV |

## What is already the same (checked)
Search and browse filters, moods, decades, languages, best of; the Watch tab; the whole sources screen with badges,
add-on chips, notices and long-press Download; one-tap rules, timing, prepared links, binge match, wrong-film checks;
add-ons and install links; Real-Debrid, TorBox, AllDebrid, Premiumize; Jellyfin, Emby, Plex, WebDAV, M3U and TV guide;
downloads; the hero, Continue Watching, Continue Series, Because you watched, Picked for you and the other Home rows;
the title page, episodes, Universe, Rabbit Hole, person pages; the Cinema Journal and Beyond the Frame; themes and dice;
controls, gestures, speed, audio tools, Find a line, Who's who, moments, Time Machine, A-B, sleep timer, skip intro,
next episode, PiP, lock screen, casting; the passport, capsules and Museum; backups (Android format), Send my setup,
sync file, Trakt, devices and the remote.
