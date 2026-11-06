package org.kiwidroid.app

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Small "ⓘ" affordance; reference text lives here instead of permanent on-screen caveats. */
@Composable
internal fun InfoButton(title: String, text: String, tag: String = "info") {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true },
        modifier = Modifier.testTag(tag).semantics { contentDescription = "About: $title" }) { Text("ⓘ") }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text(title) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } })
}
