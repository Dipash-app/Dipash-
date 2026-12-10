# Pip Studio for Android: development status

Last updated 2026-12-10. Version 0.1.0.

## Tested

- **Script parsing, caption lines, SRT/VTT and the scene planner**: unit tests, the same cases as the web studio plus Hindi.
- **Alignment maths** (MFCC, DTW, snapping): on synthetic speech with known word times, the median error was 9 ms, the mean 22 ms and the worst word 422 ms, in 0.2 s on a computer. This matches the web studio's aligner.
- **Drawing**: video frames (16:9 and 9:16, every caption style), all four characters' expressions, Pip's actions, and thumbnails including Hindi text were drawn with Android's real graphics engine (Skia, through Robolectric) and checked by eye.
- **Build**: the debug and release (shrunk, 32 MB with the Gemma runtime) APKs build.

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
