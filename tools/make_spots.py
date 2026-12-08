"""Builds feature/weather/src/main/assets/spots.json: named peaks and passes with a base and a summit height.

Usage: python -I tools/make_spots.py [cache_dir] [CA-BC CA-AB ...]
  cache_dir defaults to tools/.cache (git-ignored). Re-running reuses everything already downloaded.

Steps:
 1. OpenStreetMap (Overpass API): natural=peak with name and ele; mountain_pass=yes or natural=saddle with a name.
 2. Summit height (hi) = the OSM ele (metres; "ft" values converted). Passes without ele get it from step 3.
 3. Base height (lo): AWS Terrain Tiles (open data; SRTM, GMTED, Canadian CDEM...), 8 points on a ring 4 km around the
    spot; the lowest is the base, but never more than 1,500 m below the summit. About 1,000+ map tiles, cached.
Each row: n name, r region (BC/AB), lat, lon, lo, hi (metres), k kind ("peak" or "pass").
Data: OpenStreetMap contributors (ODbL); elevation: Terrain Tiles (Mapzen / AWS Open Data: SRTM, GMTED, NRCan CDEM).
"""
import json
import math
import re
import sys
import time
import urllib.parse
import urllib.request
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "feature/weather/src/main/assets/spots.json"
args = sys.argv[1:]
cache = Path(args.pop(0)) if args and not args[0].startswith("CA-") else ROOT / "tools/.cache"
regions = args or ["CA-BC", "CA-AB"]
cache.mkdir(parents=True, exist_ok=True)
UA = {"User-Agent": "summit-app-build-script"}
RING_KM, RING_N, MAX_DROP = 4.0, 8, 1500


def fetch(url, data=None, tries=6):
    wait = 5
    for _ in range(tries):
        try:
            req = urllib.request.Request(url, data=data, headers=UA)
            with urllib.request.urlopen(req, timeout=300) as r:
                return r.read().decode("utf-8")
        except Exception as e:  # busy server, rate limit, timeout: back off and retry
            print("  retry in", wait, "s:", e)
            time.sleep(wait)
            wait = min(wait * 2, 120)
    raise SystemExit("giving up on " + url)


def overpass(region):
    f = cache / f"osm_{region}.json"
    if f.exists():
        return json.loads(f.read_text(encoding="utf-8"))
    q = f"""[out:json][timeout:600];
area["ISO3166-2"="{region}"]->.a;
(node["natural"="peak"]["name"]["ele"](area.a);
 node["mountain_pass"="yes"]["name"](area.a);
 node["natural"="saddle"]["name"](area.a););
out body;"""
    # The main server is often full: try the public mirrors in turn, a few rounds.
    mirrors = ["https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter",
               "https://overpass.private.coffee/api/interpreter", "https://maps.mail.ru/osm/tools/overpass/api/interpreter"]
    data = urllib.parse.urlencode({"data": q}).encode()
    for attempt in range(4):
        for m in mirrors:
            print("Overpass", region, "via", m.split("/")[2], "...")
            try:
                req = urllib.request.Request(m, data=data, headers=UA)
                with urllib.request.urlopen(req, timeout=600) as r:
                    d = json.loads(r.read().decode("utf-8"))
            except Exception as e:
                print("  failed:", e)
                continue
            if d.get("remark") and not d.get("elements"):
                print("  remark:", d["remark"])
                continue
            f.write_text(json.dumps(d), encoding="utf-8")
            return d
        time.sleep(60 * (attempt + 1))
    raise SystemExit("Overpass: every server failed")


def metres(s):
    if not s:
        return None
    s = s.strip().lower().replace(",", "")
    m = re.match(r"^(-?\d+(?:\.\d+)?)\s*(m|ft|feet|')?", s)
    if not m:
        return None
    v = float(m.group(1)) * (0.3048 if m.group(2) in ("ft", "feet", "'") else 1)
    return round(v) if 0 < v < 4800 else None


spots = []
for region in regions:
    for e in overpass(region)["elements"]:
        t = e.get("tags", {})
        name = t.get("name", "").strip()
        if not name:
            continue
        kind = "peak" if t.get("natural") == "peak" else "pass"
        hi = metres(t.get("ele"))
        if kind == "peak" and hi is None:
            continue
        spots.append({"n": name, "r": region[-2:], "lat": round(e["lat"], 4), "lon": round(e["lon"], 4), "hi": hi, "k": kind})
print(len(spots), "spots from OSM")

# Same name within about 1 km: keep one (OSM sometimes has a peak twice).
seen, uniq = {}, []
for s in spots:
    key = (s["n"].lower(), round(s["lat"] * 100), round(s["lon"] * 100))
    if key not in seen:
        seen[key] = True
        uniq.append(s)
spots = uniq


def ring(lat, lon):
    pts = []
    for i in range(RING_N):
        a = 2 * math.pi * i / RING_N
        pts.append((round(lat + RING_KM / 111.32 * math.cos(a), 4),
                    round(lon + RING_KM / (111.32 * math.cos(math.radians(lat))) * math.sin(a), 4)))
    return pts


