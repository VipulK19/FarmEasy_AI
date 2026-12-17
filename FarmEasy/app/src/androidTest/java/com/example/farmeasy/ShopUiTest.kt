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
            ui.waitUntil(timeoutMillis=30000) { try { ui.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() } catch(e:IllegalStateException){ if(e.message?.contains("No compose hierarchies")!=true) throw e; false } }
        }
        waitFor(hasTestTag("tab-Services"))
        ui.onNodeWithTag("tab-Services").performClick()
        waitFor(hasText("Kisan Marketplace"))
        ui.onNodeWithText("Kisan Marketplace").performScrollTo().performClick()
        waitFor(hasText("Search products or sellers"))
        waitFor(hasContentDescription("Fruits"))
        if(ui.onAllNodesWithText("Admin").fetchSemanticsNodes().isNotEmpty()){
        ui.onNodeWithText("Admin").performClick()
        waitFor(hasText("Supplier applications",substring=true))
        ui.onNodeWithText("Shop").performClick()
        waitFor(hasText("Search products or sellers"))
        }
        ui.onNode(hasSetTextAction()).performTextInput("Tomato")
        waitFor(hasText("Tomato"))
        ui.onNode(hasSetTextAction()).performTextReplacement("test-no-result-184")
        ui.onNodeWithText("No matching products",substring=true).assertExists()
        ui.onNodeWithText("More").performClick()
        ui.onNodeWithText("Cart").performClick()
        waitFor(hasText("Your cart is empty.") or hasText("One seller per order",substring=true))
        ui.onNodeWithText("Orders").performClick()
        waitFor(hasText("No orders yet.") or hasText("Order ",substring=true))
    }
}
