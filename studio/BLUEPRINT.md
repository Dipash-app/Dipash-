# Pip Studio: development blueprint (draft 1, 10 Dec 2026)

Working name. An AI studio for faceless YouTube videos: **your characters, your script, your voice → a finished,
subtitled video with a thumbnail, uploaded to your channel.**

Status: **plan only. Nothing is built.** Nothing gets built until the owner says "Build".

---

## 1. What the owner asked for (the core loop)

1. I give a **script** (and optionally my own **audio**).
2. The app makes **captions** that are synced word by word to the audio.
3. It uses **characters like Pip**, animated, and lets me create new characters and animations.
4. It combines characters, audio and captions into a **video**.
5. It makes a **thumbnail**.
6. It **uploads to my YouTube channel**.

ChatGPT's six-engine vision (Character, Story, Animation, Voice, Production, YouTube) is the right long-term shape.
Phase 1 below covers exactly the six steps above. Everything else comes later.

---

## 2. The key technical decision: Pip is a puppet, not an AI video

Pip's design (from the storyboard window) is flat black ink line art: round head, ears, one curled hair strand,
short soft arched eyebrows, dot eyes, an oversized turtleneck sweater with puffed sleeves, a red-orange collar tab
with one dot (viewer's right), thin straight legs and white sneakers. Backgrounds are thin pencil lines, and
red-orange is the only accent colour.

That style suits a **vector (SVG) puppet rig** almost perfectly:

| | SVG puppet rig | AI video generation |
|---|---|---|
| Pip stays on-model | **Every frame, always** | Drifts between shots |
| Lip-sync | Real mouth shapes from the audio | Hit or miss |
| Cost per video | ~0 (CPU render) | Charged per second of video |
| Speed | Minutes for a 10-min video | Slow, queued |
| Re-render one scene | Instant | Costs again |
| Complex cinematic motion | Limited | Strong |

**Plan:** characters are rigs (head, eyes, brows, mouth set, torso, arms, legs as separate SVG layers with pivot
points). Poses and actions (wave, think, point, laugh, surprised, walk, shrug, scratch head) are keyframe clips that
work on any rig. AI image and video generation is used where it adds value: designing a *new* character's look,
painting backgrounds, and the occasional cinematic shot. It is never used for Pip's everyday acting.

This choice serves the Dipash mottos: **Speed** (fast renders), **Reliability** (no drift, the same result every
time) and **Battery** (no heavy work on the phone, and no paid generation the user didn't ask for).

---

## 3. Pipeline (script → YouTube)

```
Script (+ my audio, or AI voice)
   │
   ├─▶ 1. Voice ─────── my recording, or TTS per character (Hindi + English)
   │
   ├─▶ 2. Alignment ─── word timings from the audio, matched to MY script text
   │                    (my exact words and spelling, never the transcriber's guesses)
   │
   ├─▶ 3. Director ──── LLM reads script + timings → scene plan (JSON):
   │                    who's on screen, action, expression, background, camera, keywords
   │
   ├─▶ 4. Storyboard ── one still per scene, free and instant, to approve or edit before rendering
   │
   ├─▶ 5. Lip-sync ──── mouth shapes (visemes) per character from the audio
   │
   ├─▶ 6. Render ────── rigs + backgrounds + captions + music → MP4 (16:9, later 9:16)
   │
   ├─▶ 7. Package ───── thumbnail concepts, title, description, tags, chapters, SRT/VTT
   │
   └─▶ 8. Publish ───── YouTube upload + thumbnail + schedule, with progress
```

Every step saves its output, so one scene can be redone without redoing the whole video.

---

## 4. Suggested technology

| Part | Choice | Why |
|---|---|---|
| Studio app | Web app (React + TypeScript), installable on Android as a PWA | One codebase works on phone and laptop; timeline editing needs a big screen sometimes |
| Video engine | **Remotion** (React → MP4, built on FFmpeg) | Characters, captions and scenes are all React components; the preview player and the final render use the same code. Free for individuals and teams of up to 3; a company licence is needed beyond that |
| Character rigs | SVG layers + a pose/action library | See section 2 |
| Lip-sync | **Rhubarb Lip Sync** (open source) | Audio + script → mouth shapes A–H over time; made for 2D cartoon mouths |
| Word timings | Whisper word timestamps (or WhisperX), then aligned to the provided script | Captions follow real pauses and speed changes. Reuse what the "SRT generation app" window built |
| Director / scene planner | Claude API | Turns the script into a structured scene plan; also titles, descriptions and chapters |
| Voices | A TTS API with good Hindi and English (to choose: ElevenLabs, Google, Azure or OpenAI) | One voice per character |
| New-character art, backgrounds | An image-generation API (to choose) | Claude can't generate images, so this needs an outside provider |
| Thumbnails | Rendered from the rig (Pip's real face, any expression) + bold text; optional AI background | On-model and free |
| Backend | Node.js API + job queue + render worker + object storage | Rendering runs in the cloud, never on the phone |
| YouTube | YouTube Data API v3 with Google sign-in (OAuth) | Upload, custom thumbnail, schedule, playlist |
| Secrets | Server-side only, in a secret store | Never in the app, never logged |

---

## 5. Data model (simplified)

```
Character  { id, name, personality, style, rig(svg layers + pivots), expressions[], wardrobe[],
             voice{provider, voiceId, speed, pitch}, captionColor, referenceSheet }
Project    { id, title, script, audio, language, aspect(16:9 | 9:16), characters[], status }
Words      [ { text, start, end, speaker } ]                 ← from alignment
Scene      { id, start, end, text, emotion, background, camera(zoom/pan),
             cast[ { characterId, action, expression, position, scale, speaking } ],
             captionStyle, sfx[], locked }
Render     { projectId, version, mp4, srt, vtt, thumbnails[] }
Upload     { renderId, youtubeVideoId, title, description, tags, visibility, publishAt, status }
```

---

## 6. Phases

### Phase 1: the owner's core loop (MVP)
1. Project: paste a script, upload audio (MP3/WAV) or generate it with TTS.
2. Word-synced captions; editable timing; SRT/VTT export; 3 caption styles (sentence, word highlight, karaoke).
3. **Pip rig** with about 8 expressions and about 10 actions, plus real lip-sync.
4. Director: script → scene plan → storyboard stills → approve and edit per scene.
5. Pencil-style backgrounds: a starter library plus simple prop shapes.
6. Render to 1080p MP4 in the cloud, with progress.
7. Thumbnail maker: Pip in any expression + bold text + brand colours; 3 variants.
8. YouTube: connect the channel, upload, thumbnail, title, description, tags, visibility, schedule.

### Phase 2: the character studio
- Create a new character from a description or a reference image → AI concept art → turned into a rig
  (guided: the app splits it into layers, and the user confirms pivots).
- Second Pip-world character, **Loop** (the scribble ball with a red-orange core), as the first test.
- Multi-character dialogue: a voice per character, and only the speaker's mouth moves.
- Emotion-aware acting and camera; music, sound effects, ducking.
- Simple 5-track timeline; AI command box ("make Pip jump when Max gives the answer").
- **Pip in the corner**: Pip as a small reacting co-host over other footage.

### Phase 3: channel autopilot
- Long video → several Shorts (9:16, re-framed, captions moved).
- Hindi ⇄ English subtitle translation and dubbing.
- Wardrobe per topic, character memory across episodes.
- Several channels, analytics, A/B thumbnail tracking.
- Android native app (only if the PWA isn't good enough).

---

## 7. Things to know up front (honest list)

- **YouTube upload rule.** Google restricts uploads from API projects that haven't passed its audit: videos
  uploaded through such a project are locked to private. For the owner's own channel that's workable: upload
  privately, then make the video public in YouTube Studio, or apply for Google's audit. Custom thumbnails also need
  a verified channel. Daily upload quota is limited; we'll check the current numbers before building.
- **Monetisation.** YouTube's "inauthentic content" policy targets mass-produced, repetitive videos. Original
  scripts and a recurring cast like Pip are the right side of that line. The app shouldn't encourage one-click mass
  uploads. Cartoon animation normally doesn't need the "altered or synthetic content" label (which is for realistic
  content), but the app will show the setting at upload.
- **Paid APIs.** TTS, image generation and Claude cost money per use. The app shows the estimated cost before any
  paid step, and the storyboard step is free on purpose.
- **Keys.** The owner adds API keys through a secure form, never in chat.
- **Pip's rig needs Pip's master art.** The cleanest result comes from tracing the owner's character sheet into
  layers once (in this project or in a vector tool). I can draw a first rig from the sheet, and the owner then
  checks that he's on-model.
- **Where this lives.** It's a separate product from the Dipash player. It should get its own repository; this
  folder holds the plan until then.

---

## 8. Decisions

**Made by the owner (10 Dec 2026):**
1. Platform: **web studio first**, installable on the Android phone. Android native later, if needed.
2. Animation: **2D puppet rig now**, 3D later.
3. Users: **just the owner** in Phase 1, so no accounts or billing.
4. Voice: **the owner's own recorded audio first**; a TTS provider is chosen later.
5. Rendering: cloud (follows from 1 and 3).

**Still open before "Build":**
- Image-generation provider (only needed for Phase 2 new-character art and AI backgrounds).
- Hosting for the cloud part, and a name for the new repository.
- Pip's master character sheet, uploaded into the session, to trace the rig from.
