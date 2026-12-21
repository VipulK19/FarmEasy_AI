package com.example.farmeasy.feature.dealer

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import com.example.farmeasy.domain.model.*
import com.example.farmeasy.ui.localized
import kotlinx.coroutines.*
import okhttp3.*
import java.io.File
import kotlin.math.*

private object Tiles {
    private var http:OkHttpClient?=null
    @Synchronized fun client(context:Context):OkHttpClient = http ?: OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir,"dealerTiles"),48L*1024*1024))
        .callTimeout(12,java.util.concurrent.TimeUnit.SECONDS)
        .build().also { http=it }
}

@Composable private fun Tile(url:String,modifier:Modifier){
    val app=LocalContext.current.applicationContext
    var failed by remember(url){mutableStateOf(false)}
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,url){
        val call=Tiles.client(app).newCall(Request.Builder().url(url)
            .header("User-Agent","FarmEasyAndroid/1.0 (+https://github.com/VipulK19/FarmEasy_AI)").build())
        val worker=launch(Dispatchers.IO){
            try {
                call.execute().use { response ->
                    if(response.isSuccessful) value=response.body?.byteStream()?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
                }
            }catch(_:java.io.IOException){ /* Markers and the list remain usable offline. */ }
        }
        try { worker.join(); failed=value==null } finally { call.cancel() }
    }
    bitmap?.let { Image(it,null,modifier.testTag("dealer-map-tile")) } ?: Box(modifier.border(1.dp,Color.LightGray),contentAlignment=Alignment.Center){
        if(failed)Text(localized("Map tile unavailable"),style=MaterialTheme.typography.labelSmall)
    }
}

private fun x(lon:Double)=(lon+180)/360
private fun y(lat:Double)=(1-asinh(tan(Math.toRadians(lat.coerceIn(-85.05,85.05))))/PI)/2

@Composable internal fun DealerMap(place:WeatherPlace,radius:Int,dealers:List<Dealer>,gps:Boolean,select:(Dealer)->Unit){
    val uri=LocalUriHandler.current
    var group by remember(dealers,place,radius){ mutableStateOf(emptyList<Dealer>()) }
    if(group.isNotEmpty()) AlertDialog(
        onDismissRequest={group=emptyList()},
        title={Text(localized("Agri Dealer Locator"))},
        text={
            LazyColumn {
                items(group,key={it.id}) { d ->
                    Column(Modifier.fillMaxWidth().testTag("choice-"+d.id).clickable {
                        group=emptyList()
                        select(d)
                    }.padding(vertical=12.dp)){
                        Text(d.name,style=MaterialTheme.typography.titleMedium)
                        Text("%.2f km".format(d.distanceKm)+" · "+d.address)
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton={ TextButton({group=emptyList()}){Text(localized("Back"))} }
    )
    BoxWithConstraints(Modifier.fillMaxWidth().height(350.dp).clipToBounds().background(Color(0xffe7eee8))){
        val w=constraints.maxWidth
        val h=constraints.maxHeight
        val tile=with(LocalDensity.current){256.dp.roundToPx()}
        val initial=log2(40075*cos(Math.toRadians(place.lat))*min(w,h)*0.38/(radius*tile)).coerceIn(2.0,18.0)
        var cx by remember(place,radius){mutableDoubleStateOf(x(place.lng))}
        var cy by remember(place,radius){mutableDoubleStateOf(y(place.lat))}
        var zoom by remember(place,radius){mutableDoubleStateOf(initial)}
        val z=zoom.roundToInt()
        val count=1 shl z
        val size=(tile*2.0.pow(zoom-z)).roundToInt()
        val scale=size.toDouble()*count
        val left=cx*scale-w/2.0
        val top=cy*scale-h/2.0
        fun position(lat:Double,lon:Double)=IntOffset((x(lon)*scale-left).roundToInt(),(y(lat)*scale-top).roundToInt())
        Box(Modifier.fillMaxSize().pointerInput(place,radius,tile){
            detectTransformGestures { _,pan,factor,_ ->
                val extent=tile*2.0.pow(zoom)
                cx=(cx-pan.x/extent).coerceIn(0.0,1.0)
                cy=(cy-pan.y/extent).coerceIn(0.0,1.0)
                zoom=(zoom+log2(factor.toDouble())).coerceIn(2.0,18.0)
            }
        }){
            val edge=with(LocalDensity.current){size.toDp()}
            for(i in floor(left/size).toInt()..floor((left+w-1)/size).toInt())
                for(j in floor(top/size).toInt()..floor((top+h-1)/size).toInt()){
                    if(i in 0 until count && j in 0 until count) key(z,i,j){
                        Tile("https://tile.openstreetmap.org/$z/$i/$j.png",
                            Modifier.offset { IntOffset((i.toDouble()*size-left).roundToInt(),(j.toDouble()*size-top).roundToInt()) }.requiredSize(edge))
                    }
                }
            // A shared target opens a picker so even co-located shops are reachable.
            val gap=with(LocalDensity.current){44.dp.roundToPx()}
            val groups=linkedMapOf<IntOffset,MutableList<Dealer>>()
            for(d in dealers){
                val point=position(d.latitude,d.longitude)
                if(point.x !in 0..w || point.y !in 0..h)continue
                val anchor=groups.keys.firstOrNull{abs(it.x-point.x)<gap && abs(it.y-point.y)<gap} ?: point
                groups.getOrPut(anchor){mutableListOf()}.add(d)
            }
            groups.forEach { (point,members) ->
                val d=members.first()
                key(d.id){
                    IconButton({if(members.size==1)select(d) else group=members},
                        Modifier.offset { point-IntOffset(22.dp.roundToPx(),39.dp.roundToPx()) }
                            .size(44.dp).testTag("marker-"+d.id)){
                        if(members.size==1) Icon(Icons.Default.LocationOn,d.name,Modifier.size(36.dp),tint=Color(0xff006638))
                        else Surface(shape=CircleShape,color=Color(0xff006638)){
                            Text(members.size.toString(),Modifier.padding(horizontal=10.dp,vertical=7.dp),color=Color.White)
                        }
                    }
                }
            }
            Box(Modifier.offset { position(place.lat,place.lng)-IntOffset(9.dp.roundToPx(),9.dp.roundToPx()) }
                .size(18.dp).background(Color(0xff135ed9),CircleShape).border(3.dp,Color.White,CircleShape))
        }
        Surface(Modifier.align(Alignment.TopStart).padding(6.dp),shape=MaterialTheme.shapes.small){
            Text("🔵 "+localized(if(gps)"Your location" else "Search centre"),Modifier.padding(6.dp),style=MaterialTheme.typography.labelMedium)
        }
        Card(Modifier.align(Alignment.CenterEnd).padding(6.dp)){
            IconButton({zoom=min(18.0,zoom+1)}){Icon(Icons.Default.Add,localized("Zoom in"))}
            IconButton({zoom=max(2.0,zoom-1)}){Icon(Icons.Default.Remove,localized("Zoom out"))}
            IconButton({cx=x(place.lng);cy=y(place.lat);zoom=initial}){Icon(Icons.Default.MyLocation,localized("Recenter"))}
        }
        Text("© OpenStreetMap contributors",Modifier.align(Alignment.BottomEnd).background(Color.White)
            .clickable { runCatching { uri.openUri("https://www.openstreetmap.org/copyright") } }.padding(4.dp),
            color=Color.Black,style=MaterialTheme.typography.labelSmall)
    }
}
