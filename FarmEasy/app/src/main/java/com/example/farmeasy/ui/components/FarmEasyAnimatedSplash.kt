package com.example.farmeasy.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*


@Composable internal fun LaunchSurface(restoring:Boolean,launch:Boolean,content:@Composable ()->Unit) {
    // Readiness is controlled exclusively by session restoration, never by animation.
    if (restoring) {
        if (launch) FarmEasyAnimatedSplash()
        else FarmEasyAnimatedSplash(animate=false)
    } else content()
}

@Composable internal fun FarmEasyAnimatedSplash(modifier:Modifier=Modifier,dark:Boolean=isSystemInDarkTheme(),animate:Boolean=true) {
    val motion=animate && moving()
    val growth=remember { Animatable(if(motion)0f else 1f) }
    LaunchedEffect(motion) { if(motion)growth.animateTo(1f,tween(390,easing=LinearEasing)) else growth.snapTo(1f) }
    val breeze=if(motion)rememberInfiniteTransition(label="Breeze").animateFloat(0f,1f,
        infiniteRepeatable(tween(1850,easing=FastOutSlowInEasing),RepeatMode.Reverse),label="Leaves")
        else remember { mutableFloatStateOf(.5f) }
    val ink=if(dark)Color(0xffefffe7) else Color(0xff074832)
    val green=if(dark)Color(0xff65d898) else Color(0xff087651)
    val lime=if(dark)Color(0xffc4ee79) else Color(0xff699e22)
    val colors=if(dark)listOf(Color(0xff143e30),Color(0xff08291f),Color(0xff041911))
        else listOf(Color(0xfff4ffdc),Color(0xffdcf5db),Color(0xffa3deb8))
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(colors)),contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w=size.width
            val h=size.height
            for(i in 0..2) {
                val y=h*(.81f+i*.06f)
                val field=Path().apply {
                    moveTo(0f,y)
                    cubicTo(w*.34f,y-h*.15f*(i-1),w*.73f,y+h*.14f*(i-1),w,y-h*.05f)
                    lineTo(w,h);lineTo(0f,h);close()
                }
                drawPath(field,green.copy(alpha=.10f))
            }
            repeat(7) { i ->
                val center=Offset(w*(.09f+(i*37%84)/100f),h*(.08f+(i*23%68)/100f)+12.dp.toPx()*breeze.value)
                rotate(32f*i+breeze.value*12f,center) {
                    drawOval(green.copy(alpha=.11f),center-Offset(4.dp.toPx(),11.dp.toPx()),Size(8.dp.toPx(),22.dp.toPx()))
                }
            }
        }
        Column(Modifier.padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Canvas(Modifier.size(136.dp)) {
                val p=FastOutSlowInEasing.transform((growth.value*1.65f).coerceAtMost(1f))
                val unit=size.width/144f
                scale(unit*(.84f+.16f*p+.025f*breeze.value),pivot=Offset.Zero) {
                    drawCircle(ink.copy(alpha=.06f*p),70f,Offset(72f,72f))
                    drawCircle(Color(0xffffc653).copy(alpha=p),10f,Offset(47f,37f))
                    drawLine(green.copy(alpha=p),Offset(72f,97f),Offset(72f,97f-p*44f),5f,StrokeCap.Round)
                    fun leaf(x:Float,y:Float,side:Float,f:Float,color:Color) {
                        if(f<=0f)return
                        translate(x,y) {
                            scale(side*f,f,Offset.Zero) {
                                val shape=Path().apply {
                                    moveTo(0f,0f);cubicTo(-5f,-24f,9f,-36f,41f,-39f)
                                    cubicTo(38f,-8f,25f,3f,0f,0f);close()
                                }
                                drawPath(shape,color)
                                drawLine(colors[1],Offset(0f,0f),Offset(25f,-24f),2.4f,StrokeCap.Round)
                            }
                        }
                    }
                    leaf(73f,68f,1f,p,green)
                    leaf(71f,84f,-1f,((growth.value-.15f)*2f).coerceIn(0f,1f),lime)
                    for(i in 0..2) {
                        val y=101f+i*9f
                        val a=34f-i*8f
                        val row=Path().apply {moveTo(72f-a,y);quadraticTo(72f,y-13f,72f+a,y)}
                        drawPath(row,green.copy(alpha=p),style=Stroke(5f,cap=StrokeCap.Round))
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("FarmEasy",color=ink,fontSize=40.sp,fontWeight=FontWeight.ExtraBold,letterSpacing=(-1.6).sp,
                modifier=Modifier.graphicsLayer {
                    alpha=((growth.value-.16f)*2.6f).coerceIn(0f,1f)
                    translationY=(1-alpha)*12.dp.toPx()
                })
            Text("Smart Farming. Better Tomorrow.",color=ink.copy(alpha=.81f),fontSize=15.sp,
                textAlign=TextAlign.Center,fontWeight=FontWeight.Medium,modifier=Modifier.padding(top=6.dp).graphicsLayer {
                    alpha=((growth.value-.48f)*2.65f).coerceIn(0f,1f)
                    translationY=(1f-alpha)*9.dp.toPx()
                })
        }
    }
}
