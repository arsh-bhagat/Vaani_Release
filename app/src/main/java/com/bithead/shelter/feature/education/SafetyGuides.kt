package com.bithead.shelter.feature.education

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.bithead.shelter.ui.components.SectionLabel
import com.bithead.shelter.ui.localization.uiText
import com.bithead.shelter.ui.theme.*

private data class Guide(
    val id: String,
    val title: String,
    val steps: List<String>,
    val question: String,
    val explanation: String
)

private val guides = listOf(
    Guide(
        "check-in", "Plan a check-in",
        listOf(
            "Choose someone who agrees to check in. Pick a time and a way to reach each other.",
            "Agree on a grace period for delays. Decide who should call first and what to do if there is no reply.",
            "Write down a backup number in case your phone runs out of power."
        ),
        "Your train is delayed and the signal is weak. What could help?",
        "If it is safe, send a short update with your new check-in time. Until someone replies, assume the original plan still applies."
    ),
    Guide(
        "messages", "Recognize a suspicious message",
        listOf(
            "Pause when a message demands immediate payment or a verification code. A familiar name alone does not prove who sent it.",
            "Open the official app yourself or call a number you already know. Avoid links and numbers supplied in the message.",
            "Never read out a one-time code to a caller. If you shared one, contact the account provider through its official channel."
        ),
        "A friend asks for money from a new number. How can you verify the request?",
        "Call the number you had saved before the message arrived, or speak in person. A reply from the new number only confirms someone controls it."
    ),
    Guide(
        "maps", "Understand a map pin",
        listOf(
            "Check when the position was measured. A pin can show where a phone was several minutes ago.",
            "Look at the accuracy circle. Tall buildings and indoor spaces can make a position less precise.",
            "When safe, add a public landmark, entrance or platform number so the other person can find the right side of a building."
        ),
        "A pin points to a large station. Can it identify the right entrance?",
        "A single pin can cover several entrances. Confirm a named meeting point before moving and check the time on any new location."
    )
)

/** Offline reading only. No permissions, user records, external links or emergency callbacks. */
@Composable
internal fun SafetyGuides() {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        contentPadding = PaddingValues(SafetySpacing.page),
        verticalArrangement = Arrangement.spacedBy(SafetySpacing.gap)
    ) {
        item {
            Text(uiText("Read offline. Tap a topic to explore a short scenario."),
                style = MaterialTheme.typography.bodyMedium, color = TextMidGray)
        }
        itemsIndexed(guides, key = { _, guide -> guide.id }) { index, guide ->
            val open = expanded == guide.id
            Surface(color = SurfacePanel, shape = MaterialTheme.shapes.medium) {
                Column {
                    val state = uiText(if (open) "Expanded" else "Collapsed")
                    TextButton(
                        onClick = { expanded = if (open) null else guide.id },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                            .semantics { heading(); stateDescription = state },
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Text("0${index + 1}", color = GoldPrimary, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(12.dp))
                        Text(uiText(guide.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = TextBone)
                        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                    }
                    if (open) GuideBody(guide)
                }
            }
        }
    }
}

@Composable
private fun GuideBody(guide: Guide) {
    var showAnswer by rememberSaveable(guide.id) { mutableStateOf(false) }
    HorizontalDivider(color = BorderMedium)
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(SafetySpacing.gap)) {
        guide.steps.forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(SafetySpacing.gap)) {
                Text("${index + 1}.", color = ShelterBlueSoft)
                Text(uiText(step), style = MaterialTheme.typography.bodyLarge)
            }
        }
        HorizontalDivider(color = BorderMedium)
        SectionLabel("Think it through")
        Text(uiText(guide.question), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { showAnswer = !showAnswer }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(uiText(if (showAnswer) "Hide explanation" else "Show explanation"))
        }
        if (showAnswer) {
            Text(uiText(guide.explanation), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = ShelterBlueSoft, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
