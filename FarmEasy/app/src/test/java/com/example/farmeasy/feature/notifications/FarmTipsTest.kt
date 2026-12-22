package com.example.farmeasy.feature.notifications

import com.example.farmeasy.domain.model.Farmer
import org.junit.Assert.*
import org.junit.Test
import com.example.farmeasy.feature.dashboard.*

class FarmTipsTest {
    private val morning = 20000L * 24 + 8
    private val now = FarmTips.start(morning) + 60000L
    private val farmer = Farmer("example","Anita Patil","",district="Kolhapur",preferredCrops=listOf("Tomato"))

    @Test fun everyHourIncludingMidnight() {
        for (hour in 0..47) {
            val slot = morning - 8 + hour
            assertTrue(FarmTips.allowed(slot,FarmTips.start(slot),FarmTips.start(slot-1)+5000L))
        }
    }
    @Test fun noDuplicateLateOrBurstDelivery() {
        assertFalse(FarmTips.allowed(morning,now,now-1000))
        assertFalse(FarmTips.allowed(morning-1,now,0))
        assertFalse(FarmTips.allowed(morning+1,now,0))
    }
    @Test fun recentArticlesOnlyOnceAndInLanguage() {
        val h = Headline("Fresh headline","https://example.org/a",now,FarmFeed.EN)
        fun tip(story:Headline,lang:String="English",seen:Set<String> = emptySet()) =
            FarmTips.message(farmer,now,0,lang,listOf(story),seen).id
        assertEquals("tip:article:"+h.link,tip(h))
        assertFalse(tip(h,"Hindi").contains("article"))
        assertFalse(tip(h,seen=setOf(h.link)).contains("article"))
        assertFalse(tip(h.copy(published=now-24*FarmTips.HOUR)).contains("article"))
        assertFalse(tip(h.copy(published=now+1)).contains("article"))
    }
    @Test fun seasonsChange() {
        val seasonal = listOf(1,4,7,10).map { month ->
            val time = java.time.LocalDate.of(2026,month,10).toEpochDay()*24+6
            FarmTips.message(farmer,FarmTips.start(time),0,"English").message
        }
        assertEquals(4,seasonal.distinct().size)
    }
    @Test fun namesCropsAndLanguagesRotate() {
        val tips=(0..23).map { FarmTips.message(farmer,now+it*FarmTips.HOUR,it,"English") }
        assertEquals(listOf("Farming updates","खेती की बातें","शेतीच्या गोष्टी"),tips.take(3).map { it.category })
        assertTrue(tips.all { "Anita" in it.title && "Patil" !in it.title && "{" !in it.message })
        assertTrue(tips.any { "Tomato" in it.message })
        assertTrue(tips.any { "Kolhapur" in it.message })
        assertEquals(24,tips.distinctBy { it.message }.size)
        assertEquals(24,tips.distinctBy { it.id }.size)
    }
    @Test fun noContactDetailsInTitle() {
        val test=farmer.copy(name="9999999999")
        assertFalse(FarmTips.message(test,now,0,"Marathi").title.contains(test.name))
    }
}
