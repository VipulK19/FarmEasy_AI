package com.example.farmeasy

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assume.assumeTrue

class ShopUiTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    @Test fun signedInCatalog() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("signedInUi")=="true")
        fun waitFor(m:SemanticsMatcher) {
            ui.waitUntil(timeoutMillis=30000) { ui.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        }
        waitFor(hasTestTag("tab-Services"))
        ui.onNodeWithTag("tab-Services").performClick()
        waitFor(hasText("Kisan Marketplace"))
        ui.onNodeWithText("Kisan Marketplace").performScrollTo().performClick()
        waitFor(hasText("Search products or sellers"))
        ui.onNode(hasSetTextAction()).performTextInput("Tomato")
        waitFor(hasText("Tomato •",substring=true))
        ui.onNode(hasSetTextAction()).performTextReplacement("test-no-result-184")
        ui.onNodeWithText("No matching products",substring=true).assertExists()
        ui.onNodeWithText("Cart (",substring=true).performClick()
        waitFor(hasText("Your cart is empty.") or hasText("One seller per order",substring=true))
        ui.onNodeWithText("Orders").performClick()
        waitFor(hasText("No orders yet.") or hasText("Order ",substring=true))
    }
}
