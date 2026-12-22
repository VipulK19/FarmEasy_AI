package com.example.farmeasy.feature.notifications

import android.app.*
import android.app.job.*
import android.content.*
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.farmeasy.*
import com.example.farmeasy.R
import com.example.farmeasy.BuildConfig
import com.example.farmeasy.data.repository.OrderUpdates
import com.example.farmeasy.domain.model.*
import com.example.farmeasy.feature.dashboard.*
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal const val OPEN_INBOX = "com.example.farmeasy.OPEN_INBOX"
internal const val NEWS = "farm_news"
internal const val ORDERS = "market_updates"
internal const val WEATHER = "farm_weather"

internal fun alertTag(item: AppNotification): String {
    if (item.id.startsWith("tip:")) return TIPS
    if (!item.id.startsWith("news:")) return item.id
    val publisher = FarmFeed.entries.find { item.id.startsWith("news:https://${it.host}/") } ?: return NEWS
    return "$NEWS-${NewsLanguage.of(publisher).name}"
}

private const val PERIODIC_JOB = 8261
private const val MARKET_JOB = 8262
private const val NEWS_JOB = 8263
private const val TIP_JOB = 8264

internal object AlertSync {
    private val tipLock = Mutex()
    private val orderLock = Mutex()
    private val newsLock = Mutex()
    private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun schedule(context: Context, id: Int = PERIODIC_JOB, tipSlot: Long = 0) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(id) != null) return
        val job = JobInfo.Builder(id, ComponentName(context, AlertJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        if (id == TIP_JOB) {
            job.setExtras(android.os.PersistableBundle().apply { putLong("slot",tipSlot) })
            // Let simultaneous order, news and weather notifications take priority.
            job.setMinimumLatency(60_000L)
        }
        if (id == PERIODIC_JOB) job.setPeriodic(15 * 60_000L).setPersisted(true)
        scheduler.schedule(job.build())
    }

    fun stop(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        scheduler.cancel(PERIODIC_JOB)
        scheduler.cancel(MARKET_JOB)
        scheduler.cancel(NEWS_JOB)
        scheduler.cancel(TIP_JOB)
        NotificationManagerCompat.from(context).cancelAll()
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            FirebaseMessaging.getInstance().deleteToken()
        }
    }

    private fun language(app: Context) = app.getSharedPreferences("farmeasy_prefs",0)
        .getString("app_language","English") ?: "English"
    private fun label(app: Context, en:String, hi:String, mr:String) = when(language(app)) {
        "Hindi" -> hi
        "Marathi" -> mr
        else -> en
    }
    private fun prefs(app: Context, user: Farmer) = app.getSharedPreferences("alerts_"+user.id,0)
    private fun active(app: FarmEasyApplication, user: Farmer) = app.auth.getCurrentFarmer().value?.id == user.id

    fun channels(app: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            app.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
                NotificationChannel(TIPS,label(app,"Farming updates","खेती की बातें","शेतीच्या गोष्टी"),NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(NEWS,label(app,"Farming news","खेती की खबरें","शेतीच्या बातम्या"),3),
                NotificationChannel(ORDERS,label(app,"Orders and support","ऑर्डर और सहायता","ऑर्डर आणि मदत"),4),
                NotificationChannel(WEATHER,label(app,"Weather","मौसम","हवामान"),3)
            ))
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    internal fun post(context: Context, item: AppNotification, channel: String) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        channels(context)
        val open = Intent(context,MainActivity::class.java).setAction(OPEN_INBOX)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(context, 71, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val message = NotificationCompat.Builder(context,channel)
            .setSmallIcon(R.drawable.ic_farm_alert)
            .setContentTitle(item.title).setContentText(item.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.message))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setSilent(channel == TIPS || item.id.startsWith("preview:"))
            .setPriority(if (channel == ORDERS) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true).setContentIntent(pending).build()
        manager.notify(alertTag(item), 73, message)
    }

    private suspend fun store(app: FarmEasyApplication,user: Farmer,item: AppNotification,channel:String,notify:Boolean) {
        if (!active(app,user)) return
        val dao = app.containerFor(user).notificationDao
        if (dao.addNew(item) && notify) withContext(Dispatchers.Main) {
            if (active(app,user)) runCatching {
                post(app,item,channel)
            }
        }
    }

    private suspend fun request(app: FarmEasyApplication,user: Farmer,path:String,body:JSONObject? = null):String {
        val token = app.auth.authenticated { t,id -> check(id == user.id); t }.getOrThrow()
        val request = Request.Builder().url(app.auth.projectNamespace + "/rest/v1/" + path)
            .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY).header("Authorization","Bearer $token")
        if (body != null) request.post(body.toString().toRequestBody("application/json".toMediaType()))
        return http.newCall(request.build()).execute().use {
            check(it.isSuccessful) { "Alerts HTTP ${it.code}" }
            it.body?.string().orEmpty()
        }
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    internal fun marketItem(app: Context,row: JSONObject,initial: Boolean): AppNotification {
        val id = row.getLong("id")
        val purchase = if(row.isNull("purchase")) "" else " #"+row.getString("purchase").take(8)
        val title = label(app,"Marketplace","बाज़ार","बाजारपेठ")+purchase
        val date = runCatching { kotlin.time.Instant.parse(row.getString("created")).toEpochMilliseconds() }.getOrDefault(System.currentTimeMillis())
        val category = if (purchase.isEmpty()) label(app,"Store","बाज़ार","बाजारपेठ")
            else label(app,"Orders","ऑर्डर","ऑर्डर")
        return AppNotification("order:$id",title,row.getString("status").replace('_',' '),category,date,initial)
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    suspend fun orders(app: FarmEasyApplication,user: Farmer) = withContext(Dispatchers.IO) {
        if (user.isDemoUser) return@withContext
        orderLock.withLock {
            val state = prefs(app,user)
            val initial = !state.contains("orders")
            var cursor = state.getLong("orders",0)
            val direction = if (initial) "desc" else "asc"
            val list = JSONArray(request(app,user,
                "market_notices?select=id,purchase,status,created&recipient=eq.${user.id}&id=gt.$cursor&order=id.$direction&limit=100"))
            for (i in 0 until list.length()) {
                val row = list.getJSONObject(i)
                val id = row.getLong("id")
                val item = marketItem(app,row,initial)
                store(app,user,item,ORDERS,!initial)
                cursor = maxOf(cursor,id)
            }
            state.edit().putLong("orders",cursor).apply()
        }
    }

    suspend fun headlines(app:FarmEasyApplication,user:Farmer,source:FarmFeed,items:List<Headline>) = newsLock.withLock {
        if (!active(app,user) || items.isEmpty()) return@withLock
        val state = prefs(app,user)
        val key = source.name
        val last = state.getLong(key,0)
        val fresh = items.filter { it.published > last }
        val recent = fresh.filter { System.currentTimeMillis() - it.published < 86400000L }
        val selected = if (last == 0L) fresh.take(1) else fresh
        for (story in selected) {
            val item = AppNotification("news:"+story.link,source.publisher,story.title,label(app,"News","खबरें","बातम्या"),story.published,last == 0L)
            store(app,user,item,NEWS,last != 0L && story == recent.firstOrNull())
        }
        state.edit().putLong(key,maxOf(last,items.maxOf { it.published })).apply()
    }

    private suspend fun news(app: FarmEasyApplication,user:Farmer,force:Boolean) = supervisorScope {
        for (source in FarmFeed.entries) launch(Dispatchers.IO) {
            runCatching {
                val result = NewsCache.load(app.cacheDir, source, force)
                if (!result.failed) headlines(app,user,source,result.items)
            }
        }
    }

    private suspend fun weather(app:FarmEasyApplication,user:Farmer) {
        val state = prefs(app,user)
        if (System.currentTimeMillis()-state.getLong("weather_check",0)<3_600_000) return
        val repo = app.containerFor(user).weatherRepository
        val report = repo.refreshWeather(user.region).getOrThrow()
        if (report.isCached || report.lastUpdated <= 0) return
        state.edit().putLong("weather_check",System.currentTimeMillis()).apply()
        weatherItem(app,report)?.let { store(app,user,it,WEATHER,true) }
    }

    internal fun weatherItem(app: Context,report: WeatherReport): AppNotification? {
        if (report.isCached || report.lastUpdated <= 0) return null
        if (report.precipitationMm <= 0 && report.windSpeedKmh < 40 && report.temperatureCelsius < 40) return null
        val title = label(app,"Weather update","मौसम अपडेट","हवामान अपडेट")
        val summary = "${report.locationName} · ${report.temperatureCelsius}°C · ${report.precipitationMm} mm · ${report.windSpeedKmh} km/h"
        return AppNotification("weather:"+(report.lastUpdated/21600000),title,summary,label(app,"Weather","मौसम","हवामान"))
    }

    // Preserve opt-outs from the previous release.
    private fun tipsEnabled(app: FarmEasyApplication,user: Farmer) =
        prefs(app,user).getInt("tip_cap",3) != 0

    private suspend fun tip(app: FarmEasyApplication,user: Farmer,slot: Long) = tipLock.withLock {
        val state = prefs(app,user)
        val now = System.currentTimeMillis()
        val last = state.getLong("last_tip",0)
        if (!active(app,user) || !tipsEnabled(app,user) || !FarmTips.allowed(slot,now,last)) return@withLock
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return@withLock
        channels(app)
        if (Build.VERSION.SDK_INT >= 26 && app.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(TIPS)?.importance == NotificationManager.IMPORTANCE_NONE) return@withLock
        val serial = state.getInt("tip_serial",0)
        val seen = state.getStringSet("tip_articles",emptySet()).orEmpty()
        val stories = if (slot % 5 == 2L) withContext(Dispatchers.IO) {
            FarmFeed.entries.flatMap { source ->
                NewsCache.snapshots.value[source]?.items ?: runCatching {
                    source.parse(java.io.File(app.cacheDir,"agriculture-${source.name}.rss").readText())
                }.getOrDefault(emptyList())
            }
        } else emptyList()
        val item = FarmTips.message(user,now,serial,language(app),stories,seen)
        val changes = state.edit().putInt("tip_serial",serial+1).putLong("last_tip",now)
        if (item.id.startsWith("tip:article:")) {
            val fresh = stories.filter { now-it.published in 0L until 24*FarmTips.HOUR }.map { it.link }
            changes.putStringSet("tip_articles",seen.intersect(fresh.toSet()) + item.id.removePrefix("tip:article:"))
        }
        changes.apply()
        store(app,user,item,TIPS,true)
    }

    fun register(app:FarmEasyApplication) {
        if (FirebaseApp.getApps(app).isEmpty()) return
        val user = app.auth.getCurrentFarmer().value ?: return
        if (user.isDemoUser) return
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            appScope.launch {
                runCatching {
                    val body = JSONObject().put("device_token",token).put("lang",language(app))
                    request(app,user,"rpc/register_farm_device",body)
                    request(app,user,"rpc/set_hourly_farm_tips",JSONObject()
                        .put("device_token",token).put("enabled",tipsEnabled(app,user)))
                }
            }
        }
    }

    suspend fun watch(app:FarmEasyApplication,user:Farmer) = coroutineScope {
        if (user.isDemoUser) return@coroutineScope
        channels(app)
        schedule(app)
        register(app)
        launch { OrderUpdates.watch(app.auth,true).collect { runCatching { orders(app,user) } } }
        launch { while (isActive) { runCatching { orders(app,user) }; delay(120_000) } }
        launch { while (isActive) { news(app,user,false); delay(FarmFeed.INTERVAL) } }
        launch { while (isActive) { runCatching { weather(app,user) }; delay(3600000) } }
    }

    suspend fun background(app:FarmEasyApplication,jobId:Int,tipSlot:Long) = supervisorScope {
        if (app.auth.getCurrentFarmer().value == null) app.auth.restore().getOrThrow()
        val user = app.auth.getCurrentFarmer().value ?: return@supervisorScope
        if (user.isDemoUser) return@supervisorScope
        if (jobId == TIP_JOB) {
            tip(app,user,tipSlot)
        } else if (jobId == MARKET_JOB) {
            orders(app,user)
        } else if (jobId == NEWS_JOB) {
            news(app,user,true)
        } else {
            val market = async { orders(app,user) }
            launch { runCatching { weather(app,user) } }
            news(app,user,false)
            market.await()
        }
    }
}

