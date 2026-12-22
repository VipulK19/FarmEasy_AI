package com.example.farmeasy.feature.notifications

import com.example.farmeasy.domain.model.Farmer
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class FestivalAlertsTest {
    private val user = Farmer("fixture","Anita Patil","")
    private val profiles = listOf("English","Hindi","Marathi")
    private val labels = listOf("Festival","उत्सव","सण")
    private fun time(date: String,hour: Int) =
        FarmTips.start(LocalDate.parse(date).toEpochDay()*24+hour)

    @Test fun eachFestivalHasThreeLanguagesAndExactlyThreeSlots() {
        val days = listOf("01-01","01-15","01-26","03-10","03-23","04-07","05-01","05-09",
            "08-15","08-31","09-04","10-09","10-29","12-23","12-25")
        for (day in days) for ((index,profile) in profiles.withIndex()) {
            val t = time("2027-$day",8)
            val group = listOf(t-63*FarmTips.HOUR,t-14*FarmTips.HOUR,t).map {
                FarmTips.message(user,it,17,profile)
            }
            assertEquals(day,labels.toSet(),group.map { it.category }.toSet())
            assertEquals(labels[index],group.last().category)
            assertTrue(group.all { "Anita" in it.title && "Patil" !in it.title && it.message.isNotBlank() })
        }
        val start = time("2027-01-01",0)
        assertEquals(45,(0 until 365*24).count { FestivalAlerts.message(start+it*FarmTips.HOUR,"A",0)!=null })
    }

    @Test fun christmasClockBoundariesInIndia() {
        val t = time("2026-12-25",8)
        assertNull(FestivalAlerts.message(t-1,"A",0))
        assertNotNull(FestivalAlerts.message(t+FarmTips.HOUR-1,"A",0))
        assertNull(FestivalAlerts.message(t+FarmTips.HOUR,"A",0))
        assertTrue(FarmTips.message(user,t,1,"Marathi").title.contains("नाताळ"))
        assertTrue(FarmTips.message(user,time("2026-12-23",8),0,"English").title.contains("Farmers"))
    }

    @Test fun noGuessingMovingDates() {
        assertNull(FestivalAlerts.message(time("2027-11-08",8),"A",0))
        assertNull(FestivalAlerts.message(time("2028-10-29",8),"A",0))
        assertNotNull(FestivalAlerts.message(time("2028-12-25",8),"A",0))
    }

    @Test fun datesChangeWithYear() {
        for(day in listOf("2026-11-08","2027-10-29")) {
            assertTrue(FarmTips.message(user,time(day,8),0,"English").title.contains("Diwali"))
        }
        for(day in listOf("2026-09-14","2027-09-04")) {
            assertTrue(FarmTips.message(user,time(day,8),0,"Marathi").title.contains("गणेश"))
        }
    }
}
