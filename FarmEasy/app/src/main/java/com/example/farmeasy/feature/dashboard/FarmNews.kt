package com.example.farmeasy.feature.dashboard

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.xml.parsers.SAXParserFactory

internal data class Headline(val title: String, val link: String, val published: Long, val source: FarmFeed)

internal enum class NewsLanguage(val sources: List<FarmFeed>) {
    ALL(FarmFeed.entries), EN(FarmFeed.EN.publishers()), HI(FarmFeed.HI.publishers()), MR(FarmFeed.MR.publishers());

    companion object {
        fun saved(name: String?) = entries.find { it.name == name } ?: ALL
        fun of(source: FarmFeed) = entries.first { it != ALL && source in it.sources }
    }
}

// Give each recently active publisher a spot before showing additional stories.
internal fun mixNews(items: List<Headline>, now: Long = System.currentTimeMillis()): List<Headline> {
    val seenLinks = mutableSetOf<String>()
    val seenTitles = mutableSetOf<String>()
    val news = items.sortedByDescending { it.published }.filter {
        val title = it.title.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{M}\\p{N}]"), "")
        val url = it.link.substringBefore('?').substringBefore('#').trimEnd('/')
        if (url in seenLinks || title in seenTitles) false else {
            seenLinks.add(url)
            seenTitles.add(title)
            true
        }
    }
    val publishers = news.filter { now - it.published in 0..604_800_000L }.distinctBy { it.source }
    val languages = publishers.distinctBy { NewsLanguage.of(it.source) }
    val leads = languages + (publishers - languages)
    return (leads + (news - leads)).take(18)
}

private val farmTopic = Regex(
    "agri|crop|farm|livestock|irrigation|drought|water|market|monsoon|soil|fertilizer|climate|" +
        "शेत|कृष|पीक|पिक|दुष्काळ|पाऊस|पावस|बाजार|सिंचन|पाणी|पशु|दूध|कापूस|ऊस|कांद|सोयाबीन|टोमॅटो",
    RegexOption.IGNORE_CASE
)

// RSS titles in CDATA can still contain HTML character references.
private val entity = Regex("""&(#(?:[xX][a-fA-F0-9]{1,6}|[0-9]{1,8})|[a-zA-Z]+);""")
private val symbols = mapOf(
    "amp" to "&", "apos" to "'", "quot" to "\"", "lt" to "<", "gt" to ">",
    "nbsp" to " ", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
    "ndash" to "–", "mdash" to "—", "hellip" to "…", "pct" to "%"
)
private fun cleanTitle(raw: String): String = entity.replace(raw) { match ->
    val key = match.groupValues[1]
    val code = when {
        key.startsWith("#x", ignoreCase = true) -> key.drop(2).toIntOrNull(16)
        key.startsWith("#") -> key.drop(1).toIntOrNull()
        else -> return@replace symbols[key] ?: match.value
    }
    if (code != null && code in 32..0x10ffff && code !in 0xd800..0xdfff)
        String(Character.toChars(code)) else match.value
}.replace(Regex("[\\s\\u00a0]+"), " ").trim()

internal enum class FarmFeed(val publisher: String, val host: String, val path: String) {
    EN("ET Agriculture", "agriculture.economictimes.indiatimes.com", "/rss/recentstories"),
    HI("ABP Live", "www.abplive.com", "/agriculture/feed"),
    MR("ABP माझा", "marathi.abplive.com", "/agriculture/feed"),
    POST("Agriculture Post", "agriculturepost.com", "/feed/"),
    AGRI("AgriFarming", "www.agrifarming.in", "/feed"),
    KISAN("किसान ऑफ इंडिया", "www.kisanofindia.com", "/feed"),
    KRISHAK("कृषक जगत", "www.krishakjagat.org", "/feed/"),
    AGROWON("ॲग्रोवन", "agrowon.esakal.com", "/stories.rss"),
    TV9("TV9 मराठी", "www.tv9marathi.com", "/agriculture/feed");

    fun publishers() = when (this) {
        EN -> listOf(EN, POST, AGRI)
        HI -> listOf(HI, KISAN, KRISHAK)
        MR -> listOf(MR, AGROWON, TV9)
        else -> listOf(this)
    }

    companion object {
        const val INTERVAL = 30 * 60_000L
        private val client by lazy {
            OkHttpClient.Builder().callTimeout(40, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .followRedirects(false).build()
        }
        fun forLanguage(language: String) = when (language) {
            "Hindi" -> HI
            "Marathi" -> MR
            else -> EN
        }
    }

    fun download(): String {
        val request = Request.Builder().url("https://$host$path")
            .header("Accept", "application/rss+xml, application/xml, text/xml").build()
        return client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "RSS HTTP ${response.code}" }
            val source = checkNotNull(response.body).source()
            require(!source.request(1024 * 1024L + 1))
            source.readUtf8()
        }
    }

    fun parse(xml: String, now: Long = System.currentTimeMillis()): List<Headline> {
        // Reject external entities before passing text to the platform parser.
        require(!xml.contains("<!DOCTYPE", ignoreCase = true))
        val date = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).apply { isLenient = false }
        val results = mutableListOf<Headline>()
        val parser = SAXParserFactory.newInstance().newSAXParser()
        parser.parse(InputSource(StringReader(xml.removePrefix("\uFEFF"))), object : DefaultHandler() {
            var fields: MutableMap<String, String>? = null
            val value = StringBuilder()
            override fun startElement(uri: String?, local: String?, name: String, attributes: Attributes?) {
                if (name == "item") fields = mutableMapOf()
                value.setLength(0)
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                value.append(ch, start, length)
            }
            override fun endElement(uri: String?, local: String?, name: String) {
                val item = fields ?: return
                when (name) {
                    "title", "link", "pubDate" -> item[name] = value.toString().trim()
                    "item" -> {
                        fields = null
                        val title = item["title"]?.let(::cleanTitle) ?: return
                        val link = item["link"]?.toHttpUrlOrNull() ?: return
                        if (this@FarmFeed == AGROWON && !farmTopic.containsMatchIn(title)) return
                        if (title.length !in 1..350 || !link.isHttps || link.host != host ||
                            link.port != 443 || link.username.isNotEmpty() || link.password.isNotEmpty()) return
                        val time = runCatching { date.parse(item["pubDate"].orEmpty())?.time }.getOrNull() ?: return
                        if (time <= now) results.add(Headline(title, link.toString(), time, this@FarmFeed))
                    }
                }
            }
        })
        return results.sortedByDescending { it.published }.distinctBy { it.link }.distinctBy { it.title }.take(10)
    }
}
