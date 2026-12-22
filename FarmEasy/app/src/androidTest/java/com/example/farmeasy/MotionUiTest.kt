package com.example.farmeasy

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.farmeasy.ui.components.*
import com.example.farmeasy.ui.theme.FarmEasyTheme
import org.junit.Rule
import org.junit.Test

class MotionUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun splashThemesAndHandoff() {
        val dark = mutableStateOf(false)
        val loading = mutableStateOf(true)
        ui.setContent {
            FarmEasyTheme(darkTheme=dark.value) {
                if(loading.value) FarmEasyAnimatedSplash(dark=dark.value) else Text("Session ready")
            }
        }
        for(theme in listOf(false,true)) {
            ui.runOnIdle { dark.value=theme }
            ui.mainClock.advanceTimeBy(800)
            ui.onNodeWithText("Smart Farming. Better Tomorrow.").assertIsDisplayed()
            ui.onNodeWithText("FarmEasy").assertIsDisplayed()
        }
        ui.runOnIdle { loading.value=false }
        ui.onNodeWithText("Session ready").assertIsDisplayed()
        ui.onNodeWithText("FarmEasy").assertDoesNotExist()
    }

    @Test fun placeholdersReleaseContent() {
        val current = mutableStateOf(Skeleton.Dashboard)
        val dark = mutableStateOf(false)
        val loading = mutableStateOf(true)
        ui.setContent {
            FarmEasyTheme(darkTheme=dark.value) {
                Surface(Modifier.width(320.dp).fillMaxHeight()) {
                    AnimatedScreenTransition(loading.value,current.value) { Text("Ready") }
                }
            }
        }
        for(theme in listOf(false,true)) for(layout in Skeleton.entries) {
            ui.runOnIdle { dark.value=theme; current.value=layout }
            ui.onNode(hasProgressBarRangeInfo(androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate))
                .assertIsDisplayed()
            ui.onNodeWithText("Ready").assertDoesNotExist()
        }
        ui.runOnIdle { loading.value=false }
        ui.onNodeWithText("Ready").assertIsDisplayed()
    }

    @Test fun pressIsDeliveredOnce() {
        var count=0
        ui.setContent {
            FarmEasyTheme {
                PrimaryButton("Continue",{count++},Modifier.testTag("button"))
            }
        }
        ui.onNodeWithTag("button").performTouchInput { click() }
        ui.runOnIdle { check(count==1) }
    }
}
