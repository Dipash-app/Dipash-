# Plan: a scene director that understands the script (built, see DEVELOPMENT_STATUS.md)

**Owner's choices**:
- **Brain**: on the phone, offline.
- **Visuals**: animated puppets.
- **Prompts**: a prompt per scene, or one prompt for the whole video, or both.

**Problem today**: scenes are planned from keywords, so a script like "if anyone else tickles you…" doesn't bring in a second person or show them tickling Pip. The cast is also limited to five fixed characters.

## 1. The brain: a small language model on the phone

The model runs on the phone, with no internet and no cost per video. There are two ways to run one:

| Option | Phones | Size | Notes |
|---|---|---|---|
| **Gemini Nano** (Android's built-in AI, through ML Kit's GenAI Prompt API) | Newer flagships only, such as Galaxy S24/S25 and Pixel 9 | Nothing to download; it's part of the phone | Best quality and fastest, when the phone supports it |
| **Gemma** (Google's open model) through Google's on-device LLM runtime | Most phones from about 2021 on, with 6 GB of RAM or more | A one-time download of about 0.6–1.5 GB inside the app | Works almost anywhere. The model's licence has to be accepted once |

The app would use Gemini Nano when the phone has it and offer the Gemma download otherwise. If neither is available, today's keyword planner stays as the fallback.

Small models make mistakes, so the model doesn't draw anything itself. It fills in a short form for each scene, choosing only from lists the app knows: who is there, who does what to whom, feelings, the place, props, and the camera. The app checks every answer and repairs or drops anything invalid, so a bad answer can't break a video.

**Expected speed**: about 2–10 seconds per scene, depending on the phone. The owner's videos are **5–7 minutes**, which is about 40–60 scenes, so planning would take about 2–8 minutes, with progress shown and a Stop button.

**Planning in chunks**: the script is sent in parts of a few paragraphs at a time, each with the cast list and a short summary of the story so far. Small models lose track of long texts, so this keeps quality up on 7-minute scripts. Scenes that are already planned and locked are skipped, and a single scene can be redone in seconds.

**Other limits at 5–7 minutes**:
- **Caption sync**: checked to handle this length. Memory stays under about 40 MB, and the search window is about 19 s wide at 7 minutes, which is plenty when the recording follows the script.
- **Rendering**: expect about 5–20 minutes at 1080p, or less at 720p, on the phone. It keeps going in the background with a notification.

## 2. Characters made from the script

- **Casting**: the model reads the script and lists the people it needs, such as "a friend", "a doctor", "a crowd" or "Pip's mum". The app builds each one from the rig, picking age, body, hair, clothes and accessories to suit the role, in the Sci-Loops ink style.
- **Consistency**: generated characters are saved with the project, so "the friend" looks the same in every scene. Any of them can be edited or saved for future videos.
- **Bigger rig**:
  - Body types: child, teen, adult, elderly, tall, short, round.
  - More hair: short, long, ponytail, bun, curly, grey and bald.
  - Clothes: sweater, hoodie, shirt and tie, dress, lab coat, school uniform, apron, pyjamas.
  - Accessories: glasses, hat, bag, beard and moustache.
- **Crowds**: a row of plain figures with one highlighted in orange, like your crowd drawing.

## 3. Characters acting together

- **New two-person actions**: tickle, hug, hand on shoulder, whisper, high five, point at someone, talk at a table, hand something over, chase.
- **New solo actions**: sit, lie in bed, write in a journal, look in a mirror, sleep, scratch head, cover face, phone call.
- **Furniture and objects**: bed, chair, table, desk, mirror, door, window, phone, journal, plus the existing props.
- **Staging**: characters face each other when they interact, and the camera follows whoever is acting or speaking.

## 4. Prompts

- **Whole-video prompt**, for example: "Pip explains this to two school friends; in the brain part show a cartoon brain."
- **Per-scene prompt**: type what you want in any scene, for example "a friend sneaks up and tickles Pip, Pip laughs and falls over", and only that scene is redone.
- **Stage directions** in the script, like `(a friend tickles Pip)`, are understood properly.
- **Locked scenes** stay as you made them.

## 5. Honest limits

- A small model on a phone understands less than a cloud AI. Simple, concrete directions work best; complex ones may need a per-scene prompt to fix.
- Puppets can only do the actions the rig has. A request outside them, such as "riding a bicycle", is drawn as the nearest action the app has, and the app tells you so.
- The Gemma download needs Wi-Fi once, and space on the phone.

## Build order

1. Bigger rig, two-person actions and furniture. This alone improves every video.
2. Character generator and the project's cast list.
3. The on-phone model with the per-scene form, plus whole-video and per-scene prompts.
4. Testing on the owner's tickling script.
