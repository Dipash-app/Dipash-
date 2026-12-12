# Pip Studio for Android: development status

Last updated 2026-12-10. Version 0.1.0.

## Tested

- **Script parsing, caption lines, SRT/VTT and the scene planner**: unit tests, the same cases as the web studio plus Hindi.
- **Alignment maths** (MFCC, DTW, snapping): on synthetic speech with known word times, the median error was 9 ms, the mean 22 ms and the worst word 422 ms, in 0.2 s on a computer. This matches the web studio's aligner.
- **Drawing**: video frames (16:9 and 9:16, every caption style), all four characters' expressions, Pip's actions, and thumbnails including Hindi text were drawn with Android's real graphics engine (Skia, through Robolectric) and checked by eye.
- **Build**: the debug and release (shrunk, 32 MB with the Gemma runtime) APKs build.

## Faceless Studio (V1 of EDITOR_PLAN.md)

Faceless Studio is a second kind of project, **Faceless video**, chosen when you make a new video. It's voice-first: your script and narration first, then visuals found for every sentence, then a real timeline.

- **Voice studio**:
  - Record one paragraph at a time (redo any one), or import a single recording.
  - Long pauses are shortened (you choose the maximum), rumble and background noise are reduced (high-pass filter plus a gentle noise gate), and the volume is evened out.
  - Re-record one sentence: its stretch of narration is replaced, captions re-sync, and the shots follow the words, so everything after it moves on its own.
  - Narration is stored as pieces of takes, so nothing is ever re-recorded or rebuilt by hand.
  - **Long narrations (out-of-memory fix)**: building a 7-minute narration ran a phone out of memory ("Failed to allocate 134217744 bytes"), because the whole recording was held in memory as floats in an array that doubled as it grew. The build now decodes each take once to `.voice-cache/` and joins, filters, gates and levels it in blocks through a work file on disk, so memory stays small at any length. Pause detection measures loudness while decoding, the mix reads the narration WAV without loading the file twice, and the app asks Android for a large heap. A unit test checks that the disk-based build matches the old in-memory build to within 2 steps in 32768 per sample. Not yet re-tested on a phone.
- **Visual hunter**:
  - Searches Pexels (photos and clips), Pixabay (photos and clips), Wikimedia Commons (historical photos, maps and documents; no key needed) and Unsplash (photos; used for "search everywhere" because its free quota is small).
  - **Unsplash alone works**: if Unsplash is the only key, the automatic pass uses Unsplash + Wikimedia with one search per shot. If Unsplash's free limit (50 searches an hour) runs out, the hunt stops, keeps the finished shots and says how many are left; press again an hour later. Unsplash has no video clips, so those shots are photos with motion. Tested with unit tests only (no live Unsplash call from the build machine).
  - Your phone and pasted image or MP4 links work too. YouTube, Instagram, TikTok and Facebook links are refused, because their terms forbid downloading.
  - Search words for each shot come from names, places, years and key nouns, plus phrases from the on-phone AI if it's set up and switched on.
  - Results are ranked by tag match, a suitable source (historical sentences prefer Wikimedia; action words prefer clips), size, shape and licence. The picks across the video avoid repeats and long runs of stills.
  - Every asset keeps its source, creator, licence and note, and the download date.
- **Storyboard**:
  - One shot per sentence. Very short sentences join the previous shot, and long ones split at a comma.
  - Each card shows the matched or needs-review status and a licence warning.
  - The shot sheet has up to 12 alternatives, your own search, phone or link media, camera move, look, transition, zoom and framing, clip start and speed, and split or join.
- **Timeline**:
  - A live preview, with tracks V1 (shots), T1 (text, titles, picture-in-picture, arrows, circles), A1 (voice waveform), A2 (music) and A3 (sound effects).
  - Tap a block to edit it, and add items at the playhead. Everything is anchored to words.
  - Undo and redo, plus named versions you can restore.
