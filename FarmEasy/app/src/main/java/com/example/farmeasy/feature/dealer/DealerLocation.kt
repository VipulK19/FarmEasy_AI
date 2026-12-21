package com.example.farmeasy.feature.dealer

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlin.coroutines.resume

internal fun Context.permitted(permission:String) =
    ContextCompat.checkSelfPermission(this,permission)==PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
internal suspend fun currentFix(context:Context):Location? = coroutineScope {
    val precise=context.permitted(Manifest.permission.ACCESS_FINE_LOCATION)
    if(!precise && !context.permitted(Manifest.permission.ACCESS_COARSE_LOCATION))return@coroutineScope null
    val manager=context.getSystemService(LocationManager::class.java)
    if(!LocationManagerCompat.isLocationEnabled(manager))return@coroutineScope null
    val providers=listOfNotNull(
        if(precise) LocationManager.GPS_PROVIDER else null,
        if(android.os.Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null,
        LocationManager.NETWORK_PROVIDER
    )
        .filter { manager.isProviderEnabled(it) }
    val fixes=Channel<Location?>(providers.size)
    val jobs=providers.map { provider -> launch {
        val fix=try {
            suspendCancellableCoroutine<Location?> { cont ->
                val signal=androidx.core.os.CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                LocationManagerCompat.getCurrentLocation(manager,provider,signal,
                    ContextCompat.getMainExecutor(context)){ cont.resume(it) }
            }
        } catch(e:CancellationException){ throw e } catch(_:Exception){null}
        fixes.send(fix?.takeIf { it.hasAccuracy() && SystemClock.elapsedRealtimeNanos()-it.elapsedRealtimeNanos in 0L..90000000000L })
    } }
    var best:Location?=null
    try {
        withTimeoutOrNull(14000) {
            repeat(jobs.size){
                val fix=fixes.receive()
                if(fix!=null && fix.accuracy<(best?.accuracy ?: Float.MAX_VALUE))best=fix
                if((!precise && best!=null) || (best?.accuracy ?: Float.MAX_VALUE)<=75f)return@withTimeoutOrNull
            }
        }
    }finally{jobs.forEach { it.cancel() }}
    best
}
