#!/usr/bin/env python3
"""Word-level forced alignment of a known script to a narration recording.

Method (the one aeneas made popular, written fresh here):
  1. Speak every script word with eSpeak NG (offline, English and Hindi), joined with short pauses at
     punctuation. This "reference" audio has known word boundaries.
  2. Compute MFCC features for the reference and the real recording.
  3. Dynamic time warping (banded, numba) maps reference frames to real frames.
  4. Each word's reference boundaries are carried through the warp, then snapped to the real audio's
     speech/silence edges.

The script text is never changed: captions show the owner's own words, only the timing comes from audio.

Usage: align.py request.json  ->  prints {"words": [{"start": s, "end": s}, ...], "duration": s}
request.json: {"audio": "/path/16k-mono.wav", "words": ["Hello,", "world."], "lang": "en"}
"""
import io
import json
import os
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

import numpy as np
import soundfile as sf
import librosa
from numba import njit

SR = 16000
HOP = 320            # 20 ms frames
FPS = SR / HOP
VOICES = {"en": "en-us", "hi": "hi"}


def strip_punct(w: str) -> str:
    return w.strip(".,!?;:\"'()[]{}…—–-“”‘’।")


def speak(word: str, voice: str, speed: int) -> np.ndarray:
    """One word with eSpeak NG, trimmed of silence, at 16 kHz."""
    text = strip_punct(word) or word
    out = subprocess.run(["espeak-ng", "-v", voice, "-s", str(speed), "--stdout", text],
                         capture_output=True, check=True).stdout
    audio, sr = sf.read(io.BytesIO(out), dtype="float32")
    if audio.ndim > 1:
        audio = audio.mean(axis=1)
    audio = librosa.resample(audio, orig_sr=sr, target_sr=SR)
    trimmed, _ = librosa.effects.trim(audio, top_db=32)
    return trimmed if len(trimmed) > SR * 0.03 else audio


def pause_after(word: str) -> float:
    w = word.rstrip("\"'”’)")
    if w.endswith((".", "!", "?", "।", "…")):
        return 0.32
    if w.endswith((",", ";", ":", "—", "–")):
        return 0.16
    return 0.025


def build_reference(words, voice, speed):
    uniq = sorted(set(words))
    with ThreadPoolExecutor(max_workers=os.cpu_count() or 4) as ex:
        clips = dict(zip(uniq, ex.map(lambda w: speak(w, voice, speed), uniq)))
    parts, bounds, pos = [], [], 0
    for w in words:
        c = clips[w]
        bounds.append((pos, pos + len(c)))
        parts.append(c)
        gap = np.zeros(int(pause_after(w) * SR), dtype=np.float32)
        parts.append(gap)
        pos += len(c) + len(gap)
    return np.concatenate(parts), bounds


def features(audio: np.ndarray) -> np.ndarray:
    m = librosa.feature.mfcc(y=audio, sr=SR, n_mfcc=14, n_fft=512, hop_length=HOP, n_mels=40)[1:]  # drop c0 (loudness)
    d = librosa.feature.delta(m)
    f = np.vstack([m, d]).T.astype(np.float32)
    f -= f.mean(axis=0)
    f /= f.std(axis=0) + 1e-6
    # silence frames all look alike after normalisation; give energy a little say so pauses match pauses
    rms = librosa.feature.rms(y=audio, frame_length=512, hop_length=HOP)[0][: len(f)]
    e = np.log(rms + 1e-5)
    e = (e - e.mean()) / (e.std() + 1e-6)
    return np.hstack([f, 1.5 * e[:, None].astype(np.float32)])


