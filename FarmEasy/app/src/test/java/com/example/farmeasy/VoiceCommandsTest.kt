package com.example.farmeasy

import com.example.farmeasy.feature.voice.voiceDestination
import com.example.farmeasy.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCommandsTest {
    @Test fun routesSpokenCommands() {
        assertEquals(Screen.Weather.route, voiceDestination("Please open weather."))
        assertEquals(Screen.FarmList.route, voiceDestination("Open my farms"))
        assertEquals(Screen.Chatbot.route, voiceDestination("चैट खोलो"))
        assertEquals(Screen.Weather.route, voiceDestination("हवामान उघडा"))
    }

    @Test fun leavesQuestionsForAdvisor() {
        assertNull(voiceDestination("What weather is best for wheat?"))
        assertNull(voiceDestination("How do I market my crops?"))
    }
}
