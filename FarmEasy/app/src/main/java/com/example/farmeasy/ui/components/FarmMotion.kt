package com.example.farmeasy.ui.components

import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*

internal object FarmMotion {
    const val short = 170
    const val screen = 260
    fun enter(back: Boolean = false) = fadeIn(tween(screen)) +
        slideInHorizontally(tween(screen)) { if (back) -it/18 else it/12 }
    fun leave(back: Boolean = false) = fadeOut(tween(short)) +
        slideOutHorizontally(tween(short)) { if (back) it/12 else -it/18 }
}

// Android's duration scale also controls finite Compose transitions.
@Composable internal fun moving(): Boolean {
    val owner = LocalLifecycleOwner.current
    val lifecycle by owner.lifecycle.currentStateAsState()
    val context = LocalContext.current
    return remember(context,lifecycle) {
        lifecycle.isAtLeast(Lifecycle.State.STARTED) &&
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0f
    }
}

@Composable internal fun Modifier.pressFeedback(): Modifier {
    var down by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(if(down) .97f else 1f,tween(115),label="Press")
    return graphicsLayer { scaleX=scale.value; scaleY=scale.value }.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed=false)
            down=true
            try { waitForUpOrCancellation() } finally { down=false }
        }
    }
}

@Composable internal fun Modifier.selectedMotion(selected: Boolean): Modifier {
    val scale = animateFloatAsState(if(selected) 1.14f else 1f,spring(.55f,500f),label="Selected")
    return graphicsLayer { scaleX=scale.value; scaleY=scale.value }
}

@Composable internal fun reveal(value: Float = 1f): State<Float> {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started=true }
    return animateFloatAsState(if(started)value else 0f,tween(FarmMotion.screen),label="Reveal")
}

@Composable internal fun Modifier.revealContent(): Modifier {
    val phase = reveal()
    return graphicsLayer { alpha=phase.value;translationY=(1f-phase.value)*6.dp.toPx() }
}

@Composable internal fun AnimatedScreenTransition(loading:Boolean,layout:Skeleton,content:@Composable ()->Unit) {
    // Keep a single composition of the actual screen, including launchers and effects.
    if(loading) FeatureSkeleton(layout)
    else Box(Modifier.fillMaxSize().revealContent()) { content() }
}

@Composable internal fun AnimatedSuccessState(text:String) {
    Text("✓  "+text,Modifier.revealContent().semantics { liveRegion=LiveRegionMode.Polite },
        color=MaterialTheme.colorScheme.primary)
}
@Composable internal fun AnimatedErrorState(text:String) {
    Text(text,Modifier.revealContent().semantics { liveRegion=LiveRegionMode.Polite },
        color=MaterialTheme.colorScheme.error)
}
@Composable internal fun AnimatedEmptyState(text:String) {
    Text(text,Modifier.revealContent().padding(vertical=14.dp),style=MaterialTheme.typography.titleMedium)
}
@Composable internal fun LoadingOverlay() {
    Box(Modifier.fillMaxWidth().height(4.dp)) { SkeletonImage(Modifier.fillMaxSize()) }
}

private val LocalPhase = staticCompositionLocalOf<State<Float>?> { null }

@Composable private fun shimmerClock(): State<Float> {
    if(!moving()) return remember { mutableFloatStateOf(-1f) }
    return rememberInfiniteTransition(label="Shimmer").animateFloat(0f,1f,
        infiniteRepeatable(tween(1450,easing=LinearEasing)),label="Sweep")
}

@Composable internal fun Modifier.shimmerEffect(radius:Dp=14.dp): Modifier {
    val phase = LocalPhase.current ?: shimmerClock()
    val color = MaterialTheme.colorScheme.onSurface
    return drawWithCache {
        val r=CornerRadius(radius.toPx())
        val base=color.copy(alpha=.09f)
        val sheen=color.copy(alpha=.065f)
        val brush=Brush.linearGradient(listOf(Color.Transparent,sheen,Color.Transparent),
            Offset.Zero,Offset(112.dp.toPx(),24.dp.toPx()),TileMode.Clamp)
        val paint=Paint().apply { brush.applyTo(this@drawWithCache.size,this,1f) }
        val mask=Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero,size),r)) }
        onDrawBehind {
            drawRoundRect(base,cornerRadius=r)
            if(phase.value>=0) {
                val x=(size.width+170.dp.toPx())*phase.value-145.dp.toPx()
                with(drawContext.canvas) {
                    save()
                    clipPath(mask)
                    translate(x,0f)
                    drawRect(Rect(0f,0f,140.dp.toPx(),size.height),paint)
                    restore()
                }
            }
        }
    }
}

@Composable internal fun TypingDots() {
    val tint = MaterialTheme.colorScheme.primary
    val wave = shimmerClock()
    Canvas(Modifier.size(32.dp,14.dp)) {
        repeat(3) { i ->
            val amount = if(wave.value<0) 0f else kotlin.math.sin((wave.value*2f-i*.24f)*Math.PI.toFloat())
            drawCircle(tint.copy(alpha=.75f+.25f*amount),3.dp.toPx(), Offset((5+i*11).dp.toPx(),center.y-amount*3.dp.toPx()))
        }
    }
}

@Composable internal fun ScanLine() {
    val phase=shimmerClock()
    Canvas(Modifier.fillMaxSize()) {
        val y=size.height*phase.value
        if(y>=0)drawLine(Color(0xffbcff93),Offset(0f,y),Offset(size.width,y),3.dp.toPx())
    }
}

