package com.example.farmeasy.feature.notifications

import com.example.farmeasy.domain.model.AppNotification
import com.example.farmeasy.domain.model.Farmer
import com.example.farmeasy.feature.dashboard.Headline
import com.example.farmeasy.feature.dashboard.NewsLanguage
import java.util.Calendar
import java.util.TimeZone

internal const val TIPS = "friendly_tips"

internal object FarmTips {
    const val HOUR = 3_600_000L
    private const val IST = 19_800_000L
    fun slot(now: Long) = (now + IST) / HOUR
    fun start(slot: Long) = slot * HOUR - IST

    fun allowed(slot: Long, now: Long, last: Long) =
        slot == slot(now) && (last == 0L || slot(last) < slot)

    private data class Prompt(val destination: String, val en: String, val hi: String, val mr: String)
    private val prompts = listOf(
        Prompt("weather","Umbrella or sunglasses? Check the forecast for {place} before you head out.",
            "छाता या धूप का चश्मा? निकलने से पहले {place} का मौसम देख लें।",
            "छत्री की गॉगल? बाहेर पडण्याआधी {place}चं हवामान पाहा."),
        Prompt("scan","Leaves have no WhatsApp. A clear photo can help you spot what’s bothering {crop}.",
            "पत्ते मैसेज नहीं भेजते! {crop} की पत्तियों पर धब्बे दिखें तो साफ़ फोटो खींचें।",
            "पानं मेसेज पाठवत नाहीत! {crop} बघताना पानांवर डाग दिसले तर स्पष्ट फोटो काढा."),
        Prompt("ask","One cup of chai, one farming question. What would you like to ask about {crop}?",
            "एक चाय, एक सवाल! {crop} के बारे में आज क्या पूछना है?",
            "एक चहा, एक प्रश्न! {crop} विषयी आज काय विचारायचं?"),
        Prompt("farm","Even a great memory needs a field diary. Are your farm details up to date?",
            "याददाश्त भी कभी छुट्टी लेती है! खेत की जानकारी जाँच लें।",
            "लक्षात ठेवायचं तरी किती! शेताची नोंद एकदा तपासा."),
        Prompt("news","Give the group chat a break. Catch up on farming news in three languages.",
            "ग्रुप चैट को थोड़ा आराम दें। तीन भाषाओं में खेती की खबरें पढ़ें।",
            "ग्रुपच्या गप्पांना थोडा विराम! तीन भाषांत शेतीच्या बातम्या वाचा."),
        Prompt("market","What’s fresh besides the morning air? Take a look at the farm shop.",
            "हवा तो ताज़ी है, बाज़ार में क्या नया है? एक नज़र डालें।",
            "हवा तर ताजी आहे, बाजारात काय नवं आहे? एक नजर टाका."),
        Prompt("ask","Got a question that keeps sprouting? Ask your farming assistant.",
            "मन में सवाल उग रहे हैं? अपने खेती सहायक से पूछें।",
            "मनात प्रश्न उगवलेत? आपल्या शेती मित्राला विचारा."),
        Prompt("weather","The sky forgot to send a memo. Check the forecast for {place}.",
            "आसमान ने खबर नहीं भेजी? {place} का मौसम देख लें।",
            "आभाळाचा निरोप आला नाही? {place}चा अंदाज पाहा."),
        Prompt("scan","Time for a family photo? Just the leaves today. Check {crop} for unusual spots.",
            "आज फोटो पत्तों की! {crop} में कोई अनोखा दाग दिखा क्या?",
            "आज फोटो पानांचा! {crop} पाहताना काही वेगळे डाग दिसले का?"),
        Prompt("market","Before the weekly bazaar, compare prices for the same weight. A dozen isn’t a kilo!",
            "हाट से पहले एक ही वज़न के भाव मिलाएँ। दर्जन और किलो अलग हैं!", "आठवडी बाजाराआधी सारख्याच वजनाचे भाव पाहा. डझन आणि किलो वेगळे!"),
        Prompt("ask","What would the elders at the village square ask about {crop}? Try their question here.",
            "चौपाल पर {crop} की क्या चर्चा है? अपना सवाल पूछें।","पारावर {crop} विषयी काय चर्चा आहे? प्रश्न इथे विचारा."),
        Prompt("farm","Milk ledger sorted? Give the field diary a turn too.",
            "दूध का हिसाब हुआ? अब खेत की बही भी देख लें।","दुधाचा हिशेब झाला? आता शेताच्या वहीची पाळी."),
        Prompt("weather","The clothesline needs a plan too. What’s the forecast for {place}?",
            "कपड़े कहाँ सुखाएँ? {place} का मौसम देख लें।","कपडे कुठे वाळत घालायचे? {place}चा अंदाज पाहा."),
        Prompt("ask","A question for your next bhakri break. What did you notice in the field?",
            "रोटी के साथ थोड़ी चर्चा! खेत में क्या नया दिखा?","भाकरीसोबत थोड्या गप्पा! शेतात काय नवीन दिसलं?"),
        Prompt("farm","Seeds, tools, tractor fuel… what slipped off your checklist?",
            "बीज, औज़ार, डीज़ल… सूची में कुछ छूटा तो नहीं?","बियाणं, अवजारं, डिझेल… यादीतून काही सुटलं का?"),
        Prompt("market","A short trip to the market, no tractor needed. Browse nearby produce.",
            "बिना ट्रैक्टर के बाज़ार की सैर! पास की उपज देखें।","ट्रॅक्टरशिवाय बाजारफेरी! जवळचा शेतमाल पाहा."),
        Prompt("news","Before forwarding a village group message, check the farming headlines.",
            "गाँव के ग्रुप में भेजने से पहले खेती की खबरें जाँचें।","गावच्या ग्रुपवर पाठवण्याआधी शेतीच्या बातम्या तपासा.")
    )
    private fun safe(value: String?) = value?.trim()?.takeIf {
        it.length in 1..32 && it.all { c -> c.isLetter() || c == ' ' ||
            c.category == CharCategory.NON_SPACING_MARK || c.category == CharCategory.COMBINING_SPACING_MARK }
    }
    private val seasons = listOf(
        Prompt("weather","Sweater season! Check the overnight low for {place}.","स्वेटर का मौसम! {place} का रात का तापमान देखें।","स्वेटरचे दिवस! {place}चं रात्रीचं तापमान पाहा."),
        Prompt("weather","Even the water pot needs shade. Check the heat forecast for {place}.","मटके को भी छाँव चाहिए! {place} का तापमान देखें।","माठालाही सावली हवी! {place}चं तापमान पाहा."),
        Prompt("weather","Raincoat or a dry ride? Check the monsoon forecast for {place}.","बरसाती साथ लें? {place} में बारिश का अंदाज़ा देखें।","रेनकोट घ्यायचा का? {place}चा पावसाचा अंदाज पाहा."),
        Prompt("farm","Kharif to rabi, time to turn a page in the farm diary.","खरीफ से रबी तक, खेत की बही में नया पन्ना खोलें।","खरिपातून रब्बीकडे, शेताच्या वहीत नवं पान उघडा.")
    )
    fun message(user: Farmer, now: Long, serial: Int, preferred: String,
                stories: List<Headline> = emptyList(), seen: Set<String> = emptySet()): AppNotification {
        val profile = when(preferred) { "Hindi" -> 1; "Marathi" -> 2; else -> 0 }
        val firstName = safe(user.name.trim().substringBefore(' '))
        FestivalAlerts.message(now,firstName ?: "FarmEasy",profile)?.let { return it }
        val language = (serial + profile) % 3
        fun local(en: String, hi: String, mr: String) = when (language) { 1 -> hi; 2 -> mr; else -> en }
        val name = firstName ?: local("Farmer","किसान मित्र","शेतकरी मित्रा")
        val crop = safe(user.preferredCrops.firstOrNull()) ?: local("your crop","फसल","पीक")
        val place = safe(user.region?.district) ?: safe(user.district)
        val hour = slot(now)
        val category = local("Farming updates","खेती की बातें","शेतीच्या गोष्टी")
        val story = stories.filter {
            now - it.published in 0L until 24 * HOUR && it.link.startsWith("https://") &&
                it.link !in seen && NewsLanguage.of(it.source).ordinal == language + 1
        }.maxByOrNull { it.published }
        if (story != null) return AppNotification("tip:article:" + story.link,
            local("📰 $name, fresh off the press!","📰 $name, ताज़ा खबर!","📰 $name, ताजी बातमी!"),
            story.source.publisher + " · " + story.title,category,now)
        val month = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            timeInMillis = now
        }.get(Calendar.MONTH) + 1
        val season = when (month) { in 3..5 -> 1; in 6..9 -> 2; in 10..11 -> 3; else -> 0 }
        val prompt = if (hour % 8 == 6L) seasons[season]
            else prompts[((hour + (user.id.hashCode() and 0xffff)) % prompts.size).toInt()]
        val greeting = when ((hour % 24).toInt()) {
            in 5..8 -> local("☀️ Morning chai","☀️ सुबह की चाय","☀️ सकाळचा चहा")
            in 9..11 -> local("🌱 Field notes","🌱 खेत की बात","🌱 शेताच्या गोष्टी")
            in 12..15 -> local("🍱 Tiffin talk","🍱 दोपहर की गपशप","🍱 डब्यावरच्या गप्पा")
            in 16..18 -> local("☕ Tea break","☕ चाय का वक़्त","☕ चहाची वेळ")
            in 19..21 -> local("✨ Evening chat","✨ शाम की चौपाल","✨ संध्याकाळच्या गप्पा")
            else -> local("🌙 For later","🌙 फुर्सत में पढ़ें","🌙 निवांत वाचा")
        }
        val body = local(prompt.en,prompt.hi,prompt.mr)
            .replace("{crop}",crop)
            .replace("{place}चं",place?.let { "$it इथलं" } ?: "आजचं")
            .replace("{place}चा",place?.let { "$it इथला" } ?: "आजचा")
            .replace("{place}",place ?: local("your area","अपने इलाके","आपला परिसर"))
        return AppNotification("tip:${prompt.destination}:${slot(now)}",
            "$greeting · $name",body,category,now)
    }
}
