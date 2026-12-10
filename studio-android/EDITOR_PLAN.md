# Faceless Studio: blueprint (V1 built, see DEVELOPMENT_STATUS.md; V2 and V3 not built)

**Owner's choices**:
- **Platform**: the Android phone (Galaxy S24 Ultra); Pip Studio grows into this.
- **AI**: free sources only, no paid AI.
- **First version**: a voice-first rough cut.

Philosophy: the app does the tedious groundwork (finding visuals, placing them on the right sentence, timing, transitions, captions, music), and every automatic choice stays editable.

## V1: Voice-first rough cut

### 1. Script and narration (the voice studio)
- Paste or write the script. It's split into sentences and paragraphs (already built).
- Record in the app one paragraph at a time, or import MP3, WAV or M4A.
- Re-record a single sentence: only that part of the timeline moves, and everything after it shifts to fit.
- **Clean-up**, all on the phone: trim long silences (you choose how much), reduce background hiss, and even out the volume.
- **Caption sync** finds when every word and sentence is spoken (already built and tested on the phone).

### 2. The visual hunter (free sources)
| Source | What | Key |
|---|---|---|
| Pexels | Photos and stock video (B-roll) | Free key |
| Pixabay | Photos, illustrations and video | Free key |
| Wikimedia Commons | Historical photos, maps and documents | No key needed |
| Unsplash | High-quality photos | Free key |
| Your phone | Photos, clips, screenshots, your own art | — |
| Pasted links | Direct image links, saved with their source | — |

- **Search words for each sentence**: names, places, years, and the important nouns and verbs. If Gemma is installed, it's also asked for two or three search phrases about what the sentence *means*, which goes beyond plain keywords.
- **5–10 options per sentence**, searched across all the sources at once. They're ranked by how well their tags match the sentence, their quality, and fit for the frame. Historical sentences (years, names) look in Wikimedia first; scenery and actions look in stock video first.
- **Variety**: the picks avoid repeating the same kind of image, mixing photos and video, wide shots and close-ups.
- **Source record for every asset**: link, creator, licence, attribution text, download date, and whether changes are allowed.
- **Licence check before export**: anything unclear or restricted is flagged. Credits are added to the YouTube description automatically.

### 3. Storyboard
- Every sentence or group of sentences becomes a card with its time, the chosen visual, and a status of matched or needs review.
- **One scene, ten alternatives**: open a card to compare the other options, and search again with your own words.
- Drag to reorder, merge or split scenes, or use an animated Pip scene for any card.

### 4. Rough-cut timeline (an editor, not a slideshow)
- **Tracks**: V1 main footage, V2 overlays and picture-in-picture, T1 text and titles, A1 voice-over, A2 music, A3 sound effects.
- **Editing**: split, trim, extend, crop, move, replace, clip speed, and the volume of a clip's own sound.
- **Undo and redo, plus saved versions**: nothing is flattened until export.
- **Motion and effects**:
  - Slow zoom and pan on photos, chosen from the scene's mood (mystery → slow push-in; discovery → reveal; tragedy → restrained).
  - Transitions: cut, fade, dip to black, slide, zoom, flash.
  - Film grain, vignette, black-and-white and sepia for archive footage, and the cream paper look.
- **Captions**: word highlight, karaoke and sentence styles, Hindi and English, safe-zone placement. Caption "personalities" (Documentary, Cinematic, Educational, Minimal, Energetic) apply a complete style in one tap.
- **Music**: import tracks you downloaded (for example from the YouTube Audio Library). Music automatically gets quieter while you speak. Sound effects come from your files and Pixabay.
- **Smooth preview**: Google's Media3 video toolkit.

### 5. Export and publish (already built)
Render 1080p MP4 using the phone's hardware encoder, make thumbnails, then fill in the title, description (with chapters and credits) and tags and upload to YouTube, with scheduling.

## V2: Smarter studio
- **Find better visuals**: replace a photo with a matching video clip; durations stay locked to your voice.
- **Dead-air check**: flags still images left too long, repeated visuals, and gaps in the narration.
- **Documentary graphics**: date counters, location markers on maps, newspaper-headline reveals, number counters, simple charts.
- **More sources**: Internet Archive and more map sources.
- **Shorts from a long video**: reframe it to 9:16 and pick the highlights.
- **Assistant director with Gemma**: requests like "make this scene more dramatic" or "give me five alternatives", applied only after you approve.

## V3: Dream studio
- **Parallax**: stills that look 3D.
- **Removal tools**: green-screen removal, masking and blur.
- **Character studio**: your Pip and his cast across series, with memory of each character.
- **Bigger AI**: research from a topic and AI images, if paid AI is ever allowed.

## Honest limits
- **No paid AI**: matching sentences to visuals uses search words and the small offline model, so some scenes will need you to pick another option. Researching a topic from scratch isn't possible this way.
- **Phone screen**: the timeline on a phone is usable but tighter than on a computer.
- **Render time**: a 5–7 minute video with many clips probably takes about as long as the video, maybe a bit more, at 1080p.
- **Search limits**: stock libraries cap searches per hour (Pexels allows about 200), which is fine for one creator.

## Build order inside V1
1. Voice studio (paragraph takes, re-record a sentence, clean-up) and the media library with source records.
2. The visual hunter (Pexels, Pixabay, Wikimedia, Unsplash, phone, links) with search words and ranking.
3. Storyboard with alternatives.
4. Media3 timeline editor: tracks, editing, motion, transitions, captions, music that quiets under speech, preview, export and the licence check.
