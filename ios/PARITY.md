# Android phone → iPhone: what the iPhone still lacks

Checked on 25 December 2026, by reading the code of both apps side by side (Android 2.13.17, iPhone 0.12.0 build 30).
Nothing here was run on a phone. This replaces the old table (still in git history before this commit), which
listed about 140 things as missing that the iPhone has had for a while.

**In short:** almost everything up to Android 2.13.13 is on the iPhone. What's missing is mostly what Android got
after the iPhone's 0.12.0 (2.13.14–2.13.16: Organise Home rows, Stream filters, Smaller file, Memories, Discovery),
plus a handful of older player and subtitle tools.

Status words: **Missing**, **Partly** (what differs is said), **Not possible** (a concrete iOS or VLC limit is named).
Phones only; TV is in `DipashTV` and the Apple TV sections of DEVELOPMENT_STATUS.md.

## 1. Home and Discovery (Android 2.13.14–2.13.16)
| Feature | iPhone | Note |
|---|---|---|
| Organise Home rows: move, rename, hide/show, reset; link at the end of Home and in Appearance | Missing | iPhone Home order is fixed (HomeView.swift) |
| Hidden rows aren't fetched; add-on row limit counts only shown rows | Missing | Comes with Organise |
| Home layout (`homeRows`) carried in backups and Send my setup | Missing | iPhone ignores the key |
| Ready-made rows (9 Cinemeta, 6 TMDB; off by default; daily cache; no repeats) | Missing | |
| Popular films from your country (phone region, country picker) | Missing | |
| One film tonight (from your watchlist/favourites, unwatched, same film until 5 am, Another ×3, Play) | Partly | iPhone still has the older "Tonight's pick" (top-rated by day) |
| No film repeated between banner, One film tonight and rows | Partly | iPhone only checks banner against pick and rows |
| Journal Home: One film tonight block, ready-made rows, user's row order | Missing | The Year card is there since batch 1 |
| Opening TMDB-only titles (no IMDb id) | Partly | iPhone says "isn't in the catalog yet"; ready-made TMDB rows need this |
| Rows appear one by one; 1.5 s limit on TMDB trending | Missing | iPhone waits for all five feeds |
| Artwork fetched ahead (Home and Discover) | Missing | |
| Logo tinted when it's too dark for the page | Missing | Matters with light themes |
| "Save a memory of …?" card on Home | Partly | iPhone shows it on the title page only |
| Poster "flies" to the title page | Missing | Cosmetic |
| Rating badges shrink to fit before scrolling | Partly | iPhone scrolls at once |

## 2. Memories (Android 2.13.x Memories 1–3)
Closed by the iPhone catch-up batch 1 (after 0.12.0, not built yet; see DEVELOPMENT_STATUS.md). Moved to "Done" below
the table; what still differs:

| Feature | iPhone | Note |
|---|---|---|
| A moment replays the same release | Partly | Same file (8 s wait) and the year are used; Android's "this file is 3 min longer/shorter" note in the player isn't ported. Local-file moments still show an alert |
| Your Year in Film page | Partly | No cover scrim tuned to the picture's brightness (always Android's strong scrim) and no poster-colour glow behind the cover |
| Year in Film Home card in Organise Home rows | Missing | Comes with Organise Home rows (batch 2); the card is already a self-contained row (`YearHomeRow`) |

Done in batch 1: saved moments in Back up to a file (optional pictures with the size, "N left out" note) and in Send my
setup (pictures up to 4 MB), both directions, Android's merge rules; the `finishes` record (recorded when playback
finishes, carried in backups, setup and the sync file); moments keep release and year; Moment cards (Tall/Square, words
switch, Safe Story Mode, PNG through the share sheet); Your Year in Film page, Library entry and the Dec/Jan Home card
(classic and Journal Home); Favourites and Moments empty states and the Watchlist empty state's Discover button.

## 3. Sources and one-tap (Android 2.13.14)
| Feature | iPhone | Note |
|---|---|---|
| Stream filters: words to hide, words to put first, largest size; applied to the list, one-tap, prepared links, downloads | Missing | iPhone has only a 1–10 GB cap for one-tap |
| "N sources hidden by your filters" with Show/Hide | Missing | Comes with filters |
| Subtitles that come with an add-on stream | Missing | Addons.swift doesn't read them |
| Short "not available" clip counted as a failed source | Missing | |
| SMB shares | Missing | Licence concern with the SMB library; VLC can play smb:// itself, so it may be possible |
| Download progress / finished notification | Missing | |
| Request headers beyond User-Agent and Referer | Not possible | VLCKit can't send them |

