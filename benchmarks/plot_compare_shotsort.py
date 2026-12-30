#!/usr/bin/env python3
"""Chart for compare_shotsort.py. Usage: python3 plot_compare_shotsort.py"""
import json
from pathlib import Path
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

HERE = Path(__file__).resolve().parent
res = json.loads((HERE / "compare_shotsort_results.json").read_text())
names = list(res)
fig, axes = plt.subplots(1, 2, figsize=(10, 4.2), gridspec_kw={"width_ratios": [2, 1]})
colors = ["#2e7d32", "#607d8b", "#90a4ae"]
labels = ["ShotSort\n(offline OCR)", "organize\n(type rules)", "organize\n(filename\nkeywords)"]
b = axes[0].bar(labels, [res[n]["accuracy_pct"] for n in names], color=colors, width=0.6)
for bar, n in zip(b, names):
    axes[0].text(bar.get_x() + bar.get_width() / 2, bar.get_height(), f"{res[n]['accuracy_pct']}%\n({res[n]['correct']}/{res[n]['total']})", ha="center", va="bottom", fontsize=9)
axes[0].set_ylim(0, 118)
axes[0].set_ylabel("sorted into the right topic (%)")
axes[0].set_title("Accuracy on 44 labelled images")
b = axes[1].bar(labels, [res[n]["seconds"] for n in names], color=colors, width=0.6)
for bar, n in zip(b, names):
    axes[1].text(bar.get_x() + bar.get_width() / 2, bar.get_height(), f"{res[n]['seconds']} s", ha="center", va="bottom", fontsize=9)
axes[1].set_ylim(0, max(res[n]["seconds"] for n in names) * 1.25)
axes[1].set_ylabel("seconds")
axes[1].set_title("Run time")
for ax in axes:
    ax.spines[["top", "right"]].set_visible(False)
    ax.tick_params(axis="x", labelsize=9)
fig.suptitle("ShotSort vs organize (tfeldmann/organize) on the same labelled screenshots and document photos")
fig.tight_layout()
fig.savefig(HERE / "compare-shotsort.png", dpi=130)
print("wrote compare-shotsort.png")