internal enum class Skeleton { Dashboard,Weather,Farms,Chat,Scan,Soil,Schemes,Loans,Dealers,Market,Product,Cart,Checkout,Orders,Profile,Inbox,Advice,News,Seller }

@Composable internal fun SkeletonImage(modifier:Modifier) = Box(modifier.shimmerEffect())
@Composable internal fun SkeletonText(fraction:Float=1f,height:Int=13) =
    Box(Modifier.fillMaxWidth(fraction).height(height.dp).shimmerEffect(6.dp))
@Composable private fun SkeletonCard(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.28f),
        RoundedCornerShape(20.dp)).padding(16.dp),verticalArrangement=Arrangement.spacedBy(11.dp),content=content)
}
@Composable private fun Summary(image:Int=0,lines:Int=2,action:Boolean=false) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
        if(image>0)SkeletonImage(Modifier.size(image.dp))
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(9.dp)) {
            SkeletonText(.72f,17)
            repeat(lines-1) { SkeletonText(if(it%2==0).94f else .5f) }
        }
        if(action)SkeletonImage(Modifier.size(76.dp,38.dp))
    }
}
@Composable private fun Tiles(count:Int,height:Int) {
    Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        repeat(count){ SkeletonImage(Modifier.weight(1f).height(height.dp)) }
    }
}
@Composable internal fun FeatureSkeleton(layout:Skeleton,modifier:Modifier=Modifier,map:Boolean=true) {
    CompositionLocalProvider(LocalPhase provides shimmerClock()) {
        Column(modifier.fillMaxWidth().clipToBounds().padding(if(layout in listOf(Skeleton.Scan,Skeleton.Soil,Skeleton.News,Skeleton.Dealers))0.dp else 16.dp)
            .semantics { progressBarRangeInfo=ProgressBarRangeInfo.Indeterminate },
            verticalArrangement=Arrangement.spacedBy(15.dp)) {
            when(layout) {
                Skeleton.Dashboard -> {
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            SkeletonText(.72f,24);SkeletonText(.53f)
                        }
                        Box(Modifier.size(52.dp).shimmerEffect(26.dp))
                    }
                    SkeletonImage(Modifier.fillMaxWidth().height(185.dp))
                    SkeletonText(.54f,18)
                    repeat(2){ Tiles(2,100) }
                    SkeletonText(.64f,22)
                    repeat(2){ SkeletonCard { Summary(lines=4) } }
                }
                Skeleton.Weather -> {
                    Tiles(1,170); Tiles(5,86); Tiles(1,130)
                    repeat(7){Summary(34,1,true)}
                }
                Skeleton.Farms -> repeat(3){SkeletonCard {Summary(64,3); SkeletonText(.9f,7);Tiles(2,36)}}
                Skeleton.Chat -> {
                    Tiles(3,40)
                    repeat(4){SkeletonImage(Modifier.align(if(it%2==0)Alignment.Start else Alignment.End)
                        .fillMaxWidth(if(it%2==0).81f else .6f).height(if(it%2==0)96.dp else 54.dp))}
                }
                Skeleton.Soil -> SkeletonCard {
                    SkeletonImage(Modifier.align(Alignment.CenterHorizontally).size(140.dp))
                    repeat(4){SkeletonText(.55f);SkeletonText(.96f,7)}
                    Summary(lines=4)
                }
                Skeleton.Scan -> SkeletonCard {Summary(52,3);SkeletonText(.84f,8);Summary(lines=4)}
                Skeleton.Schemes,Skeleton.Loans,Skeleton.Advice -> {
                    SkeletonText(.58f,23)
                    if(layout!=Skeleton.Loans)Tiles(3,42)
                    repeat(3){SkeletonCard {
                        Summary(lines=if(layout==Skeleton.Loans)6 else 4)
                        SkeletonImage(Modifier.align(Alignment.End).size(134.dp,42.dp))
                    }}
                }
                Skeleton.Dealers -> {
                    if(map)Tiles(1,240)
                    repeat(3){SkeletonCard {Summary(58,3);SkeletonText(.36f);Tiles(2,42)}}
                }
                Skeleton.Market -> {
                    Summary(lines=1,action=true)
                    Tiles(1,132)
                    SkeletonText(.57f,20)
                    repeat(2) { Tiles(3,119) }
                    SkeletonText(.49f,20)
                    Tiles(2,108)
                }
                Skeleton.Product -> {Tiles(1,210);Summary(lines=3,action=true);SkeletonCard{Summary(52,3)};Tiles(1,80)}
                Skeleton.Cart -> {repeat(3){Summary(72,3,true)};SkeletonCard{Summary(lines=5)};Tiles(1,52)}
                Skeleton.Checkout -> {SkeletonCard{Summary(42,3)};SkeletonCard{Summary(lines=5)};Tiles(2,54);Tiles(1,52)}
                Skeleton.Orders -> repeat(3){SkeletonCard{Summary(58,3);Tiles(4,6);Summary(24,1)}}
                Skeleton.Profile,Skeleton.Seller -> {Summary(74,3);repeat(6){SkeletonCard{Summary(32,2)}}}
                Skeleton.Inbox,Skeleton.News -> repeat(if(layout==Skeleton.News)2 else 6){SkeletonCard{Summary(if(layout==Skeleton.News)0 else 32,3)}}
            }
        }
    }
}
