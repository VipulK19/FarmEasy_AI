package com.example.farmeasy.feature.notifications

import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.domain.model.Farmer
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class FarmTipsDeviceTest {
    @Test fun onlineFestivalPreview() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("previewTips") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val network = context.getSystemService(android.net.ConnectivityManager::class.java)
        assertTrue(network.getNetworkCapabilities(network.activeNetwork)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true)
        val token = com.google.android.gms.tasks.Tasks.await(
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token,20,java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(token.isNotBlank())
        val manager = context.getSystemService(NotificationManager::class.java)
        val user = Farmer("preview","Anita","")
        val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        val dates = listOf(Triple(2026,12,25),Triple(2027,9,4),Triple(2027,10,29))
        for ((year,month,day) in dates) {
            calendar.clear()
            calendar.set(year,month-1,day,8,0)
            for ((i,profile) in listOf("English","Hindi","Marathi").withIndex()) {
                val tip = FarmTips.message(user,calendar.timeInMillis,1,profile)
                assertEquals(listOf("Festival","उत्सव","सण")[i],tip.category)
                val sample = tip.copy(id="preview:festival",title="Test · "+tip.title)
                try {
                    AlertSync.post(context,sample,TIPS)
                    assertTrue((1..30).any {
                        Thread.sleep(150)
                        manager.activeNotifications.any { entry ->
                            val extras = entry.notification.extras
                            entry.tag == sample.id && extras.getCharSequence("android.title")?.toString() == sample.title &&
                                extras.getCharSequence("android.text")?.toString() == sample.message
                        }
                    })
                } finally {
                    manager.cancel(sample.id,73)
                }
                Thread.sleep(350)
            }
        }
    }

    @Test fun silentPreview() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("previewTips") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)
        val user = Farmer("preview","Anita","",district="Kolhapur",preferredCrops=listOf("Wheat"))
        val slot = 20000L * 24 + 23
        for (i in 0..2) {
            val time = FarmTips.start(slot+i)
            assertTrue(FarmTips.allowed(slot+i,time,time-FarmTips.HOUR))
            val tip = FarmTips.message(user,time,i,"English")
            val sample = tip.copy(id="preview:tip",title="Test · "+tip.title)
            try {
                AlertSync.post(context,sample,TIPS)
                val record = (1..30).firstOrNull {
                    Thread.sleep(100)
                    manager.activeNotifications.any { entry ->
                        entry.tag == sample.id && entry.notification.extras.getCharSequence("android.text")?.toString() == sample.message
                    }
                }
                assertNotNull("Expected Android to display ${tip.category}",record)
            } finally {
                manager.cancel(sample.id,73)
            }
        }
        assertTrue(FarmTips.allowed(slot+3,FarmTips.start(slot+3),FarmTips.start(slot+2)))
    }
}
