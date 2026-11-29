"""Недельный расход токенов Qwen. Окно недели — пятница-пятница;起点 задаётся --from."""
import json, collections, sys
from pathlib import Path
start = sys.argv[1] if len(sys.argv) > 1 else "2026-11-27"
base = Path.home()/".qwen"
agg = collections.defaultdict(lambda: dict(total=0, calls=0, date="", title=""))
week = 0
for ln in (base/"usage"/"token-usage-2026-11.jsonl").read_text(encoding="utf-8").splitlines():
    try: r = json.loads(ln)
    except Exception: continue
    d = r.get("localDate","")
    if d < start: continue
    k = r.get("sessionId","?"); a = agg[k]
    a["total"] += r.get("totalTokens",0); a["calls"] += 1; a["date"] = d
    week += r.get("totalTokens",0)
for k,v in agg.items():
    for t in (base/"projects").rglob(k + ".title.json"):
        try: v["title"] = json.loads(t.read_text(encoding="utf-8")).get("displayName","")[:60]
        except Exception: pass
for k,v in sorted(agg.items(), key=lambda x:-x[1]["total"]):
    print(v["date"], k[:8], "ходов", v["calls"], "ВСЕГО", v["total"], "|", v["title"])
print("НЕДЕЛЯ с", start, ":", week, "токенов")
