# Pip Studio for Android: development status

Last updated 2026-12-10. Version 0.1.0.

## Tested

- **Script parsing, caption lines, SRT/VTT and the scene planner**: unit tests, the same cases as the web studio plus Hindi.
- **Alignment maths** (MFCC, DTW, snapping): on synthetic speech with known word times, the median error was 9 ms, the mean 22 ms and the worst word 422 ms, in 0.2 s on a computer. This matches the web studio's aligner.
- **Drawing**: video frames (16:9 and 9:16, every caption style), all four characters' expressions, Pip's actions, and thumbnails including Hindi text were drawn with Android's real graphics engine (Skia, through Robolectric) and checked by eye.
- **Build**: the debug and release (shrunk, 2 MB) APKs build.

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
