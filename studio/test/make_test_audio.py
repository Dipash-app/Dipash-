"""Makes a test narration with known word timings: a different eSpeak voice and speed than the aligner uses,
with random pauses. Usage: make_test_audio.py out.wav truth.json"""
import io, json, random, subprocess, sys
import numpy as np, soundfile as sf, librosa
SR = 16000
TEXT = ("Pip wanted to know why the sky appears blue. So he asked Professor Max! "
        "Max smiled, adjusted his glasses, and said: sunlight is made of many colours. "
        "Blue light bounces around the most, so the whole sky glows blue. "
        "Pip thought about it for a long time... then he laughed. That is amazing, he said.")
random.seed(7)
words = TEXT.split()
parts, truth, pos = [np.zeros(int(1.2 * SR), np.float32)], [], int(1.2 * SR)
for w in words:
    t = w.strip(".,!?:;")
    out = subprocess.run(["espeak-ng", "-v", "en-gb+m3", "-s", "135", "--stdout", t], capture_output=True, check=True).stdout
    a, sr = sf.read(io.BytesIO(out), dtype="float32")
    a = librosa.resample(a, orig_sr=sr, target_sr=SR)
    a, _ = librosa.effects.trim(a, top_db=32)
    truth.append({"text": w, "start": pos / SR, "end": (pos + len(a)) / SR})
    parts.append(a); pos += len(a)
    gap = 0.6 + random.random() * 0.5 if w[-1] in ".!?" else (0.25 if w[-1] in ",:" else random.choice([0.0, 0.02, 0.05, 0.12]))
    if random.random() < 0.06: gap += 0.7  # a thinking pause mid-sentence
    g = np.zeros(int(gap * SR), np.float32); parts.append(g); pos += len(g)
audio = np.concatenate(parts + [np.zeros(SR, np.float32)])
audio += np.random.default_rng(1).normal(0, 0.002, len(audio)).astype(np.float32)  # room noise
sf.write(sys.argv[1], audio, SR)
json.dump({"words": truth, "text": TEXT}, open(sys.argv[2], "w"))