@njit(cache=True)
def banded_dtw(a, b, band):
    """DTW between a (N x d) and b (M x d) inside a band around the diagonal.
    Returns, for every frame of b, the first frame of a it was matched to."""
    n, m = a.shape[0], b.shape[0]
    width = 2 * band + 1
    INF = np.float32(1e30)
    prev = np.full(width, INF, dtype=np.float32)
    cur = np.full(width, INF, dtype=np.float32)
    move = np.zeros((n, width), dtype=np.int8)  # 0 diag, 1 from i-1 (a advances), 2 from j-1 (b advances)
    centre = np.empty(n, dtype=np.int64)
    for i in range(n):
        centre[i] = (i * m) // n
    for i in range(n):
        for k in range(width):
            cur[k] = INF
        c0 = centre[i]
        for k in range(width):
            j = c0 - band + k
            if j < 0 or j >= m:
                continue
            d = np.float32(0.0)
            for t in range(a.shape[1]):
                x = a[i, t] - b[j, t]
                d += x * x
            d = np.sqrt(d)
            if i == 0 and j == 0:
                cur[k] = d
                continue
            best = INF
            mv = 0
            if i > 0:
                pc = centre[i - 1]
                kd = j - 1 - (pc - band)   # (i-1, j-1)
                if 0 <= kd < width and prev[kd] < best:
                    best = prev[kd]; mv = 0
                ku = j - (pc - band)       # (i-1, j)
                if 0 <= ku < width and prev[ku] < best:
                    best = prev[ku]; mv = 1
            if k > 0 and cur[k - 1] < best:  # (i, j-1)
                best = cur[k - 1]; mv = 2
            if best < INF:
                cur[k] = best + d
                move[i, k] = mv
        for k in range(width):
            prev[k] = cur[k]
    # backtrack from (n-1, m-1)
    first_a = np.full(m, -1, dtype=np.int64)
    i, j = n - 1, m - 1
    while True:
        first_a[j] = i
        if i == 0 and j == 0:
            break
        k = j - (centre[i] - band)
        if k < 0 or k >= width:
            break
        mv = move[i, k]
        if mv == 0:
            i -= 1; j -= 1
        elif mv == 1:
            i -= 1
        else:
            j -= 1
        if i < 0 or j < 0:
            break
    # fill any gaps (shouldn't happen) forwards
    last = 0
    for j in range(m):
        if first_a[j] < 0:
            first_a[j] = last
        last = first_a[j]
    return first_a


def voiced_mask(audio: np.ndarray) -> np.ndarray:
    rms = librosa.feature.rms(y=audio, frame_length=512, hop_length=HOP)[0]
    db = 20 * np.log10(rms + 1e-6)
    floor = np.percentile(db, 10)
    peak = np.percentile(db, 95)
    thr = floor + 0.25 * (peak - floor)
    return db > thr


def align(req):
    words = req["words"]
    voice = VOICES.get(req.get("lang", "en"), "en-us")
    audio, sr = sf.read(req["audio"], dtype="float32")
    if audio.ndim > 1:
        audio = audio.mean(axis=1)
    if sr != SR:
        audio = librosa.resample(audio, orig_sr=sr, target_sr=SR)
    duration = len(audio) / SR
    if not words:
        return {"words": [], "duration": duration}

    # Trim leading/trailing silence (music intros etc. would push the band off course).
    voiced = voiced_mask(audio)
    idx = np.nonzero(voiced)[0]
    lead = max(0, int(idx[0]) - 5) if len(idx) else 0
    tail = min(len(voiced), int(idx[-1]) + 6) if len(idx) else len(voiced)
    real = audio[lead * HOP: tail * HOP]

    # Reference speech, re-spoken once at a matching speed.
    speed = 165
    ref, bounds = build_reference(words, voice, speed)
    ratio = len(real) / max(1, len(ref))
    if abs(ratio - 1) > 0.12:
        speed = int(np.clip(speed / ratio, 80, 420))
        ref, bounds = build_reference(words, voice, speed)

    fa, fb = features(real), features(ref)
    band = int(max(5 * FPS, 0.08 * max(len(fa), len(fb))))
    first_a = banded_dtw(fa, fb, band)

    rv = voiced[lead:tail]
    out = []
    for (s, e) in bounds:
        js = min(len(first_a) - 1, s // HOP)
        je = min(len(first_a) - 1, max(js, e // HOP - 1))
        a0, a1 = int(first_a[js]), int(first_a[je]) + 1
        # snap the start forward out of silence and the end back out of silence (max 0.3 s)
        lim = int(0.3 * FPS)
        k = 0
        while k < lim and a0 + 1 < a1 and a0 < len(rv) and not rv[a0]:
            a0 += 1; k += 1
        k = 0
        while k < lim and a1 - 1 > a0 and a1 - 1 < len(rv) and not rv[a1 - 1]:
            a1 -= 1; k += 1
        out.append([(a0 + lead) / FPS, (a1 + lead) / FPS])

    # monotonic, non-overlapping, minimum length
    for i in range(len(out)):
        if i > 0 and out[i][0] < out[i - 1][1]:
            mid = (out[i][0] + out[i - 1][1]) / 2
            out[i - 1][1] = max(out[i - 1][0] + 0.04, mid)
            out[i][0] = out[i - 1][1]
        if out[i][1] < out[i][0] + 0.06:
            out[i][1] = out[i][0] + 0.06
    return {"words": [{"start": round(s, 3), "end": round(min(e, duration), 3)} for s, e in out],
            "duration": round(duration, 3), "speed": speed}


if __name__ == "__main__":
    with open(sys.argv[1], encoding="utf-8") as fh:
        request = json.load(fh)
    print(json.dumps(align(request)))
