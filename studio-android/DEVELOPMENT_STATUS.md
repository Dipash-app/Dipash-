# Pip Studio for Android: development status

Last updated 2026-12-10. Version 0.1.0.

## Tested

- **Script parsing, caption lines, SRT/VTT and the scene planner**: unit tests, the same cases as the web studio plus Hindi.
- **Alignment maths** (MFCC, DTW, snapping): on synthetic speech with known word times, the median error was 9 ms, the mean 22 ms and the worst word 422 ms, in 0.2 s on a computer. This matches the web studio's aligner.
- **Drawing**: video frames (16:9 and 9:16, every caption style), all four characters' expressions, Pip's actions, and thumbnails including Hindi text were drawn with Android's real graphics engine (Skia, through Robolectric) and checked by eye.
- **Build**: the debug and release (shrunk, 2 MB) APKs build.

## Built but not yet tested on a phone

Robolectric can't run these, so they're only checked by reading the code against Android's documentation:

- **Caption sync with the phone's voice**: per-sentence reading with word positions, falling back to one word at a time on engines that don't report positions. Accuracy depends on the voice; Google's voices are expected to work best.
- **Render to MP4**: hardware H.264 via MediaCodec, with AAC audio from your recording. The speed estimate of 1–3× the video length is a guess until it's measured on a real phone.
- **Foreground service**: renders and uploads keep going with a progress notification when you leave the app.
- **In-app recording, save to gallery, share.**
- **YouTube sign-in and upload**: needs your Google Cloud Android OAuth client (see README). Resumable upload in 8 MB chunks, with retries, the thumbnail and scheduling.

## Known limits

- **No voice for the language**: without one, caption timing is estimated from the recording's pauses. The app says so, and you can nudge lines.
- **Lip-sync**: simpler than the web studio's Rhubarb.
- **Long videos**: the aligner's search band is capped to keep memory under about 40 MB, so on videos over about 10 minutes, ad-libs that drift far from the script can confuse it.
- **No music or sound effects yet, no AI-generated characters, no timeline editor**: the same as the web studio's Phase 2 list.
- **YouTube permission**: Google keeps it on the phone. To remove access, go to Google Account › Security › Third-party apps.
