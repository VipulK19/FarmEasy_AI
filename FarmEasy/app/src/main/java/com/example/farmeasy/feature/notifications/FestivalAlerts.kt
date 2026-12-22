package com.example.farmeasy.feature.notifications

import com.example.farmeasy.domain.model.AppNotification
import java.util.Calendar
import java.util.TimeZone

/** Maharashtra calendar. Only evaluated for an existing, current Firebase slot. */
internal object FestivalAlerts {
    private class Festival(val icon: String, val names: List<String>, val wishes: List<String>)
    private fun festival(icon: String, en: String, hi: String, mr: String,
                         english: String, hindi: String, marathi: String) =
        Festival(icon, listOf(en, hi, mr), listOf(english, hindi, marathi))

    private val annual = mapOf(
        101 to festival("🌱","New Year","नया साल","नववर्ष",
            "New year, fresh furrows. May every row grow better than the last!",
            "नया साल, नई क्यारियाँ। हर कतार में खुशियाँ उगें!",
            "नवं वर्ष, नव्या सऱ्या. प्रत्येक सरीत आनंद फुलो!"),
        126 to festival("🇮🇳","Republic Day","गणतंत्र दिवस","प्रजासत्ताक दिन",
            "A salute to the hands that feed our republic. Happy Republic Day!",
            "देश का पेट भरने वाले हाथों को सलाम। गणतंत्र दिवस की शुभकामनाएँ!",
            "देशाला अन्न देणाऱ्या हातांना सलाम. प्रजासत्ताक दिनाच्या शुभेच्छा!"),
        501 to festival("🚜","Maharashtra Day","महाराष्ट्र दिवस","महाराष्ट्र दिन",
            "From Konkan mangoes to Vidarbha cotton, here’s to Maharashtra’s farmers!",
            "कोंकण के आम से विदर्भ की कपास तक, महाराष्ट्र के किसानों को सलाम!",
            "कोकणचा आंबा ते विदर्भाचा कापूस, महाराष्ट्राच्या शेतकऱ्यांना मानाचा मुजरा!"),
        815 to festival("🇮🇳","Independence Day","स्वतंत्रता दिवस","स्वातंत्र्यदिन",
            "The tricolour flies high over fields of green. Happy Independence Day!",
            "हरे खेतों के ऊपर लहराए तिरंगा। स्वतंत्रता दिवस की शुभकामनाएँ!",
            "हिरव्या शिवारावर तिरंगा डौलाने फडको. स्वातंत्र्यदिनाच्या शुभेच्छा!"),
        1223 to festival("🌾","Farmers’ Day","किसान दिवस","शेतकरी दिन",
            "Every full plate has a farmer’s signature. Today we celebrate you!",
            "हर भरी थाली पर किसान की छाप है। आज का दिन आपके नाम!",
            "प्रत्येक भरलेल्या ताटावर शेतकऱ्याची सही असते. आजचा दिवस तुमचा!"),
        1225 to festival("🎄","Christmas","क्रिसमस","नाताळ",
            "Santa delivers once a year. You feed families every day. Merry Christmas!",
            "सांता साल में एक बार आता है, आप रोज़ थाली भरते हैं। मेरी क्रिसमस!",
            "सांता वर्षातून एकदा येतो, तुम्ही रोज ताट भरता. नाताळच्या शुभेच्छा!")
    )
    private val sankranti = festival("🪁","Makar Sankranti","मकर संक्रांति","मकर संक्रांत",
        "A little sesame, a little jaggery and a whole lot of sweetness. Happy Sankranti!",
        "थोड़ा तिल, थोड़ा गुड़ और ढेर सारी मिठास। शुभ संक्रांति!",
        "तिळगूळ घ्या, गोड गोड बोला. शिवारातही गोडवा फुलो!")
    private val holi = festival("🎨","Holi","होली","धुळवड",
        "Green fields, golden grain… your farm already has the best colours. Happy Holi!",
        "हरे खेत, सुनहरी बालियाँ… असली रंग तो आपके पास हैं। होली मुबारक!",
        "हिरवं रान, सोनेरी कणसं… खरे रंग तुमच्याकडेच! धुळवडीच्या शुभेच्छा!")
    private val padwa = festival("🌿","Gudi Padwa","गुड़ी पड़वा","गुढीपाडवा",
        "Raise the gudi high. May your harvest reach even higher!",
        "गुड़ी ऊँची उठे और पैदावार उससे भी ऊँची जाए। शुभ गुड़ी पड़वा!",
        "गुढी उंच उंच जावो, उत्पन्न त्याहूनही वाढो. गुढीपाडव्याच्या शुभेच्छा!")
    private val eid = festival("🌙","Eid al-Fitr","ईद","ईद",
        "To shared meals and the hands behind every grain of sevai. Eid Mubarak!",
        "सेवइयों की मिठास हर घर तक पहुँचे। ईद मुबारक!",
        "शेवयांचा गोडवा प्रत्येक घरात पोहोचो. ईद मुबारक!")
    private val akshaya = festival("🌱","Akshaya Tritiya","अक्षय तृतीया","अक्षय तृतीया",
        "May every seed of effort grow into lasting prosperity. Happy Akshaya Tritiya!",
        "मेहनत का हर बीज बरकत लाए। अक्षय तृतीया की शुभकामनाएँ!",
        "कष्टाचं प्रत्येक बी समृद्धी घेऊन येवो. अक्षय तृतीयेच्या शुभेच्छा!")
    private val pola = festival("🐂","Bail Pola","बैल पोला","बैलपोळा",
        "Today the four-legged farm team takes centre stage. Happy Pola!",
        "आज खेत के चार पैरों वाले साथियों की बारी है। बैल पोला की शुभकामनाएँ!",
        "आज मान आपल्या सर्जा-राजाचा! बैलपोळ्याच्या शुभेच्छा!")
    private val ganesh = festival("🌺","Ganesh Chaturthi","गणेश चतुर्थी","गणेश चतुर्थी",
        "Modaks at home, joy in the fields. Ganpati Bappa Morya!",
        "घर में मोदक, खेत में खुशहाली। गणपति बप्पा मोरया!",
        "घरात मोदक, शिवारात आनंद. गणपती बाप्पा मोरया!")
    private val dasara = festival("🍃","Dussehra","दशहरा","दसरा",
        "May your hard work turn the fields to gold. Happy Dussehra!",
        "आपकी मेहनत खेतों में सोना उगाए। शुभ दशहरा!",
        "आपट्याचं सोनं दारी, कष्टाचं सोनं शेतात. दसऱ्याच्या शुभेच्छा!")
    private val diwali = festival("🪔","Diwali","दिवाली","दिवाळी",
        "May the lamps light up your home and the harvest light up your smile. Happy Diwali!",
        "दीयों से घर और अच्छी फसल से चेहरा चमके। शुभ दीपावली!",
        "दिव्यांनी उजळू दे घर आणि भरघोस पिकांनी शिवार. शुभ दीपावली!")

