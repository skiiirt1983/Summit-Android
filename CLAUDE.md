# CLAUDE.md - Summit (Android)

Read this first. It is the handoff for any new session. Last updated 2026-12-05 (end of the second session: Paul's Dec-5 change list done), last commit `c132bbd` plus the CLAUDE.md update after it.

## What this is
**Summit** is a free, open-source, standalone Android app (package `app.summit.home`, repo `C:\dev\summit-android`, version 0.1.0, minSdk 26, targetSdk 35). It is a modular, very visual home/weather app for Paul (user), who skis in BC/Alberta. It replaces a costly ESP32 hardware project (`C:\dev\project-summit`, a different repo with its own huge CLAUDE.md about flashing a board: **none of its flash/way-back/test-limit rules apply here**, this is a phone app and nothing is flashed).

- Feature order Paul set was Mountain -> Radar -> Weather -> Calendar -> Alarms. Mountain, Weather and Radar exist; **Calendar and Alarms were dropped on 2026-12-05** (the phone already has them).
- Look: **"Frosted Glacier"**: frosted glass cards over a dark aurora background, ice-blue accents, rounded 26dp cards, chamfered glass edge, grain and per-card random "cracks". Paul wants it to look stunning ("WOW"), dark, rounded, high-tech.
- Paul's product taste: **"I love the data already, just want everything. Too much is good."** More graphs/tiles are welcome, but keep the screen tidy and evenly paired (rows of equal tiles, no orphan tile). Keep a map or picture for the thing it shows ("keep the radar screen for radar things": status text lives under the controls, not on the map).
- Test devices: Paul's **S22 Ultra, serial `R5CT4466SSR`** (dev mode, USB) and the emulator. Paul tests the build himself during the day and reports back in the evening.

## Working style with Paul (important)
- Concise, **result first, then what he needs to do**. Plain words, he is not a developer. Say plainly what was and was not tested on the phone (e.g. "portrait only", "not rechecked after the fix").
- He gives many small design requests in a row, sometimes mid-turn. Do them one at a time, build, install, **look at a screenshot**, commit, then report.
- **Always update this CLAUDE.md before finishing a work session or a batch of changes** (what changed, what was tested and not tested, new decisions, new open items) and commit it. It is the only handoff between sessions.
- Commit locally with small commits. Commit message footer: `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. The repo is public at https://github.com/skiiirt1983/Summit-Android (remote `origin`, branch `master`). **Only push or publish a release when Paul asks.** His email is in the commit history (author), so never add it anywhere else.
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

## Session 3 changes (2026-12-06, from Paul's overnight testing)
Built, installed on the S22, committed (`85e2447`).
- **Clouds** (`drawPuff` in `MountainArt.kt`): soft cumulus made of overlapping radial-gradient puffs with a darker belly, replacing the flat ovals. Fairly faint; Paul may want them stronger.
- **Bottom pull-to-refresh removed** (`PullRefresh` in `core/Buttons.kt`): only pulling down at the top refreshes, on Weather and Mountain. (`fromBottom` is now always false.)
- **Goggles animation skipped sometimes:** likely the Heads Up panel being composed fresh on the first tap. `HeadsUpPanel` is now always composed (clipped with `clipToBounds`, offset off to the right when closed). Opened once OK; not proven fixed, ask Paul.
- **First-launch warning:** cause not caught. Fixed the likely ones: no "Loading..." text (blank aurora instead), "Can't reach the weather service" and the "Offline" line only after 2 failed loads (first retry after 4 s, then 30 s; `fails` counter), and the "nearest ski area is X km away" bar is hidden while `SharedPlace.locating`. Ask Paul if he still sees a flash and what it says.
- **GitHub:** repo `skiiirt1983/Summit-Android` (public), pushed `master`. Pre-release **v0.1.0** has `Summit-0.1.0.apk` (debug-signed, includes the hidden Developer tools). New builds go up as new releases (`gh release create`), only when Paul asks. No licence file yet.
- **Not tested on the phone:** bottom refresh gone, first-launch blank screen, cloud look in other skies/landscape.

## Session 4 changes (2026-12-08): in-app updates from GitHub
- **`core/Updater.kt`** (+ `UpdateReceiver`, declared in `core/src/main/AndroidManifest.xml` with `REQUEST_INSTALL_PACKAGES`). Reads `https://api.github.com/repos/skiiirt1983/Summit-Android/releases` (pre-releases included, drafts skipped), picks the highest `vX.Y.Z` tag that has an `.apk` asset, compares with the installed `versionName`. Download goes to `cacheDir/update.apk`, checked to be package `app.summit.home`, then installed with a `PackageInstaller` session; Android shows its confirm screen (`STATUS_PENDING_USER_ACTION`). The app closes while it installs.
- First time: Summit needs Android's "Install unknown apps" permission. Tapping Update opens that setting; on return (`MainActivity.onResume` -> `Updater.resume`) it carries on if allowed, else shows the Update row again.
- Settings: new **App updates** block (after Units): "Version X", Check for updates / Update to X (size + release notes) / download progress bar / Installing / error text, and a **Check automatically** switch (default on: checks at app start, at most every 12 h; prefs `summit_update`). The **cog gets a small amber dot** when an update is waiting.
- Developer block: **Pretend this is version 0.0.0** (makes the current GitHub release show as an update, for testing the flow).
- **Release rules from now on:** every release must raise `versionCode` AND `versionName` in `app/build.gradle.kts`, tag `vX.Y.Z` (same as versionName), and attach the `.apk`. It must be signed with the **same key**: today that is this PC's debug key (`%USERPROFILE%\.android\debug.keystore`). If that file is lost or the key changes, updates fail ("different signature") and Paul must uninstall and reinstall. Back that file up; consider a real release key before going public (switching keys later means one uninstall).
- Play Store restricts `REQUEST_INSTALL_PACKAGES`; fine for GitHub/F-Droid. A Play build would need the updater removed.
- **Tested on the phone (portrait):** auto check reached GitHub ("latest version (0.1.0)"); with Pretend on, "Update to 0.1.0" with size and notes; tapping Update opened Android's Install-unknown-apps page for Summit; Back without allowing returned to the Update row. **Not tested:** allowing the permission, the download, the Android confirm screen and the actual install (Claude did not switch on the phone's unknown-apps permission: Paul's call), the cog dot, failure messages, landscape.
- Version is still 0.1.0 / versionCode 1. The next GitHub release should be 0.2.0 / versionCode 2; installing it by hand once (it contains the updater) and then the release after that is the first real in-app update.
## Session 4: last reading on disk + backing off (2026-12-08, after the 429 incident)
Paul: "instead of blank screens ... write the last known weather data to a file"; his other devices on the same IP were also blocked by Open-Meteo and he had to take them offline.
- `core/LastReading.kt`: **`LastReading`** saves the raw Open-Meteo answers after every successful update (`filesDir/last_weather.json`, `last_mountain.json`, key = place lat/lon to 2 decimals, or kind|name|lat,lon|lo,hi for the Mountain page). On start each page shows the saved reading at once if the key matches, then refreshes. While a refresh is failing the header shows amber **"Last updated 2:15 PM"** (or "Dec 7, 2:15 PM"). `WeatherRepository.fetchBody` + `parse`; `MountainRepository.fetchAll` + `build(r, bodies)` (the old `load` still exists and calls them).
- **`core/NetGuard.kt`: one guard per server, every request in the app goes through one** (Paul: "make sure it has a safeguard for hammering all servers. i dont want this again"). `WeatherGuard` (Open-Meteo forecast + geocoding search: 20/min, 120/h, 800/day), `RadarGuard` (GeoMet: 60/min, 400/h, 2500/day), `TerrainGuard` (NASA GIBS: 6/min, 30/h, 150/day), `GitHubGuard` (updater: 4/min, 20/h, 60/day). Each: `check()` before sending (throws `NetBusy` at our own ceiling or while waiting), `answered(code)` after (429/503, or GitHub 403 with no requests left = wait 5, 10, 20, 40, 60 min). Wait, streak and send times saved in prefs `summit_guard` (survive restarts; `NetGuard.initAll` in `Summit()`). `retryDelay(fails)` = the guard's wait, else 4 s, 30 s, 60 s ... 10 min. **New network code must use a guard.** The phone's own Geocoder (GPS place name) is Android's, not ours.
- **No request just because a page was rebuilt:** the pager drops off-screen pages, so swiping used to re-fetch (Mountain 3 requests, Radar 23 per swipe). Weather/Mountain now reuse a saved reading younger than 10 min (1 min after a pull to refresh; Developer Reload forces). Radar keeps the last loop and terrain in `RadarData` (memory) and reuses a loop younger than 6 min.
- Developer block: **Requests sent** per server (last hour, today, any wait). Tested on the S22: Radar opened, then swiped away and back 3 times, Weather/Mountain swiped 3 times: Radar 23 (one loop), Open-Meteo 2 (blocked, waiting), Terrain 1, GitHub 0.
- Tested on the S22 (portrait) while Open-Meteo was still blocking this IP: the busy message shows at once, clear of the cog, and the retry time stays the same after a force-stop + restart (no new request). **Not tested:** showing a saved reading (none could be saved while blocked), the "Last updated" line, the Mountain page busy text.
## Plan: beyond ski hills (agreed with Paul 2026-12-07/08; step 1 done)
Source: `C:\dev\paul\beyond.md` (written in a brainstorm session; where it differs from this file, **this file wins**, e.g. pushing is still only when Paul asks). Goal: make the Mountain page useful for snowmobilers and anyone heading into the mountains, not only ski hills.
- **Scope:** a plan-ahead app (checked at home, often the day before). Offline use and "no cell coverage" features are NOT goals.
- **Hard rules:** (1) no avalanche data or features, never bring the topic up. (2) **Liability split:** ski areas may get recommendations as today ("lifts could be held"); **every other place gets weather facts only**: no "safe", "dangerous", "caution", "good to ride", "recommended", scores, go/no-go, and no warning colours (amber/red) that read as a warning. Enforced in code via `Resort.controlled` (= `kind == SKI_AREA`). (3) Keep the look, cog/pill behaviour and decisions above; this adds to the Mountain page, it does not redesign it.
- **User flow:** set a location (search, GPS, or a pin on a map). If it is (within ~2-3 km of) a known place with base and top heights, load it like a ski area. If not, offer the nearest known place (within ~50 km): "No mountain data at your pin. Nearest is Mount X (2,450 m), 6 km north-east. Use the weather from there?" Buttons: Use Mount X / Use my pin anyway / Pick another place. Remember the choice (pinned + "Recent places").
- **Model (step 1, DONE):** `SpotKind` enum (`SKI_AREA`, `PEAK`, `PASS`, `AREA`, `PIN`) in `PlaceSearch.kt`; `Resort` gained `kind` (default `SKI_AREA`), `controlled`, `bandLabels` (**Paul 2026-12-08: "Summit" for every top**, a peak implies a shape: ski area/peak/pass Summit/Mid/Base, pin/area Summit/Mid/Staging). Search line says the kind ("Ski resort, BC - ..."). `ResortStore` saves `spot_kind` beside `resort_name` (old installs = ski area). A `PIN` will also need its lat/lon/lo/hi saved (not done yet). Tested: Mountain page unchanged on the S22 (portrait).
- **What OpenStreetMap has for BC + Alberta (checked 2026-12-08 via Overpass):** named peaks with a height **9,432** (usable); named passes **78**; staging-area parking ~50, mixed with truck/taxi staging (NOT usable); snowmobile route relations 8; named mountain ranges ~2,500 (no heights). **Decision (Claude, Paul said "proceed however you wish"): `AREA`/staging places come from the user's own named pins ("My places"), not from a bundled list.** Bundled list = ski areas + peaks + passes.
- **Heights:** ski areas as today. Peak/pass `hi` = OSM `ele`; `lo` from the Open-Meteo Elevation API (`/v1/elevation`, up to 100 points per call, Copernicus 90 m DEM) by sampling a ring 3-5 km out and taking the lowest, capped at a 1,500 m drop. Done once in `tools/make_spots.py` (pace the calls, ~1,000+ requests, save progress), output `assets/spots.json` (same row format + `k`), expect ~1-1.5 MB. Pins: the app asks the Elevation API for the pin (base) and a ring (top), then **the user can edit both heights** (riders know their staging and riding heights). Suggest to Paul: allow editing heights for any spot.
- **Map picker:** no map library; reuse Radar's GIBS terrain + borders + `MapCanvas` in a full-screen overlay; pan, range steps, tap to drop a pin, bundled spots shown as dots. Only downloads while open. **Concern:** `BlueMarble_ShadedRelief` is blurry at close range (20-50 km); check a sharper GIBS layer (ASTER GDEM shaded relief) before building it.
- **Search:** ski areas first, then peaks/passes/my places, each with kind and height range; a "Drop a pin on the map" row next to "Use my location".
- **Step 2 (wording split) DONE 2026-12-08:** `buildHeads(..., controlled, labels)`: non-ski places get "No rain in the forecast", "Rain possible up to alpine height...", "Alpine gusts to 77 km/h around 6 PM" in plain white (kind 0, never the red warning kind 2); ski areas unchanged ("lifts could be held" in red at 70 km/h). Wind graph title = top label + " wind" ("Summit wind" for ski areas); the dashed 70 km/h line and its "70" legend only for ski areas (`UnitToggle` matches any title ending in " wind"). Peak-gust tile note and freezing-level note use the band labels for non-ski places. Dev switch **Place kind (wording check)** (`DevOptions.spotKind`: auto/ski/peak/pass/area/pin) forces a kind on the shown place. Tested on the S22 (portrait) with "pin": Heads Up, band chips Alpine/Mid/Staging, Alpine wind graph without the line. **Not checked:** the gust/freezing tile notes, peak/pass/area kinds, landscape. Mini graph legends are now one auto-shrinking line (`BasicText` + `TextAutoSize`, 10 sp down to 7 sp), so "Staging" fits (checked on the S22). The amber location notice is about the location, not safety: left as is.
- **Step 3 (data + search) DONE 2026-12-08:** `tools/make_spots.py` -> `feature/weather/src/main/assets/spots.json` (**9,802 rows: 9,400 peaks, 402 passes, 68 without a base; 878 KB**; APK 2.3 -> 2.6 MB). Peaks/passes from Overpass (script tries 4 mirror servers; overpass-api.de was full all day). **Base heights come from AWS Terrain Tiles** (terrarium PNG, zoom 10, ~1,583 tiles, pure-Python PNG decode, cache in git-ignored `tools/.cache/`), NOT the Open-Meteo Elevation API: **Open-Meteo counts every coordinate as one call**, the script hit HTTP 429 after ~6,000 points and that **blocked the app's own weather on Paul's phone (same home IP) with "Weather service answered 429"**. Never bulk-call Open-Meteo from this PC again. Spot checks: Mount Robson 2454-3954 m (1,500 m cap), Rogers Pass 1121-1336, Coquihalla Summit 1146-1244. App: `Resorts.load` reads resorts.json + spots.json once and caches; `match` ranks ski areas first; resort chooser shows ski areas only until you type, then peaks/passes too, lines say the kind ("Peak, British Columbia - 2454 to 3954 m"); `ResortStore.nearest` = nearest **ski area** only (until step 5). Credits line in Settings updated (OSM peaks; Terrain Tiles: Mapzen, AWS Open Data: SRTM, GMTED, NRCan CDEM). Tested on the S22: search "robson" finds Mount Robson, picking it pins it (Settings shows it). **Not tested:** the Mountain page for a peak (blocked by the 429 at the time), passes, landscape. Pinned setting restored to Nearest resort afterwards.- **Build order** (each phone-testable, commit after each): 1 model (done) -> 2 wording split (done) (`buildHeads(controlled)`, no "lifts could be held", no warning tint for non-ski; also check the header notices, stat-tile notes, the amber colours and the dashed 70 km/h wind line's label; test by forcing a non-ski kind with a dev switch) -> ~~7 Today/Tomorrow~~ (**dropped by Paul 2026-12-08**: the data already covers 24 h around now) -> 3 data script + search -> 4 `Elevation` helper -> 5 resolve flow + confirm card + My places -> 6 map picker -> 8 Settings ("Mountain page place") and credits ("Elevation: Copernicus DEM via Open-Meteo").
- Keep in mind: Open-Meteo's `elevation=` corrects temperature for height but not valley/ridge winds; call it a "model forecast", nothing more. Lists are BC + Alberta only. The liability rule beats "too much is good": add data freely, never add advice outside ski areas.
## Open items / ideas (nothing here is started unless stated)
- **Next:** once Open-Meteo's 429 has cleared: check that a saved reading appears after a restart with Wi-Fi off, and the Mountain page with a peak pinned (Mount Robson); then step 4 (`Elevation` helper for pins: one point plus a ring per pin is fine for Open-Meteo, it is the bulk script that was too much). **Updater: Paul confirmed it worked on his phone (2026-12-08)** (it installed v0.1.0 from GitHub; the current build was reinstalled over it by adb afterwards).
- Start the next session by asking Paul how the Dec-5 changes feel after a day of use, especially the not-yet-tested items listed in Session 2.
- **Calendar and Alarms are dropped** (Paul, 2026-12-05: the phone already has both). The app is Mountain, Weather and Radar. Ask Paul what, if anything, comes next.
- Radar polish ideas (not requested): rain-intensity legend, tap to read rain/snow type or rate, animation smoothness check, caching pictures between visits, a Radar module on/off.
- Mountain polish noted but not done: dawn/dusk/rain/fog looks and snow effects not re-checked after the last changes; landscape opened-graph view not rechecked; snow-by-hour bars not seen with real snow in the forecast; long resort names next to the cog/C-F pill not checked on small screens.
- Before any release: remove the Developer block (and `DevOptions`), add a proper About/credits screen, check attribution wording, consider moving the Radar credits there, add a real app icon check (`design/` has the icon sources), decide on a Play Store / F-Droid path (Paul wants it free and open source; no licence file chosen yet).
- Known limits: the Radar forecast is extrapolation only (no model); radar frames cover only North America; the ski-area list is BC and Alberta only; Open-Meteo has no radar-based nowcast.
