package com.example.farmeasy.data.repository

import com.example.farmeasy.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import okhttp3.*

/** PostgreSQL INSERT notifications are hints. Reread the authenticated order snapshot. */
internal object OrderUpdates {
    private val client by lazy { OkHttpClient() }
    fun watch(auth:AuthRepositoryImpl, noticesOnly:Boolean = false) = callbackFlow {
        val (token,uid)=auth.authenticated { t,u -> t to u }.getOrThrow()
        val url=auth.projectNamespace.replaceFirst("https://","wss://")+
            "/realtime/v1/websocket?apikey="+BuildConfig.SUPABASE_PUBLISHABLE_KEY+"&vsn=1.0.0"
        val request=Request.Builder().url(url).build()
        val change=buildJsonObject {
            put("event","INSERT")
            put("schema","public")
            put("table","market_notices")
            put("filter","recipient=eq.$uid")
        }
        val join=buildJsonObject {
            put("topic",if (noticesOnly) "realtime:inbox" else "realtime:order-alerts")
            put("event","phx_join")
            put("ref","1")
            putJsonObject("payload"){
                put("access_token",token)
                putJsonObject("config"){ putJsonArray("postgres_changes"){add(change);if (!noticesOnly) add(buildJsonObject { put("event","*");put("schema","public");put("table","shop_availability") })} }
            }
        }
        val listener=object:WebSocketListener(){
            override fun onOpen(webSocket:WebSocket,response:Response) { webSocket.send(join.toString()) }
            override fun onMessage(webSocket:WebSocket,text:String) {
                val msg=runCatching{Json.parseToJsonElement(text).jsonObject}.getOrNull() ?: return
                when(msg["event"]?.jsonPrimitive?.content){
                    "postgres_changes" -> trySend(Unit)
                    "phx_reply" -> if(msg["ref"]?.jsonPrimitive?.content=="1"){
                        if(msg["payload"]?.jsonObject?.get("status")?.jsonPrimitive?.content=="ok")trySend(Unit)
                        else close(IllegalStateException())
                    }
                    "phx_error","phx_close" -> close(IllegalStateException())
                }
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?) { close(t) }
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String) { close(IllegalStateException()) }
        }
        val socket=client.newWebSocket(request,listener)
        val beat=launch {
            repeat(90){ i->
                delay(25000)
                socket.send("""{"topic":"phoenix","event":"heartbeat","payload":{},"ref":"${i+2}"}""")
            }
            close(IllegalStateException())
        }
        awaitClose { beat.cancel();socket.cancel() }
    }.conflate().retryWhen { _,attempt -> delay(2000L*(attempt+1).coerceAtMost(10));true }
}
