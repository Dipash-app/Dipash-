# Pip Studio

A faceless-YouTube studio that runs in your browser (and installs on Android as an app).

You give it a script and your own voice recording. It:

1. syncs captions to your audio, word by word (English and Hindi);
2. lip-syncs and animates 2D puppet characters (Pip, Professor Max, Coco, Robo, or ones you design);
3. plans the scenes: backgrounds, props, camera, gestures and expressions;
4. renders an MP4 (16:9 or 9:16 Shorts) with burned-in captions;
5. makes three thumbnail options;
6. uploads the video and thumbnail to your YouTube channel.

The plan is in [BLUEPRINT.md](BLUEPRINT.md). What works today, honestly, is in [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md).

## Run it

You need Node 22, ffmpeg, eSpeak NG, and Python 3 with the packages in `requirements.txt`.

```sh
cd studio
pip install -r requirements.txt     # numpy, librosa, numba, soundfile
bash tools/install-rhubarb.sh       # Rhubarb Lip Sync into vendor/ (optional; falls back to simple mouths)
npm install
npm start                           # builds the web app and serves it on http://localhost:8787
```

Or with Docker:

```sh
docker build -t pip-studio studio
docker run -p 8787:8787 -v pip-data:/data pip-studio
```

Open the address on your phone and choose "Add to Home screen" to install it.

For development, run `npm run server` and `npm run dev:web` (Vite on 5173, proxied to the server).

### Settings (environment variables, all optional)

| Variable | What it does |
|---|---|
| `PORT` | Port to listen on. Default 8787. |
| `DATA_DIR` | Where projects, renders and settings live. Default `studio/data`. |
| `STUDIO_PASSWORD` | Turns on a password prompt (any username). Set this before you put the studio on the internet. |
| `PUBLIC_URL` | The studio's public address, used for the YouTube sign-in redirect, e.g. `https://studio.example.com`. |
| `ANTHROPIC_API_KEY` | Lets Claude plan scenes. You can also paste the key in Settings; it's stored on the server only, in a file only the server user can read. |
| `CHROME_PATH` | A headless Chrome for rendering. If unset, Remotion downloads its own. |

## Writing a script

```
(Pip walks to the classroom) [classroom]
Pip: Professor Max, why is the sky blue?
Max: Great question! Sunlight is made of every colour.
- Blue light bounces around the most.
```

- `NAME:` starts a line for that character. Lines without a name are spoken by the narrator.
- A line starting with `-` continues the previous speaker.
- Anything in `( )` or `[ ]` is a stage direction: it's not spoken or captioned, but the planner uses it (a background name like `[park]` switches the scene).
- A blank line starts a new paragraph, which is where scenes may change place.

Your audio must say the spoken words in order. The studio finds where each word is in your recording.

## Connecting YouTube

The Settings page walks you through it:

1. In Google Cloud Console, create a project and enable **YouTube Data API v3**.
2. Create an OAuth client of type **Web application** and add the redirect URI the Settings page shows.
3. Paste the client ID and secret in Settings and press **Connect YouTube**.

Google forces uploads from unaudited API projects to **private**. You can make them public in YouTube Studio, or apply for an audit.

## Tests

```sh
npm test                    # script parsing, captions, director
npm run typecheck
python3 test/test_align.py  # aligner accuracy on synthetic speech
```
