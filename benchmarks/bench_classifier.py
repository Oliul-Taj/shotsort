"""Reproducible benchmark for ShotSort local bilingual screenshot classifier."""
import json, sys, time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "linux"))
from sorter_agent.core import Classifier

NS = [100, 500, 1000, 2500, 5000]
SAMPLES = [
    "Python FastAPI tutorial Docker build error fix GitHub pull request",
    "RUET CSE 3200 microprocessor lab report assignment deadline",
    "bKash payment receipt invoice total 1250 BDT transaction confirmed",
    "ESP32 Arduino PWM MOSFET circuit schematic PCB datasheet",
    "HSC physics chapter 4 thermodynamics formula class notes বাংলা",
]

def run():
    kw = json.loads((ROOT / "linux" / "sorter_agent" / "data" / "default_keywords.json").read_text())
    clf = Classifier(kw)
    rows = []
    for n in NS:
        t0 = time.perf_counter()
        for i in range(n):
            clf.classify(SAMPLES[i % len(SAMPLES)])
        ms = (time.perf_counter() - t0) * 1000.0
        rows.append({"n": n, "ms": round(ms, 2), "rate_per_s": round(n / (ms / 1000.0), 1)})
    print(json.dumps(rows, indent=2))

if __name__ == "__main__":
    run()
