package com.example.farmeasy.feature.notifications

import android.app.Notification
import android.app.NotificationManager
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.domain.model.*
import com.example.farmeasy.feature.dashboard.*
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class AlertChannelsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before fun enabled() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("previewTips")=="true")
        assertTrue(manager.areNotificationsEnabled())
        AlertSync.channels(context)
    }

    @Test fun statusBarBrand() {
        val sample = AppNotification("preview:brand","FarmEasy","Notification icon preview","Test")
        try {
            AlertSync.post(context,sample,TIPS)
            assertTrue((1..25).any {
                Thread.sleep(100)
                manager.activeNotifications.any { entry ->
                    entry.tag == sample.id && entry.id == 73 &&
                        (android.os.Build.VERSION.SDK_INT < 28 ||
                            entry.notification.smallIcon.resId == com.example.farmeasy.R.drawable.ic_farm_alert)
                }
            })
            // Optional manual inspection window. No persistent notification or inbox record.
            if (InstrumentationRegistry.getArguments().getString("inspectIcon") == "true") {
                Thread.sleep(15000)
            }
        } finally {
            manager.cancel(sample.id,73)
        }
    }

    @Test fun deviceMatch() {
        // Only a one-way fingerprint is returned to the local test runner.
        val token = Tasks.await(FirebaseMessaging.getInstance().token,20,TimeUnit.SECONDS)
        assertTrue(token.isNotBlank())
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
        instrumentation.sendStatus(2,android.os.Bundle().apply {
            putString("deviceMatch",digest.joinToString("") { "%02x".format(it) })
        })
    }

    private fun preview(item: AppNotification,channel: String) {
        val sample = item.copy(id="preview:channel",title="TEST · "+item.title,message="Test only · "+item.message)
        try {
            AlertSync.post(context,sample,channel)
            assertTrue(sample.message,(1..25).any {
                Thread.sleep(100)
                manager.activeNotifications.any { entry ->
                    val note = entry.notification
                    entry.tag == sample.id && entry.id == 73 &&
                        (android.os.Build.VERSION.SDK_INT < 28 ||
                            note.smallIcon.resId == com.example.farmeasy.R.drawable.ic_farm_alert) &&
                        (android.os.Build.VERSION.SDK_INT < 26 || note.channelId == channel) &&
                        note.contentIntent != null && note.visibility == Notification.VISIBILITY_PRIVATE &&
                        note.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()==sample.title &&
                        note.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()==sample.message
                }
            })
        } finally {
            manager.cancel(sample.id,73)
        }
        Thread.sleep(300)
    }

    @Test fun marketplace() {
        val states = listOf("pending","confirmed","accepted","packed","shipped","ready","delivered",
            "cancelled","expired","failed","return_requested","return_approved","returned")
        for (state in states + listOf("Supplier review requested","Application approved","Application rejected","Application suspended")) {
            val order = state in states
            val row = JSONObject().put("id",1).put("status",state).put("created","2026-12-21T12:00:00Z")
                .put("purchase",if(order) "TEST0001" else JSONObject.NULL)
            val item = AlertSync.marketItem(context,row,false)
            assertEquals(order,item.title.contains("#TEST0001"))
            assertEquals(state.replace('_',' '),item.message)
            assertTrue(AlertSync.marketItem(context,row,true).isRead)
            preview(item,ORDERS)
        }
    }

    @Test fun weather() {
        val normal = WeatherReport(locationName="Test",temperatureCelsius=39.9,windSpeedKmh=39.9)
        assertNull(AlertSync.weatherItem(context,normal))
        assertNull(AlertSync.weatherItem(context,normal.copy(isCached=true,precipitationMm=5.0)))
        assertNull(AlertSync.weatherItem(context,normal.copy(lastUpdated=0,windSpeedKmh=45.0)))
        for (report in listOf(normal.copy(precipitationMm=0.1),normal.copy(temperatureCelsius=40.0),normal.copy(windSpeedKmh=40.0))) {
            preview(requireNotNull(AlertSync.weatherItem(context,report)),WEATHER)
        }
    }

    @Test fun newsAndArticle() {
        val now = System.currentTimeMillis()
        val tags = mutableSetOf<String>()
        for (source in FarmFeed.entries) {
            val language = NewsLanguage.of(source)
            val title = when(language) {
                NewsLanguage.HI -> "समाचार परीक्षण"
                NewsLanguage.MR -> "बातमी चाचणी"
                else -> "News preview"
            }
            val url = "https://"+source.host+"/"
            val item = AppNotification("news:"+url,source.publisher,title,"News")
            assertEquals(NEWS+"-"+language.name,alertTag(item))
            tags.add(alertTag(item))
            preview(item,NEWS)
        }
        assertEquals(3,tags.size)
        val url = "https://"+FarmFeed.EN.host+"/"
        val time = FarmTips.start(FarmTips.slot(now)/24*24+12)
        val story = Headline("News preview",url,time,FarmFeed.EN)
        val tip = FarmTips.message(Farmer("fixture","Test",""),time,0,"English",listOf(story))
        assertEquals("tip:article:"+url,tip.id)
        assertEquals(TIPS,alertTag(tip))
        preview(tip,TIPS)
    }
}
