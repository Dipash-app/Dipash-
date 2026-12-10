# Plan: a faceless-video editor inside Pip Studio (not built yet)

**Owner's choices**:
- Grow Pip Studio rather than make a new app.
- Sources: the phone's gallery and files, free stock libraries, pasted web links, and suggestions from the script.
- First version: a timeline with voice-over, effects and motion, text and captions, and music and sound.

## How it works for you

A new kind of project, **Edit a video**, sits next to the current **Animated (Pip)** one. The work goes script first:

1. **Script and voice**: paste the script, then record the voice-over in the app (one take, or redo a single sentence) or import it. Caption sync, which already works, finds when each sentence is spoken.
2. **A slot for every sentence**: the timeline is laid out from your narration, so each sentence or group of sentences gets a picture or clip that lasts exactly as long as you speak it.
3. **Fill the slots**:
   - **Suggestions from the script**: for each sentence the app picks search words (with the on-phone AI if it's set up, otherwise from the sentence's key words) and shows matching free stock photos and clips. Tap one to use it.
   - **Your phone**: photos, screenshots, clips, and your Sci-Loops images.
   - **Stock search**: Pexels and Pixabay photos and videos, searched inside the app.
   - **Pasted links**: direct image links are saved with a note of where they came from. Videos from YouTube, Instagram and similar sites aren't downloaded, because their terms forbid it.
   - **Pip scenes**: any slot can be an animated Pip scene instead.
4. **Polish**:
   - Slow zoom and pan on pictures (on by default).
   - Transitions: cut, fade, slide, zoom, wipe.
   - Filters, including a cream "paper sketch" look that matches your channel.
   - Clip speed, trimming, and the volume of a clip's own sound.
   - Text: titles, labels, arrows and circles to point at things, a quick zoom punch, and auto-synced captions in your styles.
   - Music: background music from your files that automatically gets quieter while you speak, plus sound effects.
5. **Export and publish**: render the MP4, make the thumbnail and upload to YouTube with what already exists. Credits for stock media are added to the description automatically.

## The timeline

- **Picture track**: images, video clips, Pip scenes and colour or title cards.
- **Overlay track**: text, arrows, stickers and picture-in-picture.
- **Voice track**: your voice-over takes.
- **Music track**.
- **Sound effects track**.

Tap a clip to trim it, change its effect, replace it or move it. Pinch to zoom the timeline. Undo and redo throughout.

## How it's built

- **Media3 Transformer and CompositionPlayer**: Google's Android video toolkit for joining clips, effects, overlays, mixing audio and exporting with the phone's hardware encoder. It also gives a smooth preview of the edit. This is faster and more reliable than extending the puppet renderer to decode video.
- **Pip scenes**: rendered to clips with the existing renderer, then placed on the timeline.
- **Stock libraries**: Pexels and Pixabay need free API keys. You'd create them on their websites and enter them in Settings, never in chat; they're stored privately on the phone. Their attribution rules are followed.
- **Projects keep everything they use**: downloaded media is stored in the project with its source and licence note, so a video can always be re-rendered.

## Build order (each step is a usable app)

1. Timeline, gallery import, voice-over recording, slots from the narration, zoom and pan, transitions, captions, preview and export.
2. Stock search, suggestions from the script, pasted links, automatic credits.
3. Music with automatic quieting under speech, sound effects, text, arrows and stickers, filters including the paper look.

## Limits

- Rendering 5–7 minutes of video clips at 1080p on the phone takes a while. My guess is about the length of the video, or a bit more.
- Suggestions are only as good as the search words. You can always type your own search.
- Free stock libraries have limits on how many searches you can make each hour. That's plenty for one person making videos.
