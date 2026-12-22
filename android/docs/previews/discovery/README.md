# Discovery previews

Sample titles and generated scenery, not real artwork. The early drafts were removed once the rows were built.

## Ready-made rows, built

`discovery_ready_*` are the real Home screens with three rows added (Top-rated comedies, Under 90 minutes without a TMDB key, Top-rated science fiction). `ReadyRowsShotsTest` renders them, with sample titles and generated scenery saved as poster files.

- `discovery_ready_phone_dark`: the classic Home.
- `discovery_ready_phone_paper`: the Journal (Paper).
- `discovery_ready_tv`: TV Home, using the standard TV row.
- `discovery_ready_organise_nokey`: the list of ready-made rows in Organise Home rows, without a key ("Add, needs key").

## Popular films from your country

`discovery_ready_country_phone` and `discovery_ready_country_tv` show the row set to India; `discovery_ready_country_organise` shows its Organise entry with the country, the plain note on what TMDB popularity means, and Change.

## One film tonight

`discovery_tonight_phone_dark`, `discovery_tonight_phone_paper` (Journal), `discovery_tonight_tv` and `discovery_tonight_tv_journal` show the film with its reason, Play, Details and "Another (2 left)"; `discovery_tonight_phone_no_another` shows it with none left. `TonightShotsTest` renders them.
