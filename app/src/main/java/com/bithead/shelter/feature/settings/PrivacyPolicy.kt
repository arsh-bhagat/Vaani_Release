package com.bithead.shelter.feature.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.bithead.shelter.ui.theme.SafetySpacing

@Composable
internal fun PrivacyPolicy() {
    val context = LocalContext.current
    val sections = remember {
        context.assets.open("privacy.md").bufferedReader().use { it.readLines() }
            .filter { it.isNotBlank() && !it.startsWith("# ") }
    }
    LazyColumn(contentPadding = PaddingValues(SafetySpacing.page),
        verticalArrangement = Arrangement.spacedBy(SafetySpacing.gap)) {
        items(sections) { line ->
            val style = if (line.startsWith("## ")) MaterialTheme.typography.titleMedium
                else MaterialTheme.typography.bodyMedium
            Text(line.removePrefix("## "), style = style)
        }
    }
}
