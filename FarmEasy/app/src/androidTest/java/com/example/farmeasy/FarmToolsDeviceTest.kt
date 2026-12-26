package com.example.farmeasy

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.core.ml.CropDiseaseClassifier
import com.example.farmeasy.core.ml.UnrecognizedCropImage
import com.example.farmeasy.feature.farm.FarmUiState
import com.example.farmeasy.feature.tools.*
import com.example.farmeasy.ui.LocalAppLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class FarmToolsDeviceTest {
    @get:Rule val ui = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun photoQuality() = runBlocking {
        val f = File.createTempFile("quality", ".png", ctx.cacheDir)
        try {
            for ((size, color, reason) in listOf(Triple(48, 0, "small"), Triple(240, 0, "light"), Triple(240, 127, "contrast"))) {
                val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                b.eraseColor(android.graphics.Color.rgb(color, color, color))
                f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                b.recycle()
                val err = runCatching { CropDiseaseClassifier(ctx).prepare(Uri.fromFile(f).toString()) }.exceptionOrNull()
                check(err is UnrecognizedCropImage && err.reasonCode == reason) { "Expected $reason got $err" }
            }
        } finally { f.delete() }
    }

    @Test fun liveMandi() {
        ui.setContent { MandiScreen {} }
        ui.waitUntil(30000) { ui.onAllNodesWithText("₹", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Tomato").performClick()
        ui.waitUntil(30000) { ui.onAllNodesWithText("₹", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasSetTextAction()).performTextInput("no-such-market")
        ui.onNodeWithText("No matching market").assertExists()
    }

    @Test fun calendarAndLedger() {
        val owner = UUID.randomUUID().toString()
        val language = mutableStateOf("English")
        val account = mutableStateOf(owner)
        val file = "seasons_" + UUID.nameUUIDFromBytes(owner.toByteArray())
        fun tap(s: String) = ui.onNodeWithText(s).performClick()
        fun awaitText(s: String) = ui.waitUntil(6000) {
            ui.onAllNodesWithText(s, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        try {
            ui.setContent {
                CompositionLocalProvider(LocalAppLanguage provides language.value) {
                    key(account.value) { SeasonScreen(account.value, false, FarmUiState(), {}, {}) }
                }
            }
            awaitText("+ New season")
            tap("+ New season")
            ui.onNodeWithTag("cropName").performTextInput("Device test")
            tap("Save")
            awaitText("0/6")
            tap("Record sowing and seed cost")
            awaitText("1/6")
            tap("Accounts")
            tap("+ Add entry")
            ui.onNodeWithTag("description").performTextInput("Seeds")
            ui.onNodeWithTag("amount").performTextInput("125.50")
            tap("Save")
            awaitText("Loss  ₹125.5")
            tap("+ Add entry")
            tap("Income")
            ui.onNodeWithTag("description").performTextInput("Sales")
            ui.onNodeWithTag("amount").performTextInput("500")
            tap("Save")
            awaitText("Net profit  ₹374.5")
            ui.runOnIdle { account.value = owner + "-second" }
            awaitText("Add a crop season")
            ui.onNodeWithText("Device test").assertDoesNotExist()
            ui.runOnIdle { account.value = owner }
            awaitText("1/6")
            tap("Accounts")
            awaitText("Net profit  ₹374.5")
            ui.runOnIdle { language.value = "Hindi" }
            awaitText("खेती का हिसाब")
            ui.runOnIdle { language.value = "Marathi" }
            awaitText("शेतीचा हिशेब")
        } finally { ctx.deleteSharedPreferences(file) }
    }
}
