package com.example.farmeasy.feature.dashboard

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class FarmNewsTest {
    private val feed = FarmFeed.EN
    private fun item(day: Int, path: String, host: String = feed.host) =
        "<item><title><![CDATA[Market & crops $day]]></title><link>https://$host/$path</link>" +
        "<pubDate>Mon, 21 Dec 2026 11:${day}:00 +0530</pubDate></item>"
    private fun parse(items: String) = feed.parse("<rss><channel>$items</channel></rss>", Long.MAX_VALUE)

    @Test fun decodesPublisherEntitiesWithoutChangingIndianScripts() {
        val story = item(10, "one").replace("Market & crops 10",
            "India&#039;s &amp; &#x20B9;50&nbsp; &ldquo;शेती&rdquo; – खेती")
        assertEquals("India's & ₹50 “शेती” – खेती", parse(story).single().title)
    }

    @Test fun newestFirstAndUnique() {
        val results = parse(item(10,"first") + item(20,"second") + item(30,"second"))
        assertEquals(listOf("Market & crops 30","Market & crops 10"), results.map { it.title })
    }

    @Test fun rejectsOtherHostsInsecureLinksAndBadDates() {
        assertTrue(parse(item(10,"a","example.org") + item(11,"b").replace("https:", "http:") +
            item(12,"c").replace("Dec", "???")).isEmpty())
    }

    @Test fun rejectsDocumentTypes() {
        assertTrue(runCatching { feed.parse("<!DOCTYPE rss><rss/>") }.isFailure)
    }

    @Test fun profileLanguageSelectsPublisher() {
        assertEquals(FarmFeed.MR, FarmFeed.forLanguage("Marathi"))
        assertEquals(FarmFeed.HI, FarmFeed.forLanguage("Hindi"))
        assertEquals(FarmFeed.EN, FarmFeed.forLanguage("English"))
    }

    @Test fun eachLanguageHasIndependentSources() {
        val groups = listOf("English","Hindi","Marathi").map { FarmFeed.forLanguage(it).publishers() }
        assertTrue(groups.all { it.size == 3 })
        assertEquals(9, groups.flatten().distinct().size)
    }

    @Test fun recentPublishersShareFrontPageAndOldStoriesStayBelow() {
        val now = 900_000_000L
        fun news(id: String, source: FarmFeed, age: Long) = Headline(id, "https://example.org/$id", now-age, source)
        val first = news("First", feed, 0)
        val next = news("Next", feed, 1)
        val other = news("Other", FarmFeed.POST, 5)
        val old = news("Old", FarmFeed.AGRI, 800_000_000)
        assertEquals(listOf(first, other, next, old), mixNews(listOf(old, next, other, first), now))
        assertEquals(listOf(first, next), mixNews(listOf(next, first), now))
    }

    @Test fun ignoresTrackingLinksAndPunctuationDuplicates() {
        val original = Headline("Crop prices", "https://example.org/story", 100, feed)
        assertEquals(listOf(original), mixNews(listOf(original,
            original.copy(title = "Other", link = original.link + "?utm_source=feed"),
            original.copy(title = "CROP prices!", link = original.link + "2")), 100))
    }

    @Test fun newsLanguageIsIndependentAndAllIsDefault() {
        assertEquals(NewsLanguage.ALL, NewsLanguage.saved(null))
        assertEquals(NewsLanguage.ALL, NewsLanguage.saved("unsupported"))
        assertEquals(9, NewsLanguage.ALL.sources.size)
        for (source in FarmFeed.entries) {
            val language = NewsLanguage.of(source)
            assertEquals(3, language.sources.size)
            assertTrue(source in NewsLanguage.saved(language.name).sources)
        }
    }

    @Test fun newsTrayHasOneIndependentSlotPerLanguage() {
        val tags = FarmFeed.entries.map { source ->
            val item = com.example.farmeasy.domain.model.AppNotification(
                "news:https://${source.host}/story", source.publisher, "Headline", "News")
            com.example.farmeasy.feature.notifications.alertTag(item)
        }
        assertEquals(setOf("farm_news-EN","farm_news-HI","farm_news-MR"),tags.toSet())
        assertTrue(tags.groupingBy { it }.eachCount().values.all { it == 3 })
    }

    @Test fun mixedPreviewIncludesAllLanguagesAndPublishers() {
        val now = 10000L
        val stories = listOf(NewsLanguage.HI, NewsLanguage.MR, NewsLanguage.EN)
            .flatMap { it.sources }.mapIndexed { i, source ->
                Headline("Story $i", "https://${source.host}/$i", now - i, source)
            }
        val mixed = mixNews(stories,now)
        assertEquals(3, mixed.take(3).map { NewsLanguage.of(it.source) }.distinct().size)
        assertEquals(9, mixed.map { it.source }.distinct().size)
        assertEquals(3, mixed.filter { it.source in NewsLanguage.HI.sources }.size)
    }

    @Test fun downloadedPublisherSnapshotsWhenAvailable() {
        val directory = File("../build/news")
        assumeTrue(FarmFeed.values().all { File(directory, it.host + ".xml").exists() })
        FarmFeed.values().forEach { source ->
            val stories = source.parse(File(directory, source.host + ".xml").readText())
            println("${source.name} accepted ${stories.size} articles")
            assertTrue(source.name, stories.isNotEmpty())
            assertTrue(stories.all { it.source == source })
        }
    }
}