- **Renderer**:
  - Photos get slow zoom and pan; "Auto" picks the move from the sentence's mood. Video clip frames are decoded in order.
  - Transitions: cut, cross-fade, dip to black, slide, zoom, flash.
  - Looks: archive (sepia, grain, vignette), black and white, warm, cool, muted, paper sketch, cinematic.
  - Overlays, captions and the channel end card are drawn on top.
- **Soundtrack**: narration, plus music that ducks under speech and fades in and out, plus sound effects, mixed into stereo with a soft limiter.
- **Captions**: one-tap personalities (Documentary, Cinematic, Educational, Minimal, Energetic, Storytelling), then the usual controls.
- **Thumbnails**: three layouts with the video's strongest photo behind bold lettering, the last word in yellow, and an optional handwritten line.
- **Licence check before rendering**: anything that's not clearly fine for a monetised video is listed (non-commercial, no-changes, unknown links). On upload, credits for stock and Commons media go into the description automatically.
- **Keys**: Pexels, Pixabay and Unsplash keys are entered in Settings › Media sources and encrypted with the Android Keystore.
- **Tests**:
  - Unit tests: voice list editing, pause shortening, silence detection, search words, ranking, varied picks, shot layout, the Pexels, Pixabay and Wikimedia reply parsers, licence mapping, credits and ducking.
  - Drawn frames: archive, paper and cinematic looks, cross-fade, lower third, arrow, title card and captions, checked by eye.
  - Every Faceless screen is composed in tests.
