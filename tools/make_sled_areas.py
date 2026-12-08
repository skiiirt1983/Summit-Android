"""
Builds feature/weather/src/main/assets/areas.json: snowmobile riding areas in BC and Alberta, for the Mountain page.

Source: OpenStreetMap (ODbL) via Overpass: trails tagged snowmobile=yes/designated/permissive, ways named "... Snowmobile ...",
snowmobile route relations, and named snowmobile cabins, shelters, parking and areas. Nearby pieces (within LINK_M) are joined
into one area, named after its snowmobile trails / club / cabin. Heights come from the trails themselves: AWS Terrain Tiles
(terrarium, zoom 10, about 100 m a pixel), lowest trail point = staging, highest = summit. Never the Open-Meteo Elevation API.

Run:  python -I tools/make_sled_areas.py [cache_dir]      (cache defaults to tools/.cache, shared with make_spots.py)
Also BC government data (Open Government Licence - BC): Recreation Sites and Trails snowmobile trails and the open
snowmobile management areas (closures left out); these win over OSM areas within 10 km.
Output rows: {"n","r","lat","lon","lo","hi","k":"area"} like spots.json.
"""
import json
import math
import re
import sys
import time
import urllib.parse
import urllib.request
import zlib
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "feature/weather/src/main/assets/areas.json"
cache = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "tools/.cache"
cache.mkdir(parents=True, exist_ok=True)
UA = {"User-Agent": "summit-app-build-script"}
REGIONS = ["CA-BC", "CA-AB"]
LINK_M = 600          # pieces closer than this belong to the same area
STEP_M = 250          # height sample spacing along trails
MIN_TRAIL_KM = 3.0    # smaller trail-only clusters are dropped unless something there is named "snowmobile"
MAX_SPAN_KM = 80      # bigger clusters are corridors (rail trails, long roads): reported and dropped
SNOW = re.compile(r"snowmobile|sled(ding)? area|sledders?|snow ?machine", re.I)
GENERIC = re.compile(r"^(the )?(snowmobiles?|sled|sledding)( (club|trails?|parking( lot)?|area|shelter|cabin|staging( area)?|route|hut))*$", re.I)
JUNK = re.compile(r"ruins|by-?pass|repeater|^snowmobiles?$", re.I)
CORRIDOR = re.compile(r"rail trail|trans[- ]canada|great trail|kettle valley|highway|^hwy", re.I)


def overpass(region):
    f = cache / f"osm_sled_{region}.json"
    if f.exists():
        return json.loads(f.read_text(encoding="utf-8"))
    q = f"""[out:json][timeout:600];
area["ISO3166-2"="{region}"]->.a;
(
  way["highway"]["snowmobile"~"^(yes|designated|permissive)$"](area.a);
  way["highway"]["name"~"[Ss]nowmobile"](area.a);
  way["piste:type"="snowmobile"](area.a);
  relation["route"="snowmobile"](area.a);
  nwr["name"~"[Ss]nowmobile|[Ss]led(ding)? [Aa]rea"](area.a);
  nwr["amenity"="parking"]["snowmobile"](area.a);
);
out geom;"""
    mirrors = ["https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter",
               "https://maps.mail.ru/osm/tools/overpass/api/interpreter", "https://overpass.kumi.systems/api/interpreter"]
    data = urllib.parse.urlencode({"data": q}).encode()
    for attempt in range(4):
        for m in mirrors:
            print("Overpass", region, "via", m.split("/")[2], "...")
            try:
                with urllib.request.urlopen(urllib.request.Request(m, data=data, headers=UA), timeout=600) as r:
                    raw = r.read()
                d = json.loads(raw.decode("utf-8"))
            except Exception as e:
                print("  failed:", str(e)[:120])
                continue
            if d.get("remark") and not d.get("elements"):
                print("  remark:", d["remark"][:120])
                continue
            f.write_text(json.dumps(d), encoding="utf-8")
            return d
        time.sleep(60 * (attempt + 1))
    raise SystemExit("Overpass: every server failed")


def km(a, b):
    dy = (a[0] - b[0]) * 111.32
    dx = (a[1] - b[1]) * 111.32 * math.cos(math.radians((a[0] + b[0]) / 2))
    return math.hypot(dx, dy)


