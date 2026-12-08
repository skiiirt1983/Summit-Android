package app.summit.mountain

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.Dim
import app.summit.core.Ice
import app.summit.weather.Resort

/** Pick a ski area. Works offline: it only searches the bundled list. */
@Composable
fun ResortSearchOverlay(resorts: List<Resort>, onPick: (Resort) -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { focus.requestFocus() }
    val shown = remember(query) {
        // Nothing typed: the ski areas only (the peaks list is long). Typing searches peaks and passes too.
        if (query.isBlank()) resorts.filter { it.kind == app.summit.weather.SpotKind.SKI_AREA }
        else app.summit.weather.Resorts.match(resorts, query, limit = 30)
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFA030A14))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
                .padding(horizontal = Dim.screenPad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search ski areas, peaks and passes", color = Ice.Pale.copy(alpha = 0.6f)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Ice.White, unfocusedTextColor = Ice.White,
                    focusedBorderColor = Ice.Cyan, unfocusedBorderColor = Ice.Pale.copy(alpha = 0.4f),
                    cursorColor = Ice.Cyan,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown) { r ->
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Color(0x33A8D8FF), RoundedCornerShape(18.dp))
                            .clickable { onPick(r) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(r.name, color = Ice.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        val elev = if (r.lo != null && r.hi != null) "  -  ${app.summit.core.Units.len(r.lo!!.toDouble()).toInt()} to ${app.summit.core.Units.len(r.hi!!.toDouble()).toInt()} ${app.summit.core.Units.lenUnit}" else ""
                        Text("${r.kind.label}, ${if (r.region == "BC") "British Columbia" else "Alberta"}$elev", color = Ice.Pale, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
