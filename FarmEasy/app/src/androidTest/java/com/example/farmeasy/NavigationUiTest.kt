package com.example.farmeasy

import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class NavigationUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun awaitNode(matcher: SemanticsMatcher) {
        ui.waitUntil(conditionDescription = matcher.description, timeoutMillis = 25000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodes(matcher).onFirst().assertIsDisplayed()
    }

    private fun tab(label: String) {
        val selector = hasTestTag("tab-$label")
        awaitNode(selector)
        ui.onAllNodes(selector).onFirst().performClick()
        ui.waitForIdle()
    }

    // Requires a signed-in device and a software keyboard. No message is submitted.
    @Test fun switchFromFocusedChatWithoutBack() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("signedInUi") == "true")
        tab("Home")
        awaitNode(hasText("Ask AI Kisan"))
        ui.onNodeWithText("Ask AI Kisan").performScrollTo().performClick()
        awaitNode(hasText("Marathi"))
        ui.onNodeWithText("Marathi").assertWidthIsAtLeast(56.dp)
        ui.onNode(hasSetTextAction()).performClick()
        awaitNode(hasContentDescription("Hide keyboard"))
        val field = ui.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
        val nav = ui.onNodeWithTag("tab-Farm").getUnclippedBoundsInRoot()
        check(nav.top - field.bottom in 0.dp..24.dp) { "Unexpected gap between composer and tabs" }
        tab("Farm")
        awaitNode(hasText("My Farm Parcels"))
        tab("Services")
        awaitNode(hasText("Agricultural Services"))
        tab("Profile")
        awaitNode(hasText("Farmer Profile & Settings"))
        tab("Home")
        awaitNode(hasText("Ask AI Kisan"))
        ui.onNodeWithText("Ask AI Kisan").performScrollTo().performClick()
        awaitNode(hasText("AI Kisan Advisor"))
        ui.onNode(hasSetTextAction()).performClick()
        awaitNode(hasContentDescription("Hide keyboard"))
        tab("Home")
        awaitNode(hasText("FarmEasy"))
        ui.onNodeWithText("Ask AI Kisan").performScrollTo().performClick()
        awaitNode(hasText("AI Kisan Advisor"))
        tab("Home")
        awaitNode(hasText("FarmEasy"))
    }
}
