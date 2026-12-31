package com.bithead.shelter.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.bithead.shelter.ui.localization.uiText

@Composable
internal fun PrivacyPolicy() {
    var open by rememberSaveable { mutableStateOf(false) }
    val title = uiText("Privacy policy")
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(title) }
    if (!open) return

    val context = LocalContext.current
    val sections = remember {
        context.assets.open("privacy.md").bufferedReader().use { it.readLines() }
            .filter { it.isNotBlank() && !it.startsWith("# ") }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            LazyColumn {
                items(sections) { line ->
                    val style = if (line.startsWith("## ")) MaterialTheme.typography.titleMedium
                        else MaterialTheme.typography.bodyMedium
                    Text(line.removePrefix("## ") + "\n", style = style)
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(uiText("Close")) } },
    )
}
