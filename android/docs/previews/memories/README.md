# Memories: design previews, round 2 (sample data)

Rendered by `MemoriesPreviewShotsTest` from the screens in `feature/memories`. The films, people, numbers and lines are made up, and the pictures are generated sample art (sky, sun and hills; simple portraits). None of it is real artwork. The plain "No Signal" panel and the "1:28:40" frame show the designed fallback when a title has no poster or a moment has no picture.

Round 2 (after the key window's review): a real picture opens the page, fading into it, with the posters' colour glowing behind the year. Posters are larger, and three films get a magazine spread. First and last are proper posters, the longest film is a wide backdrop, moments have their frames and people have photos. A title shows once, posters in a row are the same height, the calendar sits on one baseline, times under an hour read "41:33", and the tall card gives the picture more room.

- `memories_year3_*`: 3 films (dark, light, Journal Paper, TV).
- `memories_year60_*`: 41 films and 74 episodes (dark, Journal Paper, TV).
- `memories_cover_*`: the cover over a very bright and a very busy picture (Paper, dark, light): a scrim of the page's colour keeps the type readable.
- `memories_cards_*`: Moment cards, tall and square (dark; light without a picture, one with the line left out; Journal Paper).

Round 2b: the cover type sits on a scrim in every look; three films on a phone end in one line (the big poster is as tall as the two beside it); on TV, three films fill the row as wide pictures.

## Your Year in Film, built (real screens)

`memories_real_*` are the screen the app opens (`YearScreen`), fed by the real calculator (`YearCalc`) from a sample year of watch history: 23 films, 16 episodes of 2 shows, two saved moments and three favourites. A half-watched film and a film marked watched by hand are in that history and aren't counted. The art is still generated sample art.

- `memories_real_year_dark`, `_light`, `_journal_paper`: the whole page.
- `memories_real_year_tv`: on TV (Journal).
- `memories_real_year_nokey_offline`: no TMDB key and no genres looked up yet. There are no genre or people chapters, and the page says what a key would add.
- `memories_real_year_episodes_only`: a year of episodes only.
- `memories_real_year_empty`: nothing finished yet.
- `memories_real_year_large_text`: the phone's text at 160%.
- `memories_home_card_*`: the Home card (December and January) and the Collection entry (all year), dark and Journal Paper.

## Cover, round 3

The picture fills the cover again. On a phone the cover is taller (560 dp), and its upper 55% is the clear picture; the scrim starts just above the kicker. On TV the scrim fades in from the left behind the type, and the right of the picture stays clear. The scrim's strength comes from how bright the picture is behind the type (its brightest tenth, so busy pictures count as bright). It is the lightest that keeps the kicker and type at 4.5:1. A dark picture gets a light scrim; a bright or busy one, a strong one. In these previews the tone is read from the drawn picture, as the app reads a real cover.

- `memories_cover_dark_picture`, `_busy_dark`, `_bright_dark`, `_bright_paper`, `_busy_light`: phone.
- `memories_cover_tv_bright`, `_tv_busy`, and `memories_year3_tv`: TV (bright, busy, dark).

The round 1 files `memories_year3_journal.png` and `memories_year60_light.png` are gone.

## Moment cards, built

`memories_sheet_*` are the sheet that opens from a moment in Collection → Moments (the share icon). `MomentCardShareTest` renders it; the frame is a generated plain picture.

- `memories_sheet_phone_tall`: a film with its frame, the line and the note.
- `memories_sheet_phone_nopicture_journal`: an episode with no frame or poster, so the time is the picture (Journal Paper).
- `memories_sheet_phone_safestory`: Safe Story Mode on. The episode's name is left out and the words start switched off.
- `memories_sheet_tv`: on TV, the card with no Share button (Close only).
- `memories_card_shared_square`: the file a Share actually produces (1080 × 1080 PNG), here with the words switched off.
