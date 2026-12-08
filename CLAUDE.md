# CLAUDE.md - Summit (Android)

Read this first. It is the handoff for any new session. Last updated 2026-12-05 (end of the second session: Paul's Dec-5 change list done), last commit `c132bbd` plus the CLAUDE.md update after it.

**Next big job (planned 2026-12-07, not started):** make Summit more than a ski hill app. The design and the build order are in the last section, "Plan: beyond ski hills". Read it before starting.

## What this is
**Summit** is a free, open-source, standalone Android app (package `app.summit.home`, repo `C:\dev\summit-android`, version 0.1.0, minSdk 26, targetSdk 35). It is a modular, very visual home/weather app for Paul (user), who skis in BC/Alberta. It replaces a costly ESP32 hardware project (`C:\dev\project-summit`, a different repo with its own huge CLAUDE.md about flashing a board: **none of its flash/way-back/test-limit rules apply here**, this is a phone app and nothing is flashed).

- Feature order Paul set was Mountain -> Radar -> Weather -> Calendar -> Alarms. Mountain, Weather and Radar exist; **Calendar and Alarms were dropped on 2026-12-05** (the phone already has them).
- Look: **"Frosted Glacier"**: frosted glass cards over a dark aurora background, ice-blue accents, rounded 26dp cards, chamfered glass edge, grain and per-card random "cracks". Paul wants it to look stunning ("WOW"), dark, rounded, high-tech.
- Paul's product taste: **"I love the data already, just want everything. Too much is good."** More graphs/tiles are welcome, but keep the screen tidy and evenly paired (rows of equal tiles, no orphan tile). Keep a map or picture for the thing it shows ("keep the radar screen for radar things": status text lives under the controls, not on the map).
- Test devices: Paul's **S22 Ultra, serial `R5CT4466SSR`** (dev mode, USB) and the emulator. Paul tests the build himself during the day and reports back in the evening.

## Working style with Paul (important)
- Concise, **result first, then what he needs to do**. Plain words, he is not a developer. Say plainly what was and was not tested on the phone (e.g. "portrait only", "not rechecked after the fix").
- He gives many small design requests in a row, sometimes mid-turn. Do them one at a time, build, install, **look at a screenshot**, commit, then report.
- Commit locally with small commits (repo is local, no remote). Commit message footer: `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Never push or publish anything.
- Never put Paul's email or personal details into outside requests.
- Ask before big or irreversible things; otherwise pick the obvious default and say so.
- Paul does not want Claude to change the phone's settings permanently: restore rotation and stay-awake after tests (commands below).

## Modules and files (Gradle: `:app`, `:core`, `:feature:weather`, `:feature:mountain`, `:feature:radar`)
Kotlin 2.5, AGP 9.5.3, Compose BOM 2026.12.00, Material3 (only `Text` really), activity-compose. No map library, no image library, no DI. Network is plain `HttpURLConnection` on `Dispatchers.IO`.

| Module | Files | What |
|---|---|---|
| `:app` | `MainActivity.kt`, `SettingsOverlay.kt` | Pager (3 pages), page dots, Settings/Place/Resort overlays, location permission wiring |
| `:core` | `Glass.kt`, `Tokens.kt`, `Units.kt`, `SettingsCorner.kt`, `Buttons.kt`, `Chrome.kt`, `DevOptions.kt`, drawables `ic_settings_cog` | `AuroraBackground`/`rememberAuroraState`, `GlassCard`, `Dim` tokens, `Ice` colours, units, the cog and C/F pill, `GlassButton`/`GpsIcon`/pull-to-refresh, `Chrome` (hides the cog under full-screen overlays) |
| `:feature:weather` | `WeatherHome.kt`, `Cards.kt`, `WeatherData.kt`, `PlaceSearch.kt`, `SharedPlace.kt`, `MyLocation.kt` | Weather tiles page, Open-Meteo parsing, place search, the shared current place, phone location |
| `:feature:mountain` | `MountainHome.kt`, `MountainData.kt`, `MountainGraphs.kt`, `MountainArt.kt`, `HeadsUp.kt`, `ResortSearch.kt` | Ski report page |
| `:feature:radar` | `RadarHome.kt`, `RadarData.kt`, `Borders.kt`, assets `borders_international.txt`, `borders_provincial.txt` | Radar page |

Rules of thumb:
- **Library modules cannot see the app's `R`.** A drawable used by a library composable must live in that library's `res` (the cog drawables live in `core`).
- Mountain depends on weather (resort list, `SharedPlace`, `Place`); radar depends on core + weather. App depends on all.
- Add new modules in `settings.gradle.kts` and `app/build.gradle.kts` (copy `feature/radar/build.gradle.kts`, change the namespace).
- `Dim` tokens (`cardRadius 26dp`, `cardPad 16`, `gap 14`, `screenPad 16`) are shared: use them.
- Compose gotchas hit this session: missing imports for `clickable`, `padding`, `RoundedCornerShape` in new files; `Modifier.align` needs a `Column`/`Box` scope; Kotlin string templates with `$` inside PowerShell here-strings must use single-quoted `@'...'@`.

## App shell (`MainActivity.kt`)
- `HorizontalPager` with **3 pages: 0 Mountain, 1 Weather (the start page), 2 Radar.** `rememberPagerState(initialPage = 1) { 3 }`. Page dots at the bottom (`repeat(3)`).
- Overlays on top of the pager via a `Screen` enum: `Settings`, `PlaceSearch`, `ResortSearch`.
- Radar gets `active = pager.currentPage == 2`: **it downloads nothing until it is the page on screen.**
- `Units.init(ctx)` is called in `Summit()`.

## The settings cog and C/F pill (`core/SettingsCorner.kt`) - Paul confirmed this exact behaviour ("perfection"), do not change it
- Each page (Mountain, Weather, Radar) places its own copies in its root Box, so both **slide sideways with the page**: `SettingsCorner(onOpenSettings) { scrollState.value }` (the cog) and `UnitPill { scrollState.value }` (C/F).
- **The cog scrolls away with the page content** (offset by the page's scroll position). **The C/F pill stays pinned over the top** while scrolling, so units can be changed mid-screen.
- Portrait: cog top right, pill under it. Landscape: pill left of the cog; **once the page has scrolled ~37 dp (the cog has moved up past the pill's row) the pill slides (220 ms) into the far-right corner, and slides back left when scrolling up brings the cog back**.
- Both are `GlassButton`s (frosted rounded plate, lit top edge, shrink on touch). The cog image is a full-colour PNG (`design/settings-cog-full.png` is the master).
- `Chrome.hide(true)` hides the cog while an opened graph (Mountain) or the full-window radar is up.
- **The C/F pill is the "main" unit setting**: it sets *every* unit metric (C) or imperial (F) at once (`Units.set`).
- History: Paul flipped this several times in the session (fixed overlay in MainActivity, cog pinned, etc.). The final answer is above; the MainActivity does NOT draw a cog.

## Settings screen (`app/SettingsOverlay.kt`) - the "menus"
Opened by the cog. Blocks, top to bottom (rows use `ToggleRow` with an on/off switch, or `SettingsRow`):
1. **Weather location** - shows the current place. Switch *Use my phone's GPS* (on = follows the phone; off = `SharedPlace.stopFollowing`, back to the last hand-picked place), row *Search for a place*.
2. **Mountain page resort** - shows the pinned resort or "Nearest to the weather location". Switch *Nearest resort* (on = `onFollowLocation`; off = opens the resort chooser), row *Choose a ski resort*.
3. Amber location-problem text (from `SharedPlace.problem`) when location failed.
4. **Units** (`UnitsBlock`): Temperature (°C/°F) and Distance (km/mi) pill rows. Distance sets distance, visibility, wind, snow, rain, heights and pressure together.
5. **Developer tools** switch (off by default, hidden): when on shows the Developer block: **Run all tests** (steps through every time-of-day x weather sky, the three snow strengths, and the six mountain shapes, 3.5 s each, then resets; go to the Mountain page to watch; an amber label on the mountain says what is showing), Time of day, Weather, Snow strength and Mountain shape chips, *Simulate: location not found*, *Clear the location warning*, *Reload the weather now*, *Reset test switches*. **Remove the Developer block (and `DevOptions`) before any release.**
6. Credits line: "Weather: Open-Meteo.com (CC BY 4.0). Ski areas: OpenSkiMap / OpenStreetMap contributors (ODbL)." (Radar's own credits are at the bottom of the Radar page.)

## Units (`core/Units.kt`) - read before touching any number with a unit
- All data is fetched **metric/Celsius**; `Units` only converts for display. Never convert twice and never store converted values.
- State (Compose `mutableStateOf`, saved in SharedPreferences `summit_units`): `fahrenheit` (temperature), `mph` (wind), `inches` (snow, snow depth, rain), `feet` (heights), `miles` (distance, visibility), `inHg` (pressure).
- Setters: `set(ctx, imperial)` = all six (the C/F pill); `setTemp`; `setDistance` = all five non-temperature; plus per-measurement `setWind`, `setSnow`, `setHeight`, `setMiles`, `setPressure` (used by the per-graph toggles). Old installs that saved only `fahrenheit` use it as the default for the rest.
- Converters: `t(c)` (temperature), `delta(c)` (difference, no +32), `speed(kmh)`, `snow(cm)`, `len(m)`, `dist(km)`, `press(kPa)`, `rain(mm)`; labels `symbol`, `speedUnit`, `snowUnit`, `lenUnit`, `distUnit`, `pressUnit`.
- `Units.key` changes when any unit changes: **use it as a `remember` key** for anything built from converted values (graph tiles, Heads Up lines). Plain reads of the state also recompose.
- **Per-graph toggle:** in the opened (big) graph view there is a small pill pair at the top right (`UnitToggle` in `MountainGraphs.kt`): Temperature/Feels like/Highs and lows -> °C/°F; Summit wind -> km/h, mph; Snow 10 days/Snow by hour/Snow depth -> cm, in; Freezing level -> m, ft; Pressure -> kPa, inHg; Visibility -> km, mi. It changes only that measurement, is saved, and is overwritten again when the Distance row or the C/F pill is used. (Paul asked: "maybe pressure and the others have their own toggle in the big graphs and they stay persistent".)
- **Tested on the phone:** Pressure toggle (inHg, survives an app restart). **Not exercised:** the other per-graph toggles, mixed combinations such as C with ft.

## Mountain page (`feature/mountain`)
- Header: resort name (tap = ski-area search), range line ("lo to hi m - weather description"), optional amber notice (location problem, or "nearest ski area is X km away" when > 60 km and following the phone).
- **Hero mountain card**: painted mountain per resort (`MountainShape`, six unique types chosen from the name hash, dev switch can force 1-6), to-scale elevation readings (summit/mid/base chips: temperature, feels like, wind), sky by time of day and weather, animated snow/rain/cloud, 3D pines, **crescent moon and sun in the top left** (Paul: nothing sun/moon top right; clouds are fine there).
- **Heads Up**: goggles (top right of the hero tile, fixed-size image, `ic_drawer_goggles`) open a panel **exactly the size of the mountain tile** that slides in from the tile's right edge (no screen blur, no moving goggles; Paul: "looks great as is"). Lines: rain possibility by band, gusts (warning at 70 km/h), freezing level range, **Sunrise and Sunset on separate lines** (capital S). Built by `buildHeads` in `HeadsUp.kt`; `MountainData.heads` is a lambda so it is built in the current units (`remember(d, Units.key)`).
- **Stat tiles (8)**, 4 across in landscape, 2 in portrait: Snow last 24 h, Snow next 24 h, Freezing level, Humidity, Cloud cover, Peak gust 24 h, Today (high, low), Next storm. (Pressure number tile was dropped on Paul's yes so the count pairs evenly; Summit wind, Snow depth, Visibility number tiles were dropped earlier as duplicates of graphs.)
- **Graph tiles (12)**, tap to open big (overlay card, Back or tap outside closes): Snow 10 days, Snow by hour (bars), Temperature (3 bands), Freezing level (with dashed band-elevation lines), Summit wind (wind + gusts + dashed 70 km/h line), Feels like, Pressure, Precip chance, Humidity, Visibility, Snow depth, Highs and lows. (Cloud cover graph removed as duplicate.)
- Charts are Canvas based (`LineChart` in `MountainGraphs.kt`): gridlines, shaded past, vertical "now" line, weekday letters at midnights, **the "now" value is ringed and labelled** on mini (wind only) and big charts, dashed `Ref` lines, fill, bars, forced ranges for percentages. Hourly window = 24 h back to 48 h ahead (`Hourly.nowIdx`).
- Units: pressure arrives as hPa and is shown as kPa (x0.1) or inHg; visibility m -> km; snow depth m -> cm.
- Data: Open-Meteo, one request per band (`elevation=`) plus hourly series; refresh every 15 min and on a Developer "Reload". Ski areas: bundled OpenSkiMap list of BC and Alberta resorts with base/top elevations (`Resorts`, in the weather module), search lists them first. Resort choice: `ResortStore` (pin / follow location). Manual choices clear location warnings.

## Weather page (`feature/weather`)
- Frosted tiles: Sun arc (sunrise/sunset), date, Temperature (with H/L and a gauge), Feels like (word + difference), Cloud cover, Precipitation (chance, mm/in now), Visibility, Wind (compass, speed + unit + direction), more. 2 columns portrait, 5 landscape (compact mode via `LocalCompact`).
- Header shows the place; tap to search (Open-Meteo geocoding, "Use my location" row first). `SharedPlace` holds place, `following` (phone location), `problem` (amber warning, tappable).
- The place also drives Radar.

## Radar page (`feature/radar`) - built at the end of this session
- Shows the **last hour (6 pictures, 12 min apart) and the next hour (5 pictures)** looping, rain and snow, over NASA terrain, centred on `SharedPlace.place`.
- Data (`RadarData.kt`), all open, no keys:
  - Observed: Environment Canada GeoMet WMS `https://geo.weather.gc.ca/geomet`, layers `RADAR_1KM_RRAI` (rain) and `RADAR_1KM_RSNO` (snow); it includes the US NEXRAD composite. Time dimension 6-minute steps; latest time read from `GetCapabilities` (`default` attribute). Forecast: layers `Radar_1km_RainPrecipRate-Extrapolation` and `Radar_1km_SnowPrecipRate-Extrapolation` with `time=` in the future (the service's own extrapolation, up to about +72 min). WMS 1.3.0 EPSG:4326 uses **lat,lon** bbox order.
  - Terrain: NASA GIBS `https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi`, layers `BlueMarble_ShadedRelief,Coastlines_15m`, WMS **1.1.1** (lon,lat order), JPEG 640 px. Fetched only while Terrain is on, once per place + range.
  - Picture box = square around the place, range km each way (`box()`: equirectangular, longitude span scaled by cos(lat)); 420 px per radar picture; 4 concurrent requests; frames with no pixels are detected by scanning alpha (`hasPixels`) to show "No rain or snow within X".
  - Borders: Natural Earth 10 m lines (public domain) clipped to North America and simplified, stored as text assets (`borders_international.txt`: 161 lines; `borders_provincial.txt`: 2362 lines; each line = `lon,lat lon,lat ...`). Regenerate with a script like the one used (download `ne_10m_admin_0_boundary_lines_land` and `ne_10m_admin_1_states_provinces_lines` geojson from github.com/nvkelso/natural-earth-vector, clip to lat 17-72, lon -170 to -50, Douglas-Peucker 0.004 deg). `Borders.fit()` pre-projects the lines that touch the current box to 0-1 coordinates.
- Drawing (`MapCanvas`): dark base, optional terrain + 40% scrim, rain then snow bitmaps, **provincial/state borders dotted, country borders dashed** (white), optional dashed range rings at 50% and 98% with labels in the chosen distance unit, place dot.
- Controls (below the map in portrait, right of it in landscape): Play/Pause, range **100 / 200 / 400 km** (shown as mi when Distance is imperial; saved), **Terrain** and **Rings** toggles (independent, saved, default on), then the OBSERVED/FORECAST label with clock time and "N min ago / Now / in N min", a status line (loading, error, no precipitation), the **scrubber** (one segment per picture, blue = observed, amber = forecast; tap one to stop the loop there), and the credits text.
- **Tap the map** -> it fills the window on a fully opaque dark backdrop (like the opened graphs), with a small time label in its corner; tap again or Back to close.
- Landscape: map is the full height (`maxHeight - 12dp`, at most `maxWidth - 240dp`), title and controls on the right (title has 130dp end padding to clear the cog).
- Refresh: every 6 min while the page is active; retry after 30 s on failure. Prefs: SharedPreferences `summit_radar` (`range`, `terrain`, `rings`).
- **Tested on the phone:** portrait at 200 and 400 km (rain over Vancouver Island visible), landscape layout and tap-to-expand, borders, toggles shown on. **Not tested:** the Terrain/Rings buttons switched off, loop smoothness, a refresh after 6 min, 100 km, mi labels, other places, offline behaviour. No legend for rain intensity yet; no tap-to-pick rain/snow.

## Glass look (`core/Glass.kt`) - keep consistent
- `GlassCard(aurora, modifier, title, index, inset, content)` - frosted card with chamfered edge, shadow, grain, per-card random crack pattern (saved with `rememberSaveable` so it survives scrolling/rotation) and a staggered entrance animation played once. `index` staggers the entrance. Cards inside overlays use `index = 0` (so the opened graph/radar animates in; a screenshot taken instantly shows a half-faded card).
- `AuroraBackground(rememberAuroraState())` - the moving dark aurora; every page makes its own.
- Past performance work (commit `8c54be8`): no live blur, a cached ice layer, always-built flow layout, release build type. **Judge speed on a release build**, never debug. Do not add live blur.
- `LocalCompact` shrinks cards in landscape.

## Build, install, test (Windows, PowerShell)
```
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"; $env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"
cd C:\dev\summit-android; .\gradlew.bat :app:assembleRelease
$adb="$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"; $ph="R5CT4466SSR"
& $adb -s $ph install -r app\build\outputs\apk\release\app-release.apk
& $adb -s $ph shell am force-stop app.summit.home; & $adb -s $ph shell am start -n app.summit.home/.MainActivity
```
- A build takes about 30-45 s. Check `BUILD SUCCESSFUL`; errors print as `e: file:///...`. Filter with `Select-String -Pattern "^e: |BUILD FAILED|BUILD SUCC"`.
- **Screenshots:** `adb shell screencap -p /sdcard/x.png` then `adb pull`, then look at it with the Read tool. The phone is 1440x3088 (portrait); Read shows it scaled to 1201x2576, so **multiply displayed coordinates by 1.2** for `adb shell input tap`. Landscape is 3088x1440 (displayed 2576x1201).
- **Keep the phone awake while testing:** `adb shell svc power stayon true`, `input keyevent KEYCODE_WAKEUP`. **If the phone locks (screenshots come out black, `dumpsys window | Select-String mCurrentFocus` shows `Bouncer`) Claude cannot unlock it** (`wm dismiss-keyguard` fails on a secure lock): ask Paul to unlock.
- **Rotate for tests:** `settings put system accelerometer_rotation 0` then `user_rotation 0` (portrait) or `1` (landscape). **Always restore afterwards:** `settings put system user_rotation 0; settings put system accelerometer_rotation 1; settings put global stay_on_while_plugged_in 0`, and `am force-stop app.summit.home`.
- Useful taps (portrait, original pixels): cog about (1306, 246); C/F pill about (1330, 330); swipe between pages with `input swipe 1200 1500 200 1500 300` (to the right page) / reverse.
- Scrolling with `input swipe` works; run long swipes in the background (`Start-Process`) to capture a mid-swipe frame.
- There are no unit tests or CI yet. Host tests were a thing in the ESP project only.

## Editing tips (this machine)
- Files are LF in the working tree; git prints "LF will be replaced by CRLF" warnings (harmless). When scripting edits in PowerShell, read with `.Replace("`r`n","`n")`, assert each anchor exists exactly where expected, and write back. A small helper `EditFile($path, @(@($old,$new), ...))` was used all session (multi-pair arrays need `@( @(a,b), @(c,d) )`, a single pair needs `,@(a,b)`). Prefer the Edit tool for single edits.
- Python on Windows needs `C:/dev/...` paths, not `/c/dev/...`.
- `git add -A; git commit -q -m "..."` - the PowerShell tool reports exit code 255 after git writes warnings even when the commit succeeded: check `git log --oneline | Select -First 1`.
- Long builds can be moved to the background by the tool; wait for its notification, then read its output file.

## Data sources and licences (keep the credits in step)
- Open-Meteo (CC BY 4.0): forecast, geocoding. Ski areas: OpenSkiMap / OpenStreetMap contributors (ODbL).
- Radar: Environment Canada GeoMet (Open Government Licence - Canada) and NOAA. Terrain: NASA GIBS. Borders: Natural Earth (public domain).
- Avalanche forecasts: not used. (In the ESP project Paul dropped avalanche features because no openly licensed BC danger forecast exists; do not propose them.)

## Decisions already made (do not re-litigate)
- Heads Up is a panel only inside the mountain tile; goggles stay put; no blur.
- Sun/moon top left; moon is a true crescent.
- Settings = a cog top right (not the old bottom pill). Cog and C/F sit inside each page and slide with it; cog scrolls with content, C/F stays pinned (see the cog section).
- Calendar and Alarms are dropped (the phone has them).
- Goggles have no visible button plate (press effect only).
- Weather is the default start page; Mountain left, Radar right.
- Units: two switches in Settings (temperature, distance) + the C/F pill for both + per-graph toggles for single measurements (saved).
- Pressure number tile removed; the pressure graph stays.
- Radar: terrain and rings are separate switches; borders always on; status text not on the map.

## Session 2 changes (2026-12-05 evening, from Paul's `C:\dev\paul\Dec-5-Changes.txt`)
All built, installed on the S22, committed. Where this differs from older text above, this wins.
- **Weather page:** Wind tile: speed number top right level with the "WIND" title (unit and compass under it), small centred dial, thick arrow. The arrow sways: amplitude from gust vs current speed (`gustKmh` from `wind_gusts_10m`; gust close to speed = big +-20 deg swings, big gap = nearly still, in between = medium, scaled by overall strength). Date tile: the right-hand bar is gone.
- **Mountain page:** stat tiles are centred (value and note). Heads Up panel scrolls (Sunset was cut off in landscape). Header: resort name plus a GPS button (see below).
- **GPS button** (`GlassButton` + `GpsIcon` next to the resort name): lit only while `SharedPlace.following` AND the shown resort is the nearest to the place (a resort pinned by hand turns it off); blinks while the phone is being asked (`SharedPlace.locating`, the lookup can take several seconds); a toast "Using your location: X" on success. Tapping when off clears any pinned resort and polls the GPS; tapping when lit calls `SharedPlace.stopFollowing` (back to the last hand-picked place, `PlaceStore.loadManual`, saved as `manual_*` prefs).
- **Kootenay Boundary:** a geocoder name containing "Kootenay Boundary" is shown as "Big White Ski Resort" (`MyLocation.kt` `placeName`). Name only; the coordinates stay the real GPS ones.
- **Pull to refresh** (Weather and Mountain): pulling past the top or bottom of the scroll (also in landscape where nothing scrolls) shows a centred pill "Pull to refresh / Release to refresh / Refreshing..." and reloads. `PullRefresh`, `rememberPullRefresh`, `RefreshBadge` in `core/Buttons.kt`; a nested-scroll connection on the scrolling column.
- **Buttons feel like buttons:** `GlassButton` (`core/Buttons.kt`): frosted plate with lit top edge; shrinks to 0.82 the instant it is touched, holds ~90 ms even on a quick tap, then springs back with a bounce. `plate = false` (goggles) = no visible plate, same press motion. Used for the cog, C/F pill, goggles, GPS button.
- **Settings polish:** see the Settings section above (switch rows, renamed sections, Developer hidden, Run all tests).
- **Not tested on the phone:** pull to refresh, Run all tests, Heads Up scrolling in landscape, the GPS button's blinking and its hand-picked-resort off state, the wind-arrow sway in motion, the cog/pill on Radar, the pill slide when scrolling back up in landscape.
- **adb in Git Bash:** set `MSYS_NO_PATHCONV=1` or `/sdcard` paths get mangled. Toasts do not show in screenshots reliably.

## Open items / ideas (nothing here is started unless stated)
- Start the next session by asking Paul how the Dec-5 changes feel after a day of use, especially the not-yet-tested items listed in Session 2.
- **Calendar and Alarms are dropped** (Paul, 2026-12-05: the phone already has both). The app is Mountain, Weather and Radar. Ask Paul what, if anything, comes next.
- Radar polish ideas (not requested): rain-intensity legend, tap to read rain/snow type or rate, animation smoothness check, caching pictures between visits, a Radar module on/off.
- Mountain polish noted but not done: dawn/dusk/rain/fog looks and snow effects not re-checked after the last changes; landscape opened-graph view not rechecked; snow-by-hour bars not seen with real snow in the forecast; long resort names next to the cog/C-F pill not checked on small screens.
- Before any release: remove the Developer block (and `DevOptions`), add a proper About/credits screen, check attribution wording, consider moving the Radar credits there, add a real app icon check (`design/` has the icon sources), decide on a Play Store / F-Droid path (Paul wants it free and open source; no licence file chosen yet).
- Known limits: the Radar forecast is extrapolation only (no model); radar frames cover only North America; the ski-area list is BC and Alberta only; Open-Meteo has no radar-based nowcast.

## Plan: beyond ski hills (agreed with Paul 2026-12-07, not started)
Docs only so far: nothing below is built. Paul will build it in a local Claude Code session with the S22 plugged in, one step at a time, using the usual build / install / screenshot / commit loop above. Where this plan leaves a choice open it says so: ask Paul, do not guess.

### Why
Make the Mountain page useful for snowmobilers and anyone else heading into the mountains, not only to ski hills. The places they go are peaks, passes, ranges, staging areas and backcountry zones, not resorts.

### What kind of app this is (sets the scope)
- **A plan-ahead app.** People check it at home before they leave, often the day before. The forecast data is good enough for that.
- **Offline use and "no cell coverage" use are NOT goals.** Do not build offline caches, map downloads or coverage features.

### Hard rules (apply to every step)
1. **No avalanche data or features of any kind, no Avalanche Canada, and do not bring the topic up with Paul or in the app.** The usable data is paywalled and Paul will not support it. (The older note under "Data sources" says the same.)
2. **Liability split.** Ski areas (controlled boundaries) may get recommendations, as today (e.g. "lifts could be held"). **Every other place gets pure weather facts only**: no safety wording, no "good to ride", "safe", "dangerous", "caution", "recommended", go/no-go, scores or ratings. This covers Heads Up lines, notices, toasts, tile notes and colours that read as a warning. Enforce it in code, not just in wording (see build step 2).
3. Keep the existing look, cog/pill behaviour and "Decisions already made". This plan adds to the Mountain page, it does not redesign it.

### The user flow Paul asked for
1. **The user sets a location**: search by name, drop a pin on a map, or use the phone's GPS (as today).
2. **Known place?** If the location is (or is very close to) a place we know with a **base and a summit height**, load it straight away, exactly like a ski area today (summit/mid/base bands from Open-Meteo with `elevation=`).
3. **Not known?** Find the **nearest known place** and ask: *"No mountain data at your pin. Nearest is Mount X (2,450 m), 6 km north-east. Use the weather from there?"* Buttons: **Use Mount X** / **Use my pin anyway** / **Pick another place**.
4. The answer is remembered (the place is pinned and goes into a short "Recent places" list), so the question is not asked again for the same spot.

Notes on "matching weather data": Open-Meteo's grid is a few km wide and we already ask it per height with `elevation=`. So any point in BC/Alberta *has* weather; what makes a place "known" is that we have trustworthy **base and top heights** for it. The question in step 3 is really "is this nearby place's height range what you meant?". Wording in the app should stay plain, as above.

### Data model change
- Today: `Resort(name, region, lat, lon, lo, hi)` in `feature/weather/.../PlaceSearch.kt`, loaded by `Resorts.load` from `assets/resorts.json` (77 BC/AB ski areas made by `tools/make_resorts.py` from OpenSkiMap). `ResortStore` (in `MountainData.kt`) pins one by name in prefs `summit` key `resort_name`, `nearest()` picks by `distanceKm`. `MountainRepository.load(r: Resort)` builds Summit/Mid/Base bands when `lo` and `hi` are known, else one "Resort" band.
- Proposed: rename the idea to **`Spot`** with a **`kind`**: `SKI_AREA`, `PEAK`, `PASS`, `AREA` (named range/backcountry zone), `PIN` (the user's own point). Same fields plus `kind`. `controlled = kind == SKI_AREA` is the one switch that decides recommendation vs facts-only wording.
- Simplest path: add `kind` to `Resort` with default `SKI_AREA` and rename later, so every existing call keeps working. Keep the `resort_name` pref readable (old installs) and add `spot_kind` beside it; a `PIN` also needs its lat/lon/lo/hi saved because it is not in any bundled list.

### Where base and top heights come from
- **Ski areas:** as today (OpenSkiMap run min/max elevation).
- **Peaks and passes:** bundle them from OpenStreetMap, like the resorts. New script `tools/make_spots.py`: Overpass query for BC and Alberta, `natural=peak` with `name` and `ele`, `mountain_pass=yes` or `natural=saddle` with `name` and `ele`. Output `feature/weather/src/main/assets/spots.json` in the same compact row format (`n`, `r`, `lat`, `lon`, `lo`, `hi`, plus `k` for kind). Check the file size: there are many thousands of named peaks; if the asset passes ~1-2 MB, keep only peaks above a height or with some prominence, and ask Paul. Licence is ODbL, already credited ("OpenStreetMap contributors").
  - Peak: `hi` = its `ele`. Pass: `hi` = its `ele`.
  - `lo` (the base) is not in OSM. Fill it from the **Open-Meteo Elevation API** (free, no key, Copernicus 90 m DEM): `https://api.open-meteo.com/v1/elevation?latitude=a,b,c&longitude=x,y,z` returns heights for up to 100 points per call. Rule to try: sample a ring of points 3-5 km around the peak/pass and take the lowest as the base. Do it in the build script (once) so the app stays simple; cap the base-to-top drop (e.g. 1,500 m) so a deep valley next door does not turn one band into a canyon.
- **User pin ("Use my pin anyway"):** call the same Elevation API from the app for the pin (that is the base) plus a ring around it; the highest sample within a few km is the top. Then show both heights on the confirm card and **let the user edit them** (snowmobilers know their staging height and how high they ride). Open choice for Paul: also allow typing heights by hand for any spot.
- Band labels: ski areas keep Summit / Mid / Base. For everything else Paul earlier liked **staging area as the base and alpine as the top**: proposed labels **Alpine / Mid / Staging** for `PIN` and `AREA`, **Top / Mid / Base** for `PEAK` and `PASS`. Confirm with Paul on the phone.

### Picking a location on a map
- There is no map library and we keep it that way. Reuse what Radar already has: NASA GIBS terrain picture + Natural Earth borders (`RadarData.kt`, `Borders.kt`, `MapCanvas`). A full-screen picker (new `Screen` overlay like `PlaceSearch`) that shows terrain around the current place, lets the user pan, switch range (the radar 100/200/400 km steps, plus a closer one), tap to drop a pin, and shows bundled spots as small dots so they can tap a known one directly.
- Map pictures only download while the picker is open (same rule as Radar's `active`).

### Search changes
- `PlaceSearch` / `ResortSearch` list bundled spots too: ski areas first (as now), then peaks/passes/areas, each line saying its kind and height range ("Peak, BC - 1,180 to 2,450 m"). A **"Drop a pin on the map"** row next to "Use my location".

### Build order (each step is phone-testable on its own; commit after each)
1. **Model:** add `kind` to `Resort` (default ski area), thread it through `ResortStore` and `MountainRepository.load`. Nothing visible changes. Build, install, check the Mountain page looks the same.
2. **Wording split:** give `buildHeads` (`HeadsUp.kt`) a `controlled: Boolean`. When false: no "lifts could be held", no warning tint (use neutral kinds only), facts like "Gusts to 85 km/h around 3 PM", "Rain possible up to mid height, first around 2 PM", freezing level, Sunrise, Sunset. Check every other string on the Mountain page the same way (header notice, stat-tile notes, the ">60 km away" notice must not say anything about suitability). Test with the dev switches by forcing a non-ski kind.
3. **Data:** write `tools/make_spots.py`, generate `spots.json`, load it next to `resorts.json`, show it in search. Report the count and file size to Paul.
4. **Elevation helper:** small `Elevation` object (weather module, `HttpURLConnection` on `Dispatchers.IO` like the rest): `at(points): List<Double?>`. Used by the pin flow.
5. **Resolve flow + confirm card:** "known place within ~2-3 km" goes straight in; otherwise the nearest spot (search radius ~50 km) goes on a frosted `GlassCard` with the three buttons above. If nothing is within 50 km, offer only "Use my pin" (heights from the Elevation API) and "Pick another place". Remember the choice. The GPS button keeps its current meaning (lit = following the phone and showing the nearest spot).
6. **Map picker** (reusing radar drawing).
7. **Plan-ahead view (proposal, ask Paul first):** a Today / Tomorrow switch on the Mountain page that moves the Heads Up window and the hero readings to tomorrow's daylight hours, since people check the day before. The 10-day snow and "Next storm" already help here.
8. **Credits and Settings:** Settings "Mountain page resort" block becomes "Mountain page place" (Nearest place switch, Choose a place row, Drop a pin row). Credits line gains "Elevation: Copernicus DEM via Open-Meteo" if the Elevation API is used. Update this CLAUDE.md as things land (move finished items into the normal sections above).

### Keep in mind
- Open-Meteo's `elevation=` corrects temperature for height but cannot invent valley/ridge winds: say "model forecast" plainly, never more than that.
- Bundled lists are BC and Alberta only, like the ski areas. Other regions = run the scripts with other region codes later.
- Liability rule wins over "too much is good": add data freely, never add advice outside ski areas.
- The repo now also lives on GitHub (`skiiirt1983/Summit-Android`); this plan arrived as a branch/pull request. The older "repo is local, never push" note was written before that: ask Paul how he wants pushes handled from the local session.
