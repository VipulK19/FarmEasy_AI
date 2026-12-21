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
        waitFor(hasTestTag("tab-Shop"))
        ui.onNodeWithTag("tab-Shop").performClick()
        waitFor(hasText("Shop by category"))
        if(InstrumentationRegistry.getArguments().getString("checkout")=="demo32"){
            ui.onNodeWithContentDescription("Cart").performClick()
            waitFor(hasText("Your cart is empty."))
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNode(hasSetTextAction()).performTextInput("Tomato from Pune")
            val lot="lot-f2c20000-0000-4000-8000-000000000025"
            waitFor(hasTestTag(lot))
            ui.onNodeWithTag(lot).performClick()
            ui.onNodeWithText("Demo · Vegetables",substring=true).assertExists()
            ui.onNodeWithText("ADD  +").performScrollTo().performClick()
            waitFor(hasText("Cart (1)",substring=true))
            ui.onNodeWithText("View cart  →").performClick()
            ui.onNodeWithText("Subtotal ₹32.00").assertExists()
            ui.onNodeWithText("Farm pickup").performScrollTo().performClick()
            ui.onNodeWithText("Review bill & payment  →").performClick()
            waitFor(hasText("Pay with Razorpay · ₹32.00"))
            ui.onNodeWithText("Pay with Razorpay · ₹32.00").performClick()
            val runner=InstrumentationRegistry.getInstrumentation()
            runner.sendStatus(0,android.os.Bundle().apply{putString("stream","Opening sandbox checkout")})
            ui.waitUntil(240000){
                runCatching{ui.onAllNodesWithText("CONFIRMED • ₹32.00").fetchSemanticsNodes().isNotEmpty()}.getOrDefault(false)
            }
            return
        }
        if(ui.onAllNodesWithContentDescription("Admin").fetchSemanticsNodes().isNotEmpty()){
            ui.onNodeWithContentDescription("Admin").performClick()
            waitFor(hasText("Supplier applications",substring=true))
            ui.onNodeWithContentDescription("Back").performClick()
        }
        ui.onNode(hasSetTextAction()).performTextInput("Tomato")
        waitFor(hasText("Tomato"))
        ui.onNode(hasSetTextAction()).performTextReplacement("test-no-result-184")
        ui.onNodeWithText("No matching products",substring=true).assertExists()
        ui.onNodeWithContentDescription("Clear search").performClick()
        ui.onNodeWithContentDescription("Cart").performClick()
        waitFor(hasText("Your cart is empty.") or hasText("One seller per order",substring=true))
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithContentDescription("Orders").performClick()
        waitFor(hasText("No orders yet.") or hasText("Order ",substring=true))
    }
}
