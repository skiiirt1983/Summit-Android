package app.summit.mountain

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.Dim
import app.summit.core.Ice
import app.summit.core.Units
import app.summit.weather.Resort
import app.summit.weather.SpotKind
import kotlin.math.roundToInt

/**
 * Snowmobile mode: set your own three heights and what to call each one (rename the middle one "Staging" if that is what it is).
 * Saved as one of My places at the same spot, so the weather is asked at exactly these heights.
 */
@Composable
fun HeightsEditor(base: Resort, onClose: () -> Unit, onPickMap: (() -> Unit)? = null) {
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    val old = MyPlaces.list.firstOrNull { it.lat == base.lat && it.lon == base.lon && it.name == base.name }
    fun show(m: Int?) = m?.let { Units.len(it.toDouble()).roundToInt().toString() } ?: ""
    val labels = base.bandLabels
    val lo0 = base.lo; val hi0 = base.hi
    var name by remember { mutableStateOf(if (old != null || base.kind == SpotKind.PIN) base.name else base.name + " (mine)") }
    var topName by remember { mutableStateOf(labels.first) }
    var midName by remember { mutableStateOf(labels.second) }
    var lowName by remember { mutableStateOf(labels.third) }
    var top by remember { mutableStateOf(show(hi0)) }
    var mid by remember { mutableStateOf(show(base.mid)) }
    var low by remember { mutableStateOf(show(lo0)) }
    var problem by remember { mutableStateOf<String?>(null) }
    Box(
        Modifier.fillMaxSize().background(Color(0xFA030A14))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(Dim.screenPad),
            verticalArrangement = Arrangement.Center,
        ) {
            Card {
                Text("Set your heights", color = Ice.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Pick the heights you ride and name them. Leave the middle one empty to use halfway. Heights in ${Units.lenUnit}.", color = Ice.Pale, fontSize = 14.sp)
                if (onPickMap != null) Button("Pick the spot on the map", onClick = onPickMap)
                Field(name, { name = it }, "Name of this place")
                HeightRow(topName, { topName = it }, top, { top = it }, "Highest point")
                HeightRow(midName, { midName = it }, mid, { mid = it }, "Halfway")
                HeightRow(lowName, { lowName = it }, low, { low = it }, "Lowest point")
                problem?.let { Text(it, color = Ice.Amber, fontSize = 14.sp) }
                Button("Save and show it", primary = true) {
                    val toM = { v: String -> v.toIntOrNull()?.let { if (Units.feet) (it / 3.28084).roundToInt() else it } }
                    val hi = toM(top); val lo = toM(low); val md = if (mid.isBlank()) null else toM(mid)
                    problem = when {
                        name.isBlank() || topName.isBlank() || midName.isBlank() || lowName.isBlank() -> "Every name needs some text."
                        hi == null || lo == null -> "Fill in the highest and lowest heights."
                        hi < lo + 50 -> "The highest point has to be at least ${show(50)} ${Units.lenUnit} above the lowest."
                        hi > 5000 -> "That is higher than any mountain here."
                        md != null && (md <= lo || md >= hi) -> "The middle height has to be between the other two."
                        else -> null
                    }
                    if (problem == null) {
                        val r = Resort(name.trim(), "", base.lat, base.lon, lo, hi, SpotKind.PIN, md, listOf(topName.trim(), midName.trim(), lowName.trim()))
                        MyPlaces.save(ctx, r, old)
                        ResortStore.pin(ctx, r)
                        onClose()
                    }
                }
                Button("Cancel", onClick = onClose)
            }
        }
    }
}

@Composable
private fun HeightRow(label: String, onLabel: (String) -> Unit, value: String, onValue: (String) -> Unit, hint: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Field(label, onLabel, "Name") }
        Box(Modifier.weight(1f)) { Field(value, { v -> onValue(v.filter { it.isDigit() }.take(5)) }, hint, number = true) }
    }
}
