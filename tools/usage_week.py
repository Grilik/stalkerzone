"""Расход токенов Qwen. usage_week.py [YYYY-MM-DD] [--mark] [--delta]
Без даты — текущая неделя (пятница-пятница). Читает все месячные файлы."""
import json, sys, collections
from pathlib import Path
from datetime import date, timedelta

argv = sys.argv[1:]
flags = {a for a in argv if a.startswith("--")}
pos = [a for a in argv if not a.startswith("--")]
start = pos[0] if pos else (date.today() - timedelta(days=(date.today().weekday() - 4) % 7)).isoformat()

base = Path.home() / ".qwen" / "usage"
files = sorted(base.glob("token-usage-*.jsonl"))
if not files:
    print("нет файлов расхода:", base); raise SystemExit(1)

agg = collections.defaultdict(lambda: dict(total=0, calls=0, date=""))
week = alltime = 0
for f in files:
    for ln in f.read_text(encoding="utf-8").splitlines():
        try: r = json.loads(ln)
        except Exception: continue
        t = r.get("totalTokens", 0); alltime += t
        d = r.get("localDate", "")
        if d < start: continue
        a = agg[r.get("sessionId", "?")]
        a["total"] += t; a["calls"] += 1; a["date"] = d
        week += t

titles = {}
for tp in (Path.home() / ".qwen" / "projects").rglob("*.title.json"):
    try: titles[tp.name[:-11]] = json.loads(tp.read_text(encoding="utf-8")).get("displayName", "")[:60]
    except Exception: pass

for k, v in sorted(agg.items(), key=lambda x: -x[1]["total"]):
    print(v["date"], k[:8], "ходов", v["calls"], "ВСЕГО", v["total"], "|", titles.get(k, ""))
print("НЕДЕЛЯ с", start, ":", week)
print("ВСЕГО за всё время:", alltime)

mark = Path(".qwen/tmp/usage-mark.txt")
if "--mark" in flags:
    mark.parent.mkdir(parents=True, exist_ok=True)
    mark.write_text(str(alltime), encoding="utf-8")
    print("отметка сохранена:", alltime)
if "--delta" in flags:
    print("РАСХОД С ОТМЕТКИ:", alltime - int(mark.read_text(encoding="utf-8")) if mark.exists() else "нет отметки")
