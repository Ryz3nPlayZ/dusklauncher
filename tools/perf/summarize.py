#!/usr/bin/env python3
"""Tables PerfGameTest's results: one JSON per run, named <variant>-<round>.json.

    python3 tools/perf/summarize.py <dir> [variant order, comma separated]

Prints the median of each figure per variant and its change against the
first variant, as Markdown (gametest.yml appends it to the job summary).
"""
import json
import statistics
import sys
from pathlib import Path

# gametests tick in lockstep at 20 TPS, so wall time per tick sits at ~50 ms
# whatever the mods do; CPU and allocation on the render thread are the cost
FIELDS = [
    ("render_cpu_ms_per_tick", "render thread CPU ms per tick", 2),
    ("render_cpu_ms_per_frame", "render thread CPU ms per frame", 2),
    ("fps_mean", "frames per second (capped, see dusk.perf.fps)", 0),
    ("render_alloc_kb_per_tick", "render thread KB allocated per tick", 0),
    ("game_loaded_ms", "launch to resources loaded (ms)", 0),
    ("startup_hold_ms", "then until the loading screen is gone (ms)", 0),
    ("launch_ms", "launch to first test (ms)", 0),
    ("world_ms", "world create + chunks (ms)", 0),
    ("ms_per_tick_p95", "wall ms per tick, p95 (50 = on pace)", 2),
    ("gc_count", "GCs during the run", 0),
    ("gc_ms", "GC ms during the run", 0),
    ("heap_after_gc_mb", "heap after GC (MB)", 0),
    ("metaspace_mb", "metaspace (MB)", 0),
    ("classes_in_world", "classes loaded", 0),
    ("mods", "mods", 0),
]


def main():
    root = Path(sys.argv[1])
    runs = {}
    for f in sorted(root.glob("*.json")):
        try:
            data = json.loads(f.read_text())
        except ValueError:
            continue
        variant = f.stem.rsplit("-", 1)[0]
        if data.get("game_loaded_ms", -1) >= 0 and data.get("launch_ms"):
            data["startup_hold_ms"] = data["launch_ms"] - data["game_loaded_ms"]
        runs.setdefault(variant, []).append(data)
    if not runs:
        print("no perf results found")
        return 1
    order = sys.argv[2].split(",") if len(sys.argv) > 2 else sorted(runs)
    order = [v for v in order if v in runs] + [v for v in sorted(runs) if v not in order]
    base = order[0]

    def med(variant, key):
        vals = [r[key] for r in runs[variant] if isinstance(r.get(key), (int, float)) and r[key] >= 0]
        return statistics.median(vals) if vals else None

    head = "| | " + " | ".join(f"{v} ({len(runs[v])} runs)" for v in order) + " |"
    print(head)
    print("|---" * (len(order) + 1) + "|")
    for key, label, digits in FIELDS:
        cells = []
        b = med(base, key)
        for v in order:
            m = med(v, key)
            if m is None:
                cells.append("–")
                continue
            cell = f"{m:,.{digits}f}"
            if v != base and b:
                cell += f" ({(m - b) / b * 100:+.0f}%)"
            cells.append(cell)
        print(f"| {label} | " + " | ".join(cells) + " |")
    print()
    for v in order:
        screens = sorted({r.get("screen_in_world", "?") for r in runs[v]} | {r.get("screen_at_start", "?") for r in runs[v]})
        print(f"- {v}: screens seen {', '.join(screens)}; Dusk+ loaded: {runs[v][0].get('duskplus')}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
