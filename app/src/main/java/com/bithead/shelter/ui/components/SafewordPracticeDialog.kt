package com.bithead.shelter.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import com.bithead.shelter.ui.localization.uiText

@Composable
internal fun SafewordPracticeDialog(
    message: String, phrase: String, listening: Boolean, offline: Boolean,
    onStart: () -> Unit, onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(uiText("Practice safeword")) },
        text = {
            Column {
                Text(uiText("Automatic triggers are paused. Practice sends no alerts and saves no evidence. Close to resume protection."))
                if (!offline) Text(uiText("Your selected speech service may send audio over the network."))
                HorizontalDivider()
                Text(phrase, style = MaterialTheme.typography.titleLarge)
                Text(uiText(message))
            }
        },
        confirmButton = {
            if (!listening) TextButton(onClick = onStart) { Text(uiText("Start practice")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(uiText("Close")) } }
    )
}
