# SRT Maker

A single-page web app that makes `.srt` subtitle files from a video or audio file, with
word-level timing, for building picture-based videos with exact timing.

- Runs fully in the browser with Whisper (transformers.js). Your file is never uploaded.
- The model downloads once (40–250 MB depending on size), then the browser caches it.
- Uses the graphics card (WebGPU) when there is one, otherwise the processor.

## Use

1. Open `index.html` in Chrome or Edge on a computer (double-click it, or serve the
   folder with `python3 -m http.server` and open http://localhost:8000).
2. Drop in a video or audio file, choose the spoken language, press **Generate subtitles**.
3. Choose how to split (each sentence, each phrase, or N words per subtitle). For picture
   videos, turn on **No gaps** and **First subtitle starts at 0:00** so each image has an
   exact start and end.
4. Check lines against the player: edit text or times, **Split**, **Merge**, **Start = now**
   and **End = now**.
5. Download `.srt` (also `.vtt`, or a `.csv` of start, end and duration per line).

Your last subtitles are kept in the browser if you reload the page. You can also open an
existing `.srt` to retime it.
