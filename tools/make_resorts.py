"""Builds feature/weather/src/main/assets/resorts.json from OpenSkiMap's ski_areas.geojson.

Usage: python tools/make_resorts.py <ski_areas.geojson> [CA-BC CA-AB ...]
Keeps operating downhill ski areas in the given provinces/states (default BC and Alberta).
Each row: name, region code, lat, lon (area centre), base and top elevation in metres (or null).
Data: OpenSkiMap / OpenStreetMap contributors (ODbL).
"""
import json
import sys
from pathlib import Path

src = Path(sys.argv[1])
regions = set(sys.argv[2:]) or {"CA-BC", "CA-AB"}
out = Path(__file__).resolve().parent.parent / "feature/weather/src/main/assets/resorts.json"


def centre(g):
    c = g["coordinates"]
    if g["type"] == "Point":
        return c[1], c[0]
    pts = c[0] if g["type"] == "Polygon" else c[0][0]
    return sum(p[1] for p in pts) / len(pts), sum(p[0] for p in pts) / len(pts)


rows = []
for f in json.load(open(src, encoding="utf-8"))["features"]:
    p = f["properties"]
    iso = [x.get("iso3166_2") for x in p.get("places", []) if x.get("iso3166_2")]
    hit = [i for i in iso if i in regions]
    if not hit or p.get("status") != "operating" or "downhill" not in p.get("activities", []):
        continue
    if any(w in p["name"] for w in ("Cross Country", "Terrain Park")):
        continue
    runs = p.get("statistics", {}).get("runs", {})
    lat, lon = centre(f["geometry"])
    lo, hi = runs.get("minElevation"), runs.get("maxElevation")
    rows.append({
        "n": p["name"], "r": hit[0][-2:], "lat": round(lat, 4), "lon": round(lon, 4),
        "lo": round(lo) if lo is not None else None, "hi": round(hi) if hi is not None else None,
    })
rows.sort(key=lambda r: r["n"].lower())
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(json.dumps(rows, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
print(len(rows), "resorts ->", out)
