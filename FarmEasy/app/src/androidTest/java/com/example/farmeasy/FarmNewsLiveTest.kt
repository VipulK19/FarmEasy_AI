package com.example.farmeasy

import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.feature.dashboard.FarmFeed
import kotlinx.coroutines.*
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class FarmNewsLiveTest {
    @Test fun publicFeedsOnDevice() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveNews") == "true")
        val failures = runBlocking {
            listOf(FarmFeed.EN, FarmFeed.HI, FarmFeed.MR).flatMap { language ->
                language.publishers().map { feed ->
                async(Dispatchers.IO) {
                    runCatching {
                        val items = feed.parse(feed.download())
                        check(items.isNotEmpty())
                        android.util.Log.i("FarmNewsTest", "$feed ${items.size}")
                    }.exceptionOrNull()?.let { "$feed ${it.javaClass.simpleName} ${it.message?.take(90)}" }
                }
                }.awaitAll().filterNotNull()
            }
        }
        assertTrue(failures.joinToString(), failures.isEmpty())
    }
}