- **On a device** (Android 11 emulator, `FacelessTest`): a 42.9 s take was tidied to 39.2 s in 12 pieces. The narration was built and synced, and nine shots were laid out from the sentences, alternating a photo and a test video clip, with a cross-fade, the archive look, a lower-third label and music. The render was a valid MP4 (H.264 plus stereo AAC, both 39.2 s). Frames showed the clip playing with its timecode advancing and looping, the cross-fade, the archive look, the label and the captions. Caption timing fell back to the estimate because the emulator's voice engine had no English voice installed this time.
- **Not tested here**:
  - Live searches: this build machine's network blocks those sites. The parsers are tested against responses shaped like the documented API replies.
  - On a real phone: render speed (the emulator in software mode took 42× the video's length), and how music and sound effects sound.
  - The clip's own sound isn't mixed in yet.

## Sci-Loops style (from the owner's channel art)

- Pip is redrawn to match the channel's drawings: cream paper, warm thin ink, an oversized sweater with a big rolled collar and the hanging red-orange tab, balloon sleeves, soft thick brows, a small "c" nose, stick legs and slippers. There's also a plain bald **Friend** character for crowd and table scenes.
- **New props**: the tangle (scribbled loops around an orange core, slowly churning), thought cloud, orange speech bubble, journal and ringing phone. Words like *worry, overthinking, loop, can't sleep* bring the tangle in. There's also a new empty-room place.
- **Picture scenes**: any scene can use one of the owner's illustrations, with a slow camera move and captions on top. The 16 images the owner shared ship in the app as the Sci-Loops picture library; more can be added from the phone.
- **Thumbnail format**: marker lettering with the last word in an orange shadow, an orange swoosh, a handwritten line ("Can't sleep?"), and Pip with the tangle over his head. A mirrored version and the bold sticker style are also made.
- **End card**: Sci-Loops logo and tagline, Pip and the tangle, for 3.5 s after the narration. It can be turned off per video; the name and tagline can be changed in Settings.
- All of this was drawn with the real graphics engine in tests and checked by eye against the owner's images.

## Tested on Android (emulator, Android 11, Google voice engine)

These were run with `EndToEndTest` on an emulator in slow software mode (no hardware acceleration):

- **Caption sync with the phone's voice**: on 42 s of narration with known word times, the result was "Matched to your voice", with a median error of 27 ms, a mean of 105 ms and a worst word of 591 ms.
  - **Bug fixed 1**: the engine wasn't given enough time to start.
  - **Bug fixed 2**: a voice from another country that wasn't installed could be picked.
  - **Bug fixed 3**: a voice that fails partway now falls back to estimated timing instead of failing the sync.
- **Render to MP4**: a valid file with H.264 video and AAC audio of matching length (44.2 s). The sound level matches the recording, and the frames are correct.
- **Thumbnails**: three made.

## Scene director and a bigger cast (built from SCENE_DIRECTOR_PLAN.md)

- **Bigger rig**:
  - Body builds; more hair (short, side parting, curly, long, ponytail); shirt and tie, apron and pyjamas; a cap; wrinkles for older people.
  - Two-person actions: tickle, hug, hand on shoulder, whisper, high five, give, point at, talk to. The other person reacts (someone tickled wriggles and laughs).
  - Solo actions: sitting, at a table, in bed, asleep, writing, covering face, on the phone, at the mirror (with a reflection).
  - Characters stand next to and face the person they're interacting with.
- **Casting from the script**: roles the script mentions or implies ("anyone else", mum, doctor, grandma, crowd…) become characters drawn to suit the role. The same role always looks the same, and they're kept with the video (and can be saved).
- **Built-in planner** now acts out interactions. Tested on a tickling script: when Pip "tickles yourself", he does it alone and nothing happens; "if anyone else tickles you" brings in a friend who tickles Pip while he wriggles and laughs.
- **On-phone AI director**: Gemini Nano through ML Kit's Prompt API (1.0.0).
  - Whole-video directions, a prompt per scene, and **Redo this scene with the AI**.
  - It casts the video first, then fills in a short form for each scene, with the story so far.
  - Answers are checked word by word against the app's lists. Messy answers are repaired; unusable ones keep the built-in plan. Locked scenes are left alone, and progress is saved after every scene.
- **Tests**: the form parser, the casting and the full director run (with a stand-in model), the tickling scenes, the new screens (composed in tests), and drawings of every new action, all reviewed by eye.
- **Engines**: Gemini Nano when the phone offers it to apps (Google's list includes the Galaxy S25 and Pixel 9, but **not the owner's Galaxy S24 Ultra**). Otherwise **Gemma** runs through MediaPipe LLM Inference 0.10.35 from a `.task` model file. The owner downloads the file (accepting Google's licence) and chooses it in Settings › AI scene director, which also has **Test it** (it plans a sample tickle scene and shows the result and the time) and **Remove**. Gemma uses the GPU when it can and falls back to the CPU.
- **Not tested**: real inference with either engine. Gemini Nano needs a supported phone. Gemma needs an ARM phone and a model file, and huggingface.co is blocked from the build machine. The director logic around them is tested with a stand-in model.
- **APK size**: the release APK is now about 32 MB (64-bit ARM only), because the Gemma runtime is 26 MB.

## Built but not yet tested on a phone

- **Render speed**: on a real phone it should be about 1–3× the video length. The emulator, which is about 50× slower than a phone, took 57× the video's length at 360p.
- **Foreground service**: renders and uploads keep going with a progress notification when you leave the app.
- **In-app recording, save to gallery, share.**
- **YouTube sign-in and upload**: needs your Google Cloud Android OAuth client (see README). Resumable upload in 8 MB chunks, with retries, the thumbnail and scheduling.

## Known limits

- **No voice for the language**: without one, caption timing is estimated from the recording's pauses. The app says so, and you can nudge lines.
- **Lip-sync**: simpler than the web studio's Rhubarb.
- **Long videos**: the aligner's search band is capped to keep memory under about 40 MB, so on videos over about 10 minutes, ad-libs that drift far from the script can confuse it.
- **No music or sound effects yet, no AI-generated characters, no timeline editor**: the same as the web studio's Phase 2 list.
- **YouTube permission**: Google keeps it on the phone. To remove access, go to Google Account › Security › Third-party apps.
