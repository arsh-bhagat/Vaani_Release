package com.bithead.shelter.feature.support

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bithead.shelter.ui.components.*
import com.bithead.shelter.ui.localization.uiText
import com.bithead.shelter.ui.screens.*
import com.bithead.shelter.ui.theme.*
import com.bithead.shelter.ui.walkthrough.*

private val guides = listOf(
    "Finding legal assistance" to "Explore NALSA's official assistance page for available services and eligibility.",
    "Digital privacy" to "Review app permissions and linked devices in your device settings. The official cybercrime portal provides reporting resources.",
    "Finding local care" to "Use device maps to search for nearby hospitals. In an emergency in India, open the dialer for 112."
)

@Composable
internal fun SupportScreen(quickExit: () -> Unit) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf("") }
    LazyColumn(
        state = LocalWalkthrough.current?.lists?.get(3) ?: rememberLazyListState(),
        contentPadding = PaddingValues(SafetySpacing.page),
        verticalArrangement = Arrangement.spacedBy(SafetySpacing.section)
    ) {
        item(key = "support") {
            Column(Modifier.featureTarget(FeatureHelp.SUPPORT),
                verticalArrangement = Arrangement.spacedBy(SafetySpacing.gap)) {
                SectionLabel("EMERGENCY & SUPPORT • INDIA")
                Panel {
                    InfoBlock(Icons.Outlined.HealthAndSafety, "Emergency assistance",
                        "India's emergency response number for police, fire and medical emergencies.")
                    Action("Dial 112", Icons.Outlined.Phone, { openLink(context, "tel:112") })
                    Caption("Public crisis and legal resources. Calls open your dialer so you remain in control.")
                }
            }
        }
        item {
            Surface(shape = MaterialTheme.shapes.medium, color = SurfacePanel) {
                Column {
                    DestinationRow(uiText("Nearest station"), Icons.Outlined.LocalPolice) {
                        openLink(context, "geo:0,0?q=nearby+police+station")
                    }
                    HorizontalDivider(color = BorderMedium)
                    DestinationRow(uiText("Local care"), Icons.Outlined.LocalHospital) {
                        openLink(context, "geo:0,0?q=nearby+hospital")
                    }
                }
            }
        }
        item {
            Panel {
                InfoBlock(Icons.Outlined.Gavel, "Legal Aid & Assistance", "National Legal Services Authority (NALSA)")
                Action("Dial 15100", Icons.Outlined.Phone, { openLink(context, "tel:15100") }, primary = false)
                TextButton(onClick = { openLink(context, "https://nalsa.gov.in/womens-assistance/") }) {
                    Text(uiText("Legal assistance resources"))
                }
            }
        }
        item {
            Panel {
                InfoBlock(Icons.Outlined.Security, "Cyber Safety & Harassment",
                    "Use the National Cyber Crime Reporting Portal to report cybercrime. 1930 is the financial cyber fraud helpline.")
                Action("Dial 1930 • financial fraud", Icons.Outlined.Phone, { openLink(context, "tel:1930") }, primary = false)
                TextButton(onClick = { openLink(context, "https://cybercrime.gov.in/") }) {
                    Text(uiText("Open reporting portal"))
                }
            }
        }
        item {
            SectionLabel("SUPPORT GUIDES")
            guides.forEach { (title, text) ->
                val open = expanded == title
                TextButton(
                    onClick = { expanded = if (open) "" else title },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) {
                    Text(uiText(title), Modifier.weight(1f), color = TextBone)
                    Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                }
                if (open) {
                    Caption(text)
                    Spacer(Modifier.height(SafetySpacing.gap))
                }
                HorizontalDivider(color = BorderSubtle)
            }
            TextButton(onClick = { openLink(context, "https://112.gov.in/") }) {
                Text(uiText("Official service information"))
            }
            FeatureHelpLink(FeatureHelp.SUPPORT)
        }
        item { Action("Lock and exit", Icons.Outlined.Lock, quickExit, primary = false) }
    }
}