class AlertMessaging : FirebaseMessagingService() {
    override fun onNewToken(token:String) = AlertSync.register(application as FarmEasyApplication)
    override fun onMessageReceived(message: RemoteMessage) {
        message.data["tip_slot"]?.toLongOrNull()?.let { slot ->
            if (slot == FarmTips.slot(System.currentTimeMillis())) AlertSync.schedule(this,TIP_JOB,slot)
        }
        when (message.data["kind"]) {
            "news" -> AlertSync.schedule(this,NEWS_JOB)
            "market" -> AlertSync.schedule(this,MARKET_JOB)
        }
    }
    override fun onDeletedMessages() {
        AlertSync.schedule(this,NEWS_JOB)
        AlertSync.schedule(this,MARKET_JOB)
    }
}

class AlertJob : JobService() {
    private val jobs = mutableMapOf<Int, Job>()
    override fun onStartJob(params:JobParameters):Boolean {
        jobs[params.jobId] = CoroutineScope(Dispatchers.Main).launch {
            val result = runCatching { AlertSync.background(application as FarmEasyApplication,params.jobId,params.extras.getLong("slot",0L)) }
            if (isActive) {
                jobs.remove(params.jobId)
                jobFinished(params,result.isFailure)
            }
        }
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean {
        jobs.remove(params.jobId)?.cancel()
        return true
    }
}
