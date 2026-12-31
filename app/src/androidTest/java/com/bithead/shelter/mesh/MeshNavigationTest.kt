package com.bithead.shelter.mesh

import android.annotation.SuppressLint
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.bithead.shelter.ui.localization.ProvideUiLanguage
import com.bithead.shelter.ui.localization.UiLanguage
import com.bithead.shelter.feature.community.CommunityScreen
import com.bithead.shelter.ui.theme.ShelterTheme
import com.bithead.shelter.ui.walkthrough.*
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MeshNavigationTest {
    @get:Rule val compose = createComposeRule()

    // Lint 8.5.2 misidentifies this constructor result as Unit; Kotlin compiles it as WalkthroughScope.
    @SuppressLint("RememberReturnType")
    @Test fun mapRequiresExplicitLocationActionInEveryLanguage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("shelter_prefs", 0)
        val original = prefs.getString("ui_language", null)
        UiLanguage.initialize(context)
        UiLanguage.select("en")
        var locationRequests = 0
        try {
            compose.setContent {
                ProvideUiLanguage { ShelterTheme {
                    val lists = List(5) { rememberLazyListState() }
                    val scope = remember<WalkthroughScope> { WalkthroughScope(lists) }
                    CompositionLocalProvider(LocalWalkthrough provides scope) {
                        CommunityScreen(null, null, null, null) { locationRequests++ }
                    }
                } }
            }
            val cases = listOf("en" to "Show my location", "hi" to "मेरा स्थान दिखाएँ", "mr" to "माझे स्थान दाखवा")
            cases.forEachIndexed { index, (code, label) ->
                compose.runOnIdle { UiLanguage.select(code) }
                compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
                compose.runOnIdle { assertTrue(locationRequests == index) }
                compose.onNodeWithText(label).performClick()
                compose.runOnIdle { assertTrue(locationRequests == index + 1) }
            }
        } finally {
            prefs.edit().apply {
                if (original == null) remove("ui_language") else putString("ui_language", original)
            }.commit()
            UiLanguage.initialize(context)
        }
    }
}
