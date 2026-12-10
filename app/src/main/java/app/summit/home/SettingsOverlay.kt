package app.summit.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import app.summit.core.DevOptions
import app.summit.core.Updater
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.Dim
import app.summit.core.Ice
import app.summit.mountain.ResortStore
import app.summit.weather.SharedPlace
import kotlinx.coroutines.launch

/** Where things are set: the place the whole app uses, and which ski area the Mountain page shows. */
@Composable
fun SettingsOverlay(
    onUseMyLocation: () -> Unit,
    onSearchPlace: () -> Unit,
    onChooseResort: () -> Unit,
    onFollowLocation: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val place = SharedPlace.place
    val pinned = ResortStore.pinned
    Box(
        Modifier.fillMaxSize().background(Color(0xFA030A14))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState())
                .padding(horizontal = Dim.screenPad, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Settings", color = Ice.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)

            SettingsBlock("Weather location", place.name) {
                ToggleRow(
                    "Use my phone's GPS", if (SharedPlace.following) "On: the weather follows where you are" else "Off: using the place you chose",
                    SharedPlace.following,
                ) { if (it) onUseMyLocation() else SharedPlace.stopFollowing(ctx) }
                SettingsRow("Search for a place", "Any town, city or ski resort", onSearchPlace)
            }
            SettingsBlock("Mountain page place", pinned?.name ?: "Nearest to the weather location") {
                ToggleRow(
                    "Nearest ski resort", if (pinned == null) "On: the closest ski resort to the location above" else "Off: showing the place you chose",
                    pinned == null,
                ) { if (it) onFollowLocation() else onChooseResort() }
                SettingsRow("Choose a place", "A ski resort, sled area, peak, your own spot, or a pin on the map", onChooseResort)
            }
            SharedPlace.problem?.let {
                Text(it, color = Ice.Amber, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
            }
            SettingsBlock("I ride", when (app.summit.core.RideMode.mode) { "sled" -> "Snowmobile"; "board" -> "Snowboard"; else -> "Ski" }) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((k, label) in listOf("ski" to "Ski", "board" to "Snowboard", "sled" to "Snowmobile")) {
                        val on = (app.summit.core.RideMode.mode ?: "ski") == k
                        Text(
                            label, color = if (on) Color(0xFF031018) else Ice.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            modifier = Modifier.background(if (on) Ice.Cyan else Color(0x33A8D8FF), RoundedCornerShape(14.dp))
                                .clickable { app.summit.core.RideMode.set(ctx, k) }.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
                ToggleRow("Snowmobile mode", if (app.summit.core.RideMode.sled) "On: weather facts only, no advice" else "Off: ski and snowboard", app.summit.core.RideMode.sled) {
                    app.summit.core.RideMode.set(ctx, if (it) "sled" else "ski")
                }
                Text("Snowmobile mode shows weather facts only. Tap the Summit, Mid or Base box on the mountain to set and rename heights.", color = Ice.Pale.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 6.dp))
            }
            UnitsBlock()
            UpdatesBlock()
            var devOpen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            ToggleRow("Developer tools", "For testing. Hidden unless switched on.", devOpen) { devOpen = it }
            if (devOpen) DeveloperBlock()
            // Credits: a small window that scrolls, at the very bottom.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.padding(horizontal = 6.dp)) {
                    Text("ABOUT AND CREDITS", color = Ice.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
                }
                Box(Modifier.fillMaxWidth().height(130.dp).background(Color(0x33A8D8FF), RoundedCornerShape(18.dp))) {
                    Text(
                        "Weather: Open-Meteo.com (CC BY 4.0).\n" +
                        "Ski areas: OpenSkiMap / OpenStreetMap contributors (ODbL).\n" +
                        "Peaks, passes and sled areas: OpenStreetMap contributors (ODbL). Sled areas also contain information licensed under the Open Government Licence - British Columbia.\n" +
                        "Heights: Terrain Tiles (Mapzen, AWS Open Data: SRTM, GMTED, NRCan CDEM).\n" +
                        "Map picker: Landsat (USGS/NASA) and ASTER GDEM (NASA/METI) through NASA GIBS.\n" +
                        "Radar: Environment Canada and NOAA (Open Government Licence - Canada).\n" +
                        "Radar terrain: NASA GIBS. Borders: Natural Earth (public domain).",
                        color = Ice.Pale.copy(alpha = 0.85f), fontSize = 13.sp,
                        modifier = Modifier.verticalScroll(rememberScrollState()).padding(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsBlock(title: String, value: String, rows: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(horizontal = 6.dp)) {
            Text(title.uppercase(), color = Ice.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
            Text(value, color = Ice.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        rows()
    }
}

@Composable
private fun SettingsRow(title: String, note: String, onClick: () -> Unit, accent: Boolean = false) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (accent) Color(0x4438BDF8) else Color(0x33A8D8FF), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ice.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(note, color = Ice.Pale, fontSize = 13.sp)
        }
    }
}

/** A row with an on/off switch. */
@Composable
private fun ToggleRow(title: String, note: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Color(0x33A8D8FF), RoundedCornerShape(18.dp))
            .clickable { onChange(!on) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ice.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(note, color = Ice.Pale, fontSize = 13.sp)
        }
        val x by androidx.compose.animation.core.animateDpAsState(if (on) 22.dp else 0.dp, label = "knob")
        Box(
            Modifier.padding(start = 12.dp).size(width = 52.dp, height = 30.dp)
                .background(if (on) Ice.Cyan else Color(0x553A4C66), RoundedCornerShape(15.dp)).padding(3.dp),
        ) {
            Box(Modifier.offset(x = x).size(24.dp).background(if (on) Color(0xFF031018) else Ice.Pale, androidx.compose.foundation.shape.CircleShape))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<String>, selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val on = o == selected
            Text(
                o, color = if (on) Color(0xFF031018) else Ice.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.background(if (on) Ice.Cyan else Color(0x33A8D8FF), RoundedCornerShape(14.dp))
                    .clickable { onPick(o) }.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** One choice per measurement. The °C/°F button on the pages sets all of them at once; they can then be mixed here. */
@Composable
private fun UnitsBlock() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.padding(horizontal = 6.dp)) {
            Text("UNITS", color = Ice.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
            Text("Distance also sets wind, snow, heights and pressure. The °C / °F button on a page switches both.", color = Ice.Pale, fontSize = 13.sp)
        }
        UnitRow("Temperature", "°C", "°F", app.summit.core.Units.fahrenheit) { app.summit.core.Units.setTemp(ctx, it) }
        UnitRow("Distance", "km", "mi", app.summit.core.Units.miles) { app.summit.core.Units.setDistance(ctx, it) }
    }
}

@Composable
private fun UnitRow(label: String, first: String, second: String, secondOn: Boolean, onPick: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Color(0x33A8D8FF), RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Ice.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(first to false, second to true).forEach { (name, v) ->
                val on = secondOn == v
                Text(
                    name, color = if (on) Color(0xFF031018) else Ice.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(if (on) Ice.Cyan else Color(0x33A8D8FF), RoundedCornerShape(14.dp))
                        .clickable { onPick(v) }.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** App updates from the GitHub releases page: shows the installed version, checks, downloads and installs. */
@Composable
private fun UpdatesBlock() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val mine = remember { Updater.installed(ctx) }
    val s = Updater.state
    SettingsBlock("App updates", "Version " + (if (Updater.pretendOld) "0.0.0 (pretend)" else mine)) {
        when (s) {
            is Updater.State.Available -> SettingsRow(
                "Update to ${s.version}",
                "%.1f MB from GitHub. Summit closes while it installs; open it again after.".format(s.size / 1_048_576f) +
                    (if (s.notes.isNotEmpty()) "\n\n" + s.notes else ""),
                { Updater.install(ctx, s) }, accent = true,
            )
            is Updater.State.NeedsPermission -> SettingsRow(
                "Allow Summit to install updates",
                "Android needs your OK once: switch on \"Allow from this source\", then come back.",
                { Updater.install(ctx, s.update) }, accent = true,
            )
            is Updater.State.Downloading -> Column(
                Modifier.fillMaxWidth().background(Color(0x33A8D8FF), RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Downloading ${s.version}... ${(s.progress * 100).toInt()}%", color = Ice.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0x553A4C66), RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth(s.progress).height(6.dp).background(Ice.Cyan, RoundedCornerShape(3.dp)))
                }
            }
            is Updater.State.Installing -> SettingsRow("Installing ${s.version}...", "Confirm on Android's screen. Summit will close.", {})
            Updater.State.Checking -> SettingsRow("Checking GitHub...", "Looking for a newer version", {})
            is Updater.State.UpToDate -> SettingsRow("Check for updates", "You have the latest version (${s.latest}).", { Updater.check(ctx) })
            is Updater.State.Failed -> SettingsRow("Check for updates", s.message, { Updater.check(ctx) })
            Updater.State.Idle -> SettingsRow("Check for updates", "Looks for a newer version on GitHub", { Updater.check(ctx) })
        }
        ToggleRow(
            "Check automatically", if (Updater.auto) "On: looks when the app opens, twice a day at most" else "Off: only when you tap Check",
            Updater.auto,
        ) { Updater.setAuto(ctx, it) }
    }
}

/** Things for trying the app out: force a sky, simulate a missing location. Nothing here is saved. */
@Composable
private fun DeveloperBlock() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.padding(horizontal = 6.dp)) {
            Text("DEVELOPER", color = Ice.Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
            Text("For testing. Forgotten when the app restarts.", color = Ice.Pale, fontSize = 13.sp)
        }
        SettingsRow(if (DevOptions.cycling) "Stop the test run" else "Run all tests", "Every sky, the three snow strengths and all six mountain shapes, 3.5 seconds each. Go to the Mountain page to watch.", {
            if (DevOptions.cycling) DevOptions.reset() else DevOptions.cycling = true
        }, accent = true)
        Text("Time of day", color = Ice.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp))
        Chips(listOf("auto", "dawn", "day", "dusk", "night"), DevOptions.light) { DevOptions.light = it }
        Text("Weather", color = Ice.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp))
        Chips(listOf("auto", "clear", "cloudy", "overcast", "fog", "snow", "rain"), DevOptions.weather) { DevOptions.weather = it }
        Text("Snow strength", color = Ice.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp))
        val names = listOf("auto", "light", "steady", "heavy")
        Chips(names, names[DevOptions.fall + 1]) { DevOptions.fall = names.indexOf(it) - 1 }
        Text("Mountain shape", color = Ice.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp))
        val kinds = listOf("auto", "1", "2", "3", "4", "5", "6")
        Chips(kinds, kinds[DevOptions.kind + 1]) { DevOptions.kind = kinds.indexOf(it) - 1 }
        // Requests per server, so over-asking is easy to spot. Read when the block is drawn; reopen Settings to update.
        Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Requests sent", color = Ice.White, fontSize = 14.sp)
            listOf("Open-Meteo" to app.summit.core.WeatherGuard, "Radar (GeoMet)" to app.summit.core.RadarGuard,
                "Terrain (NASA)" to app.summit.core.TerrainGuard, "Heights (Terrain Tiles)" to app.summit.core.TileGuard, "GitHub" to app.summit.core.GitHubGuard).forEach { (name, g) ->
                Text("$name: ${g.stats()}", color = Ice.Pale, fontSize = 12.sp)
            }
        }
        // Step 4 check: the heights a dropped pin would get (1 to 4 terrain tiles; cached per place).
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var heightsText by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("Base at the weather location, highest point within 6 km.") }
        SettingsRow("Heights around the weather location", heightsText, {
            val p = SharedPlace.place
            if (p == null) heightsText = "No weather location yet." else {
                heightsText = "Asking..."
                scope.launch {
                    heightsText = try {
                        val h = app.summit.weather.Elevation.around(p.lat, p.lon)
                        with(app.summit.core.Units) { "${p.name}: base ${len(h.base.toDouble()).toInt()} $lenUnit, top ${len(h.top.toDouble()).toInt()} $lenUnit" }
                    } catch (e: app.summit.core.NetBusy) {
                        "Paused to go easy on the service. Try after ${app.summit.core.TileGuard.retryAtText()}."
                    } catch (e: Exception) { "Failed: ${e.message}" }
                }
            }
        })
        Text("Place kind (wording check)", color = Ice.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp))
        val spots = listOf("auto", "ski", "peak", "pass", "area", "pin")
        Chips(spots, spots[DevOptions.spotKind + 1]) { DevOptions.spotKind = spots.indexOf(it) - 1 }
        SettingsRow("Simulate: location not found", "Shows the amber warning on the Mountain page", {
            SharedPlace.problem = "Can't find your location. Is location switched on?"
        })
        SettingsRow("Clear the location warning", "", { SharedPlace.problem = null })
        SettingsRow("Reload the weather now", "Fetches fresh data for both pages", { DevOptions.reloadTick++ })
        SettingsRow("Reset test switches", "Back to the real sky", { DevOptions.reset() })
        ToggleRow("Pretend this is version 0.0.0", "Makes the newest GitHub release show as an update, to try the updater", Updater.pretendOld) {
            Updater.pretendOld = it; Updater.state = Updater.State.Idle
        }
    }
}