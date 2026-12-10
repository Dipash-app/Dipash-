"""Demo narration for a script with NAME: lines, one eSpeak voice per speaker. For testing only (robotic).
Usage: demo-voice.py script.txt out.wav"""
import io, re, subprocess, sys
import numpy as np, soundfile as sf, librosa
SR = 22050
VOICES = {"pip": ("en-us+m3", 165, 70), "max": ("en-gb+m1", 140, 35), "coco": ("en-us+f4", 170, 85), "robo": ("en-us+m7", 150, 50)}
parts = [np.zeros(int(0.6 * SR), np.float32)]
for line in open(sys.argv[1], encoding="utf-8"):
    line = re.sub(r"\([^)]*\)|\[[^\]]*\]", "", line).strip()
    if not line:
        continue
    m = re.match(r"^(\w+):\s*(.*)$", line)
    who, text = (m.group(1).lower(), m.group(2)) if m else ("pip", line)
    v, s, p = VOICES.get(who, VOICES["pip"])
    out = subprocess.run(["espeak-ng", "-v", v, "-s", str(s), "-p", str(p), "--stdout", text], capture_output=True, check=True).stdout
    a, sr = sf.read(io.BytesIO(out), dtype="float32")
    a = librosa.resample(a, orig_sr=sr, target_sr=SR)
    parts += [a, np.zeros(int(0.45 * SR), np.float32)]
sf.write(sys.argv[2], np.concatenate(parts), SR)
