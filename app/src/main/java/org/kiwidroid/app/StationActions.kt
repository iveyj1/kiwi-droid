package org.kiwidroid.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.kiwidroid.core.MwStation

/** One top-aligned target replaces the separate full-height action footer. */
@Composable
internal fun StationActions(station: MwStation, favorite: Boolean, hidden: Boolean, logged: Boolean,
    help: String, onLog: () -> Unit, onFavorite: () -> Unit, onHide: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var info by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.width(48.dp)) {
        IconButton(onClick = { expanded = true }, modifier = Modifier.semantics {
            contentDescription = "Actions for ${station.label} ${station.khz}"
        }) { Text("⋮") }
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem(text = { Text(if (logged) "✓ Edit latest log" else "✎ Log station") },
                onClick = { expanded = false; onLog() }, modifier = Modifier.semantics {
                    contentDescription = if (logged) "Edit latest log for ${station.label}" else "Log ${station.label}"
                })
            DropdownMenuItem(text = { Text(if (favorite) "★ Remove favorite" else "☆ Add favorite") },
                onClick = { expanded = false; onFavorite() }, modifier = Modifier.semantics {
                    contentDescription = if (favorite) "Remove ${station.label} ${station.khz} from favorites"
                        else "Add ${station.label} ${station.khz} to favorites"
                })
            DropdownMenuItem(text = { Text(if (hidden) "↺ Restore station" else "⊘ Hide station") },
                onClick = { expanded = false; onHide() }, modifier = Modifier.semantics {
                    contentDescription = if (hidden) "Restore ${station.label} ${station.khz}"
                        else "Hide ${station.label} ${station.khz} as a bad entry"
                })
            DropdownMenuItem(text = { Text("ⓘ Station details") }, onClick = { expanded = false; info = true })
        }
    }
    if (info) HelpDialog(station.label, help) { info = false }
}