## 4. Player
| Feature | iPhone | Note |
|---|---|---|
| Retry a dropped connection (2–30 s, at once when the network returns) | Missing | iPhone relinks or gives up on any VLC error |
| Problem panel: Try again / Another source / Other player / Close | Partly | iPhone shows "Can't play this · Close" |
| Choose another source from inside the player | Missing | |
| Smaller file (lighter copy at the same moment) and "Keeps stopping · Smaller file?" | Missing | |
| Open in another player | Missing | Possible with URL schemes |
| Load a subtitle file from the phone | Missing | Possible (file importer + addSubtitle) |
| Best online subtitle added quietly when none is in your language | Missing | |
| Online subtitles inside the panel, asked 1.5 s after start, plain reasons | Partly | iPhone uses a separate sheet |
| Subtitle auto-sync to the dialogue, Sync now, Undo | Missing | Hard with VLC (no access to decoded audio); Sync by ear is there |
| Repeat last line | Missing | |
| Subtitles move up while controls show | Missing | VLC fixes the margin at start |
| Live subtitle style beyond size | Partly | Colour, edge, box, position need "Apply now" (reopens the video) |
| Hold back/forward to keep seeking; chapter ticks on the timeline | Missing | |
| Source and "playing 1080p HDR…" line on screen; "Resuming at 12:34" note | Missing | Only in Playback info |
| Playback info "Chosen" (who picked the stream and why) | Missing | |
| Volume swipe changes the system volume | Partly | iPhone changes VLC's volume |
| Swipe down: Lock rotation / PiP | Partly | iPhone offers Hide or Close |
| Night mode switched in the player | Partly | Settings only |
| Surround to stereo with clear dialogue; loudness with a limiter | Partly | Headphone virtualiser; plain volume boost |
| Skip silence | Not possible (now) | VLC has no such filter |
| Decoder switch; Dolby Vision "sound only" panel | Missing | DV-only files are already kept out |
| Frame Explorer "Save frame" to Photos | Partly | Share sheet only |
| Who's in this → open their page in the app | Partly | Shown inside the player |
| Second screen shows only the video | Partly | iPhone mirrors |
| Watched at 90 % | Partly | iPhone needs 95 % (or the last 5 %, at most 10 min) |
| PiP on/off setting | Partly | Always on |
| Line spacing | Not possible | VLC's text renderer |

## 5. Settings, sync, devices
| Feature | iPhone | Note |
|---|---|---|
| Subtitle box colour, box darkness slider, height slider, Raised edge; Android defaults (bold, 8 %) | Partly | |
| Dubbed fallback default `en,hi` | Partly | iPhone default is empty |
| Test key buttons (TMDB, OpenSubtitles) | Partly | Checked on Connect instead |
| Handoff starts by itself ("Starting here in 4…") | Partly | iPhone asks with an alert |
| Restore: `moments`, `finishes`, `homeRows`; 64 MB cap | Partly | Everything else merges as on Android |
| Frame meter; "what this device can play"; provider line | Missing/Partly | Minor |

## What is already the same (checked)
Search and browse filters, moods, decades, languages, best of; the Watch tab; the whole sources screen with badges,
add-on chips, notices and long-press Download; one-tap rules, timing, prepared links, binge match, wrong-film checks;
add-ons and install links; Real-Debrid, TorBox, AllDebrid, Premiumize; Jellyfin, Emby, Plex, WebDAV, M3U and TV guide;
downloads; the hero, Continue Watching, Continue Series, Because you watched, Picked for you and the other Home rows;
the title page, episodes, Universe, Rabbit Hole, person pages; the Cinema Journal and Beyond the Frame; themes and dice;
controls, gestures, speed, audio tools, Find a line, Who's who, moments, Time Machine, A-B, sleep timer, skip intro,
next episode, PiP, lock screen, casting; the passport, capsules and Museum; backups (Android format), Send my setup,
sync file, Trakt, devices and the remote.
