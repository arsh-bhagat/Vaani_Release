package com.bithead.shelter.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bithead.shelter.ui.localization.uiText
import com.bithead.shelter.ui.theme.*

@Composable
internal fun SectionLabel(label: String) {
    Text(uiText(label), Modifier.semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = GoldPrimary)
}

@Composable
internal fun DestinationRow(title: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SafetySpacing.gap)
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = GoldPrimary)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = TextMidGray)
    }
}

@Composable
internal fun InfoBlock(icon: ImageVector, title: String, detail: String, warning: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SafetySpacing.gap)) {
        Box(Modifier.background(if (warning) CrimsonContainer else GoldSubtleContainer,
            MaterialTheme.shapes.small).padding(10.dp)) {
            Icon(icon, null, tint = if (warning) CrimsonText else GoldPrimary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(uiText(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(uiText(detail), style = MaterialTheme.typography.bodyMedium, color = TextMidGray)
        }
    }
}

@Composable
internal fun RemovalDialog(title: String, message: String, action: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = SurfaceElevated,
        title = { Text(uiText(title)) },
        text = { Text(message) },
        dismissButton = { TextButton(onClick = dismiss) { Text(uiText("Cancel")) } },
        confirmButton = {
            TextButton(onClick = confirm) { Text(uiText(action), color = CrimsonText) }
        }
    )
}