# Ground heights from AWS Terrain Tiles (open data, "terrarium" PNGs: height = R*256 + G + B/256 - 32768 metres).
# Zoom 10 is about 100 m per pixel here: plenty for "the lowest ground 4 km away". Tiles are cached, so re-runs are quick.
# (The Open-Meteo Elevation API counts every point as one call: 79,000 points would take about 8 days of its free limit.)
ZOOM = 10
tiles_dir = cache / f"terrarium{ZOOM}"
tiles_dir.mkdir(exist_ok=True)


def png_rgb(raw):
    """Minimal PNG reader for 8-bit RGB / RGBA, non-interlaced (what the terrain tiles are). Returns rows of bytes and bytes per pixel."""
    assert raw[:8] == b"\x89PNG\r\n\x1a\n"
    i, idat, w, h, bpp = 8, b"", 0, 0, 3
    while i < len(raw):
        n = int.from_bytes(raw[i:i + 4], "big"); typ = raw[i + 4:i + 8]; body = raw[i + 8:i + 8 + n]
        if typ == b"IHDR":
            w, h = int.from_bytes(body[0:4], "big"), int.from_bytes(body[4:8], "big")
            assert body[8] == 8 and body[12] == 0, "unsupported PNG"
            bpp = {2: 3, 6: 4}[body[9]]
        elif typ == b"IDAT":
            idat += body
        i += 12 + n
    data = zlib.decompress(idat)
    stride = w * bpp
    rows, prev, p = [], bytearray(stride), 0
    for _ in range(h):
        f = data[p]; line = bytearray(data[p + 1:p + 1 + stride]); p += 1 + stride
        if f == 1:
            for x in range(bpp, stride): line[x] = (line[x] + line[x - bpp]) & 255
        elif f == 2:
            for x in range(stride): line[x] = (line[x] + prev[x]) & 255
        elif f == 3:
            for x in range(stride): line[x] = (line[x] + ((line[x - bpp] if x >= bpp else 0) + prev[x]) // 2) & 255
        elif f == 4:
            for x in range(stride):
                a = line[x - bpp] if x >= bpp else 0; b = prev[x]; c = prev[x - bpp] if x >= bpp else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append(bytes(line)); prev = line
    return rows, bpp


def tile_xy(lat, lon):
    n = 2 ** ZOOM
    xf = (lon + 180) / 360 * n
    yf = (1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * n
    return int(xf), int(yf), int((xf - int(xf)) * 256), int((yf - int(yf)) * 256)


points = []
for s in spots:
    points += ring(s["lat"], s["lon"]) + ([(s["lat"], s["lon"])] if s["hi"] is None else [])
points = list(dict.fromkeys(points))
by_tile = {}
for p in points:
    tx, ty, px, py = tile_xy(*p)
    by_tile.setdefault((tx, ty), []).append((p, px, py))
print(len(points), "ground heights from", len(by_tile), "terrain tiles")
elev = {}
for k, ((tx, ty), pts) in enumerate(sorted(by_tile.items())):
    f = tiles_dir / f"{tx}_{ty}.png"
    if not f.exists():
        url = f"https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{ZOOM}/{tx}/{ty}.png"
        req = urllib.request.Request(url, headers=UA)
        for attempt in range(5):
            try:
                with urllib.request.urlopen(req, timeout=60) as r:
                    f.write_bytes(r.read())
                break
            except Exception as e:
                print("  retry", url, e); time.sleep(5 * (attempt + 1))
        else:
            raise SystemExit("cannot download " + url)
    rows_, bpp = png_rgb(f.read_bytes())
    for p, px, py in pts:
        r_, g_, b_ = rows_[py][px * bpp:px * bpp + 3]
        elev[f"{p[0]},{p[1]}"] = r_ * 256 + g_ + b_ / 256 - 32768
    if k % 100 == 0:
        print(f"  {k}/{len(by_tile)} tiles")
rows = []
for s in spots:
    hi = s["hi"]
    if hi is None:
        h = elev.get(f"{s['lat']},{s['lon']}")
        hi = round(h) if h is not None and h > 0 else None
    if hi is None:
        continue
    ground = [elev.get(f"{p[0]},{p[1]}") for p in ring(s["lat"], s["lon"])]
    ground = [g for g in ground if g is not None and g > -50]
    lo = None
    if ground:
        lo = max(round(min(ground)), hi - MAX_DROP)
        if lo >= hi - 50:  # flat or bad data: no base, the page shows one band
            lo = None
    rows.append({"n": s["n"], "r": s["r"], "lat": s["lat"], "lon": s["lon"], "lo": lo, "hi": hi, "k": s["k"]})
rows.sort(key=lambda r: r["n"].lower())
OUT.write_text(json.dumps(rows, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
peaks = sum(1 for r in rows if r["k"] == "peak")
print(len(rows), "spots:", peaks, "peaks,", len(rows) - peaks, "passes,", sum(1 for r in rows if r["lo"] is None), "without a base")
print(OUT, OUT.stat().st_size // 1024, "KB")