    // MMDD by year. Never carry a lunar date forward into another year.
    private val dated = mapOf(
        2026 to mapOf(114 to sankranti,303 to holi,319 to padwa,321 to eid,419 to akshaya,
            910 to pola,914 to ganesh,1020 to dasara,1108 to diwali),
        2027 to mapOf(115 to sankranti,310 to eid,323 to holi,407 to padwa,509 to akshaya,
            831 to pola,904 to ganesh,1009 to dasara,1029 to diwali)
    )

    fun message(now: Long, name: String, preferredIndex: Int): AppNotification? {
        val hour = FarmTips.slot(now)
        val days = when ((hour % 24).toInt()) {
            17 -> 3
            18 -> 1
            8 -> 0
            else -> return null
        }
        val date = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            timeInMillis = now
            add(Calendar.DAY_OF_MONTH, days)
        }
        val key = (date.get(Calendar.MONTH) + 1) * 100 + date.get(Calendar.DAY_OF_MONTH)
        val event = annual[key] ?: dated[date.get(Calendar.YEAR)]?.get(key) ?: return null
        val language = (preferredIndex + when (days) { 3 -> 1; 1 -> 2; else -> 0 }) % 3
        fun local(en: String, hi: String, mr: String) = when (language) { 1 -> hi; 2 -> mr; else -> en }
        val title = event.icon + " " + event.names[language] + " · " + name
        val body = when (days) {
            3 -> local("Three days to go! What from your farm will make it to the family table?",
                "बस तीन दिन बाकी! इस बार खेत से रसोई तक क्या आएगा?",
                "आणखी तीन दिवस! यंदा शेतातून थेट ताटात काय येणार?")
            1 -> local("Tomorrow’s the day! Give the tractor a breather and save some time for family.",
                "कल का दिन खास है! ट्रैक्टर को थोड़ा आराम और अपनों को थोड़ा समय दें।",
                "उद्या खास दिवस! ट्रॅक्टरला थोडा आराम आणि घरच्यांना थोडा वेळ द्या.")
            else -> event.wishes[language]
        }
        return AppNotification("tip:home:$hour",title,body,local("Festival","उत्सव","सण"),now)
    }
}
