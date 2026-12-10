"""Aligner accuracy test: synthetic narration with known word times. Run: python3 test/test_align.py"""
import json, os, statistics, subprocess, sys, tempfile
here = os.path.dirname(os.path.abspath(__file__))
with tempfile.TemporaryDirectory() as d:
    wav, truth = os.path.join(d, "t.wav"), os.path.join(d, "truth.json")
    subprocess.run([sys.executable, os.path.join(here, "make_test_audio.py"), wav, truth], check=True)
    t = json.load(open(truth))["words"]
    req = os.path.join(d, "req.json")
    json.dump({"audio": wav, "words": [w["text"] for w in t], "lang": "en"}, open(req, "w"))
    out = json.loads(subprocess.run([sys.executable, os.path.join(here, "..", "align", "align.py"), req], check=True, capture_output=True).stdout)
    errs = [abs(a["start"] - b["start"]) for a, b in zip(t, out["words"])]
    print(f"words {len(errs)}  median start error {statistics.median(errs)*1000:.0f} ms  mean {statistics.mean(errs)*1000:.0f} ms  max {max(errs)*1000:.0f} ms")
    assert statistics.median(errs) < 0.06 and statistics.mean(errs) < 0.12, "alignment too far off"
    print("ok")
