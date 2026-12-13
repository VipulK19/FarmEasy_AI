package com.example.farmeasy.feature.voice

import com.example.farmeasy.navigation.Screen

internal fun voiceDestination(words: String): String? {
    val command = words.trim().lowercase().trimEnd('.', '!', '?', '।')
        .removePrefix("please ").removePrefix("open ").removePrefix("show me ")
        .removePrefix("go to ").removeSuffix(" खोलो").removeSuffix(" उघडा").trim()
    return when (command) {
        "weather", "weather forecast", "मौसम", "हवामान" -> Screen.Weather.route
        "home", "dashboard", "होम" -> Screen.Home.route
        "chat", "chatbot", "chat bot", "चैट", "चॅट" -> Screen.Chatbot.route
        "my farms", "farms", "खेत", "शेत" -> Screen.FarmList.route
        "crop scan", "scan crop", "crop scanner", "disease detection", "फसल जांच", "पीक तपासणी" -> Screen.DiseaseDetection.route
        "market", "marketplace", "market place", "बाजार" -> Screen.Marketplace.route
        "schemes", "government schemes", "योजना" -> Screen.Schemes.route
        else -> null
    }
}