def lines_of(e):
    """Every element as a list of polylines [(lat, lon), ...]."""
    if e["type"] == "node":
        return [[(e["lat"], e["lon"])]]
    if e["type"] == "way":
        return [[(p["lat"], p["lon"]) for p in e.get("geometry", []) if p]]
    out = []
    for m in e.get("members", []):
        if m.get("type") == "way" and m.get("geometry"):
            out.append([(p["lat"], p["lon"]) for p in m["geometry"] if p])
        elif m.get("type") == "node" and "lat" in m:
            out.append([(m["lat"], m["lon"])])
    return out


def densify(line):
    if len(line) < 2:
        return list(line)
    pts = [line[0]]
    for a, b in zip(line, line[1:]):
        n = max(1, int(km(a, b) * 1000 // STEP_M))
        for i in range(1, n + 1):
            pts.append((a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n))
    return pts


# ---- 1. pieces -------------------------------------------------------------------------------------------------------
pieces = []  # dict(name, weight_kind, region, pts, trail_km)
for region in REGIONS:
    els = overpass(region)["elements"]
    print(region, len(els), "elements")
    for e in els:
        t = e.get("tags", {})
        name = (t.get("name") or "").strip()
        if t.get("highway") in ("motorway", "trunk", "primary", "secondary") or CORRIDOR.search(name):
            continue
        if name and re.search(r"\bdog ?sled", name, re.I):
            continue
        lines = [l for l in lines_of(e) if l]
        if not lines:
            continue
        trail_km = sum(km(a, b) for l in lines for a, b in zip(l, l[1:])) if e["type"] != "node" and t.get("highway") or e["type"] == "relation" else 0.0
        kind = "rel" if e["type"] == "relation" else "trail" if t.get("highway") else "place"
        pts = [p for l in lines for p in densify(l)]
        pieces.append({"name": name, "kind": kind, "region": region[-2:], "pts": pts, "km": trail_km, "snow": bool(SNOW.search(name))})
print(len(pieces), "pieces")

# ---- 2. join pieces that touch (grid of sample points, union-find) ---------------------------------------------------
parent = list(range(len(pieces)))


def find(i):
    while parent[i] != i:
        parent[i] = parent[parent[i]]
        i = parent[i]
    return i


CELL = LINK_M / 111_320  # degrees of latitude; longitude cells are wider in metres, that's fine (it only finds candidates)
grid = defaultdict(list)
for i, p in enumerate(pieces):
    for q in p["pts"][::2] + p["pts"][-1:]:
        grid[(int(q[0] / CELL), int(q[1] / CELL))].append((i, q))
for (cy, cx), items in grid.items():
    near = [it for dy in (-1, 0, 1) for dx in (-1, 0, 1) for it in grid.get((cy + dy, cx + dx), [])]
    for i, q in items:
        for j, r in near:
            if find(i) != find(j) and km(q, r) * 1000 <= LINK_M:
                parent[find(i)] = find(j)
clusters = defaultdict(list)
for i in range(len(pieces)):
    clusters[find(i)].append(pieces[i])
print(len(clusters), "clusters")


# ---- 3. name each cluster --------------------------------------------------------------------------------------------
def clean(n):
    # "Cairn (Boulder Mountain Snowmobile Trails)" -> the part in brackets when that is the snowmobile name
    m = re.search(r"\(([^)]*)\)", n)
    if m and SNOW.search(m.group(1)) and not GENERIC.match(m.group(1).strip()):
        n = m.group(1)
    n = re.sub(r"\s*\([^)]*\)", "", n).strip(" -/")
    n = n.split(" / ")[0].strip()
    return n


def pick_name(ps):
    score = Counter()
    for p in ps:
        if not p["name"]:
            continue
        n = clean(p["name"])
        if not n or GENERIC.match(n):
            continue
        w = (1000 if p["kind"] == "place" else 300 if p["kind"] == "rel" else 0) + p["km"]
        score[n] += w * (5 if p["snow"] else 1)
    if not score:
        return None
    best = score.most_common(1)[0][0]
    return best


# ---- 4. heights from terrain tiles -----------------------------------------------------------------------------------
ZOOM = 10
tiles_dir = cache / f"terrarium{ZOOM}"
tiles_dir.mkdir(exist_ok=True)


def png_rgb(raw):
    """Minimal PNG reader for 8-bit RGB / RGBA, non-interlaced (what the terrain tiles are)."""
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


_tiles = {}


def tile(tx, ty):
    if (tx, ty) in _tiles:
        return _tiles[(tx, ty)]
    f = tiles_dir / f"{tx}_{ty}.png"
    if not f.exists():
        url = f"https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{ZOOM}/{tx}/{ty}.png"
        for attempt in range(5):
            try:
                with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60) as r:
                    f.write_bytes(r.read())
                break
            except Exception as e:
                print("  retry", url, e); time.sleep(5 * (attempt + 1))
        else:
            raise SystemExit("cannot download " + url)
        time.sleep(0.05)
    _tiles[(tx, ty)] = png_rgb(f.read_bytes())
    if len(_tiles) > 400:
        _tiles.pop(next(iter(_tiles)))
    return _tiles[(tx, ty)]


def height(lat, lon):
    n = 2 ** ZOOM
    xf = (lon + 180) / 360 * n
    yf = (1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * n
    rows_, bpp = tile(int(xf), int(yf))
    px, py = int((xf - int(xf)) * 256), int((yf - int(yf)) * 256)
    r_, g_, b_ = rows_[py][px * bpp:px * bpp + 3]
    return r_ * 256 + g_ + b_ / 256 - 32768


# ---- 5. build rows ---------------------------------------------------------------------------------------------------
rows, dropped = [], Counter()
for ps in clusters.values():
    trail_km = sum(p["km"] for p in ps)
    has_snow = any(p["snow"] for p in ps)
    if trail_km < MIN_TRAIL_KM and not has_snow:
        dropped["small"] += 1; continue
    name = pick_name(ps)
    if not name:
        dropped["no name"] += 1; continue
    if not SNOW.search(name) or JUNK.search(name):  # "Powerline Trail", "South", "best guess", forest roads: not clearly a riding area
        dropped["not a sled name"] += 1; continue
    pts = [q for p in ps for q in p["pts"]]
    lats = [q[0] for q in pts]; lons = [q[1] for q in pts]
    span = km((min(lats), min(lons)), (max(lats), max(lons)))
    if span > MAX_SPAN_KM:
        dropped["corridor"] += 1
        print(f"  corridor dropped: {name} ({span:.0f} km across, {trail_km:.0f} km of trail)")
        continue
    sample = pts if len(pts) <= 4000 else pts[:: len(pts) // 4000 + 1]
    hs = [h for h in (height(*q) for q in sample) if h > -50]
    if not hs:
        dropped["no height"] += 1; continue
    lo, hi = round(min(hs)), round(max(hs))
    if hi - lo < 50:
        lo = None
    clat, clon = sum(lats) / len(lats), sum(lons) / len(lons)
    region = Counter(p["region"] for p in ps).most_common(1)[0][0]
    rows.append({"n": name, "r": region, "lat": round(clat, 4), "lon": round(clon, 4), "lo": lo, "hi": hi, "k": "area", "_km": round(trail_km)})

# Same name twice close together (two clusters of one network): keep the one with more trail.
rows.sort(key=lambda r: -r["_km"])
kept = []
for r in rows:
    if any(k["n"].lower() == r["n"].lower() and km((k["lat"], k["lon"]), (r["lat"], r["lon"])) < 25 for k in kept):
        dropped["same name nearby"] += 1; continue
    kept.append(r)
for r in kept:
    r.pop("_km")


# ---- 6. BC government data (Open Government Licence - British Columbia), preferred over OSM where both have an area -----
# Recreation Sites and Trails BC trails whose activities include snowmobiling, and the snowmobile management areas that
# are open (the ~150 legal closures for caribou are left out: never list closed land as a place to go).
WFS = "https://openmaps.gov.bc.ca/geo/pub/wfs?"


def bc_layer(key, layer, cql=None):
    f = cache / f"bc_{key}.json"
    if not f.exists():
        q = {"service": "WFS", "version": "2.0.0", "request": "GetFeature", "typeName": "pub:" + layer,
             "outputFormat": "application/json", "srsName": "EPSG:4326", "count": "5000"}
        if cql:
            q["CQL_FILTER"] = cql
        with urllib.request.urlopen(urllib.request.Request(WFS + urllib.parse.urlencode(q), headers=UA), timeout=300) as r:
            f.write_bytes(r.read())
    return json.loads(f.read_text(encoding="utf-8"))["features"]


def geo_lines(g):
    if not g:
        return []
    t, c = g["type"], g["coordinates"]
    if t == "LineString": return [c]
    if t == "MultiLineString": return c
    if t == "Polygon": return c
    if t == "MultiPolygon": return [ring for poly in c for ring in poly]
    if t == "Point": return [[c]]
    return []


def grid_inside(rings, step_km=0.5):
    """Sample points inside a polygon (even-odd rule on all rings), for the heights of an open riding area."""
    lons = [q[0] for r in rings for q in r]; lats = [q[1] for r in rings for q in r]
    dy = step_km / 111.32; dx = step_km / (111.32 * math.cos(math.radians(sum(lats) / len(lats))))
    out, y = [], min(lats)
    while y <= max(lats):
        x = min(lons)
        while x <= max(lons):
            inside = False
            for r in rings:
                for (x1, y1), (x2, y2) in zip(r, r[1:]):
                    if (y1 > y) != (y2 > y) and x < x1 + (y - y1) * (x2 - x1) / (y2 - y1):
                        inside = not inside
            if inside: out.append((y, x))
            x += dx
        y += dy
    return out


def tidy(n):
    n = re.sub(r"\s+", " ", n).strip()
    n = re.sub(r"\bSMA\b", "", n).strip()
    n = n.replace("Recreation Management Strategy", "").replace(" / Matthew Creek", "").strip(" -/")
    if n.lower().startswith("cranbrook west"):
        n = "Cranbrook West"
    n = re.sub(r"\bMtn\b\.?", "Mountain", n)
    return re.sub(r"\s+", " ", n).strip()


groups = defaultdict(list)  # name -> list of (lat, lon) sample points
act = " OR ".join(f"ACTIVITY_DESC{i} ILIKE '%snowmobil%'" for i in range(1, 11))
for f in bc_layer("rec_trails", "WHSE_FOREST_TENURE.FTEN_REC_TRAILS_SVW", act):
    pr = f["properties"]
    if pr.get("RETIREMENT_DATE"): continue
    for line in geo_lines(f["geometry"]):
        groups[tidy(pr["PROJECT_NAME"])] += densify([(q[1], q[0]) for q in line])
for f in bc_layer("sled_areas", "WHSE_WILDLIFE_INVENTORY.AMA_SNOWMOBILE_MGMT_AREAS_SP"):
    pr = f["properties"]
    if pr["AREA_USE"] == "Legal Closure" or "Closed" in (pr["AREA_MANAGEMENT_CLASS"] or "") or pr.get("AREA_POLYGON_RETIRED_DATE"):
        continue
    rings = geo_lines(f["geometry"])
    groups[tidy(pr["SNOWMOBILE_AREA_NAME"])] += [(q[1], q[0]) for r in rings for q in r] + grid_inside(rings)
bc_rows = []
for name, pts in groups.items():
    lats = [q[0] for q in pts]; lons = [q[1] for q in pts]
    if km((min(lats), min(lons)), (max(lats), max(lons))) > MAX_SPAN_KM:
        print("  BC too big:", name); continue
    sample = pts if len(pts) <= 4000 else pts[:: len(pts) // 4000 + 1]
    hs = [h for h in (height(*q) for q in sample) if h > -50]
    if not hs: continue
    lo, hi = round(min(hs)), round(max(hs))
    bc_rows.append({"n": name, "r": "BC", "lat": round(sum(lats) / len(lats), 4), "lon": round(sum(lons) / len(lons), 4),
                    "lo": lo if hi - lo >= 50 else None, "hi": hi, "k": "area"})
print(len(bc_rows), "areas from BC government data")
osm_kept = [r for r in kept if not any(km((r["lat"], r["lon"]), (b["lat"], b["lon"])) < 10 for b in bc_rows)]
print(len(kept) - len(osm_kept), "OSM areas replaced by BC ones within 10 km")
kept = bc_rows + osm_kept
kept.sort(key=lambda r: r["n"].lower())
OUT.write_text(json.dumps(kept, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
print(len(kept), "sled areas;", dict(dropped))
print(OUT, OUT.stat().st_size // 1024, "KB")
