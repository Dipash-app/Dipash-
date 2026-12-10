# Pip Studio: development status

Last updated 2026-12-10. Phase 1 of [BLUEPRINT.md](BLUEPRINT.md).

## Works and was tested

- **Projects**: create, edit and delete; autosave.
- **Script parsing**: speakers (`NAME:`), continuation lines, stage directions, paragraphs. Covered by unit tests.
- **Audio import**: any format ffmpeg reads. The studio keeps your original file.
- **Caption sync** (forced alignment, built in, no cloud): tested on synthetic English speech with known timings, where the median error was 9 ms and the mean 21 ms. Hindi was tested with an eSpeak voice. Accuracy on real human recordings hasn't been measured yet.
- **Lip-sync**: Rhubarb, with English dictionary and Hindi phonetic modes. Without Rhubarb, a simpler mouth animation is used.
- **Caption styles**: word highlight, karaoke, sentence, pop, and off. Fonts, size, position, colours and per-speaker colours can be changed. Captions export as SRT and VTT. Devanagari renders correctly.
- **Characters**: 4 built-ins plus a character designer with live previews of expressions, actions and mouths.
- **Scene planner (built-in)**: backgrounds, cast, props, camera, gestures and listener reactions. You can edit and lock any scene, then re-plan the rest.
- **Rendering**: an MP4 (H.264 with AAC) in 16:9 or 9:16. A 54-second demo took about 2 minutes on 4 CPU cores, about 2.3× real time.
- **Thumbnails**: 3 layouts (1280x720 JPG); you pick one.
- **Web app**: works on phones and installs as an app. Screenshots were checked on a Pixel 7 size.

## Built but not tested live

- **YouTube upload** (sign-in, upload with progress, thumbnail, schedule, made-for-kids): written against the YouTube Data API v3. It hasn't been run against a real channel because it needs your Google OAuth client.
- **Claude scene planner**: optional, and it falls back to the built-in planner on any error. It hasn't been run against the live API because no key has been set.

## Placeholders (labelled as such in the app)

- **Robot voice**: an eSpeak test voice for trying the studio without a recording. It's marked as a placeholder in the project. There's no real text-to-speech provider yet.

## Not built yet (Phase 2 and later)

- AI-generated character art; importing Pip's master sheet to refine the rig
- Music, sound effects and ducking
- Automatic Shorts cut-downs from long videos
- A timeline editor
- 3D characters
- Accounts for more than one user
- Hosting: not decided. Today it runs anywhere Node runs, or in Docker.

## Known limits

- Rendering is CPU-heavy. One render runs at a time per kind, per project.
- Jobs live in memory. Restarting the server cancels running renders.
- The aligner expects the audio to follow the script. Ad-libs or skipped lines lower the accuracy around them.
