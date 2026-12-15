package com.example.farmeasy.feature.voice

import com.example.farmeasy.navigation.Screen

internal fun voiceDestination(words: String): String? {
    val clean = words.lowercase().trim().trimEnd('.', '!', '?', '।').replace(Regex("\\s+"), " ")
    val command = clean.removePrefix("please ").removePrefix("can you ").removePrefix("open ")
        .removePrefix("show me ").removePrefix("go to ").removePrefix("the ")
        .removePrefix("मुझे ").removePrefix("मला ")
        .removeSuffix(" खोलो").removeSuffix(" खोलें").removeSuffix(" उघडा")
        .removeSuffix(" दिखाओ").removeSuffix(" बताओ").removeSuffix(" दाखवा").trim()
    if ((clean.contains("दिखा") || clean.contains("दाखव")) &&
        listOf("योजना","सब्सिडी","अनुदान").any { clean.contains(it) }) return Screen.Schemes.route
    if (clean.startsWith("show me ") && Regex("\\b(schemes|subsidies|subsidy)\\b").containsMatchIn(clean))
        return Screen.Schemes.route
    // Route a forecast request, but leave questions about rain damage or watering for advice.
    val forecast = Regex("^(?:will it rain|is (?:it going to rain|rain expected)|(?:what(?:'s| is) |how(?:'s| is) )?(?:the )?(?:weather|forecast|weather forecast))" +
        "(?: (?:for|like|in|my|village|here|today|tonight|tomorrow|this|next|week|morning|evening))*$")
    val marathiRain = Regex("(?:^| )पा[ऊउ]स (?:पडेल|पडिल|येईल)(?: का)?$")
    val hindiRain = Regex("(?:^| )बारिश (?:होगी|होगा|होने वाली है)(?: क्या| या नहीं)?$")
    if (forecast.matches(command) || marathiRain.containsMatchIn(command) || hindiRain.containsMatchIn(command))
        return Screen.Weather.route
    return when (command) {
        "weather", "weather forecast", "forecast", "today’s weather", "मौसम का हाल", "आजचे हवामान", "मौसम", "हवामान" -> Screen.Weather.route
        "home", "dashboard", "होम" -> Screen.Home.route
        "chat", "chatbot", "chat bot", "चैट", "चॅट" -> Screen.Chatbot.route
        "my farms", "farms", "खेत", "शेत" -> Screen.FarmList.route
        "crop scan", "scan crop", "crop scanner", "disease detection", "फसल जांच", "पीक तपासणी" -> Screen.DiseaseDetection.route
        "market", "marketplace", "market place", "बाजार" -> Screen.Marketplace.route
        "schemes", "government schemes", "subsidies", "योजना", "सरकारी योजना", "शासकीय योजना" -> Screen.Schemes.route
        "loans", "loan", "agri loans", "कर्ज", "ऋण", "लोन" -> Screen.Loans.route
        "soil", "soil test", "मिट्टी की जांच", "माती परीक्षण" -> Screen.SoilAssessment.route
        "recommendations", "सलाह", "सल्ला" -> Screen.Recommendations.route
        "profile", "प्रोफाइल", "प्रोफाईल" -> Screen.Profile.route
        "services", "सेवा" -> Screen.Services.route
        "dealers", "विक्रेते", "दुकान" -> Screen.Dealers.route
        else -> null
    }
}

internal enum class Playback { REPEAT, STOP, PAUSE, RESUME }

internal fun playbackCommand(words: String) = when (words.trim().lowercase().trimEnd('.', '!', '?', '।')) {
    "repeat", "repeat that", "read again", "दोहराओ", "फिर से सुनाओ", "पुन्हा सांगा", "परत सांगा" -> Playback.REPEAT
    "stop", "stop reading", "cancel", "बंद करो", "रुको", "बंद करा", "थांबा" -> Playback.STOP
    "pause", "pause reading", "रोकें", "थांबवा" -> Playback.PAUSE
    "resume", "continue reading", "जारी रखो", "पुढे वाचा" -> Playback.RESUME
    else -> null
}

// Android 13 and older lack language-switch callbacks. Use high-signal words
// when Hindi and Marathi share a script, then the recognizer or selected locale.
internal fun detectedLanguage(text: String, hint: String?, selected: String): String {
    val words = text.split(Regex("[^\\p{L}\\p{M}]+")).toSet()
    val mr = setOf("माझ्या","माझी","माझे","पाऊस","पाउस","पाणी","पिकाला","होईल","आहे","आहेत","कधी","कसे","काय","हवामान","उद्या","मला","द्यावे")
    val hi = setOf("मेरे","मेरी","मुझे","पानी","बारिश","कैसे","क्या","कब","होगी","है","हैं","क्यों","फसल","की","मौसम")
    val score = words.count { it in mr } - words.count { it in hi }
    if (score != 0) return if (score > 0) "Marathi" else "Hindi"
    if (text.none { it in 'ऀ'..'ॿ' } && text.any { it.lowercaseChar() in 'a'..'z' }) return "English"
    return when (hint?.lowercase()?.substringBefore('-')) {
        "mr","marathi" -> "Marathi"
        "hi","hindi" -> "Hindi"
        "en","english" -> "English"
        else -> selected
    }
}
