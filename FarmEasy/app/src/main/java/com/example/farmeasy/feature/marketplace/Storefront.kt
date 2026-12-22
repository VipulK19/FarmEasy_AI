package com.example.farmeasy.feature.marketplace

import com.example.farmeasy.ui.components.*

import com.example.farmeasy.ui.localized

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

internal val Leaf:Color @Composable get()=MaterialTheme.colorScheme.primary
internal val Pine:Color @Composable get()=MaterialTheme.colorScheme.onPrimaryContainer
internal val Mint:Color @Composable get()=MaterialTheme.colorScheme.primaryContainer
internal val Fog:Color @Composable get()=MaterialTheme.colorScheme.surfaceVariant
internal val Ink:Color @Composable get()=MaterialTheme.colorScheme.onSurface
internal val Muted:Color @Composable get()=MaterialTheme.colorScheme.onSurfaceVariant
internal val ShopColors=lightColorScheme(primary=Color(0xff08783f),onPrimary=Color.White,
    primaryContainer=Color(0xffe7f6e8),onPrimaryContainer=Color(0xff123c2c),secondaryContainer=Color(0xffe7f6e8),
    surface=Color.White,background=Color(0xfff4f6f5),onSurface=Color(0xff16251e),onBackground=Color(0xff16251e),
    surfaceVariant=Color(0xfff4f6f5),onSurfaceVariant=Color(0xff53655b),outlineVariant=Color(0xffe0e8e2),surfaceContainer=Color.White)
internal fun Long.rupees()=money(this).removeSuffix(".00")
internal fun RowData.photo()=valuesOf("images").firstOrNull().orEmpty()

@Composable internal fun Small(label:String,color:Color=Muted)=Text(localized(label),color=color,style=MaterialTheme.typography.bodySmall)
@Composable internal fun BadgeText(label:String)=Surface(color=Mint,shape=RoundedCornerShape(8.dp)){
    Text(localized(label),Modifier.padding(horizontal=8.dp,vertical=4.dp),color=Pine,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
}
@Composable internal fun Shine(modifier:Modifier){
    SkeletonImage(modifier)
}
@Composable internal fun ProduceImage(path:String,label:String,height:Int=108){
    val context=LocalContext.current
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface),contentAlignment=Alignment.Center){
        if(path.isBlank())Icon(Icons.Default.Spa,"Photo pending",tint=Leaf)
        else SubcomposeAsyncImage(
            model=remember(path){ImageRequest.Builder(context).data(imageUrl(path)).crossfade(170).build()},
            contentDescription=label,contentScale=ContentScale.Fit,modifier=Modifier.fillMaxSize().padding(4.dp),
            loading={Shine(Modifier.fillMaxSize())},
            error={Box(contentAlignment=Alignment.Center){Small("Photo unavailable")}})
    }
}
@Composable internal fun Buy(vm:MarketplaceViewModel,p:RowData){
    if(p.str("seller")==vm.data.str("uid"))return
    val n=p.num("qty")
    fun set(q:Long)=vm.run("cart",fields("id" to p.id,"qty" to q))
    if(n==0L) OutlinedButton({set(1)},Modifier.fillMaxWidth().pressFeedback(),enabled=!vm.busy&&p.num("available")>0,
        border=BorderStroke(1.dp,Leaf),shape=RoundedCornerShape(11.dp),contentPadding=PaddingValues(4.dp),
        colors=ButtonDefaults.outlinedButtonColors(containerColor=Mint)){
        Text(localized(if(p.num("available")>0)"ADD  +" else "Sold out"),fontWeight=FontWeight.ExtraBold)
    } else Row(Modifier.fillMaxWidth().background(Leaf,RoundedCornerShape(11.dp)),verticalAlignment=Alignment.CenterVertically){
        TextButton({set(n-1)},Modifier.weight(1f),enabled=!vm.busy,contentPadding=PaddingValues(0.dp)){Text("−",color=MaterialTheme.colorScheme.onPrimary,fontSize=21.sp)}
        AnimatedContent(n,label="Cart quantity") { count -> Text(count.toString(),color=MaterialTheme.colorScheme.onPrimary,fontWeight=FontWeight.Bold,fontSize=14.sp) }
        TextButton({set(n+1)},Modifier.weight(1f),enabled=!vm.busy&&n<minOf(10000L,p.num("available")),contentPadding=PaddingValues(0.dp)){
            Text(localized("+"),color=if(n<p.num("available"))MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimary.copy(alpha=.5f),fontSize=21.sp)}
    }
}
@Composable internal fun Heart(vm:MarketplaceViewModel,p:RowData){
    val saved=p.yes("saved")
    IconButton({vm.run("wish",fields("id" to p.id,"save" to !saved))},enabled=!vm.busy){
        Icon(if(saved)Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            if(saved)"Remove from saved" else "Save for later",Modifier.size(21.dp).selectedMotion(saved),tint=if(saved)Color(0xffcd3954) else Muted)
    }
}
@Composable internal fun ProduceCard(vm:MarketplaceViewModel,p:RowData,modifier:Modifier,open:(String)->Unit){
    val farm=vm.data.rows("sellers").firstOrNull{it.id==p.str("seller")}
    Surface(onClick={open(p.id)},modifier=modifier.pressFeedback().testTag("lot-"+p.id),shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
        Column(Modifier.padding(9.dp)){
            Box {
                ProduceImage(p.photo(),p.str("name"),110)
                Box(Modifier.align(Alignment.TopEnd).offset(7.dp,(-8).dp)){Heart(vm,p)}
            }
            Text(p.str("name"),fontSize=15.sp,lineHeight=18.sp,fontWeight=FontWeight.Bold,minLines=2,maxLines=2,overflow=TextOverflow.Ellipsis)
            Text(localized((if(p.yes("demo"))"Demo · " else "")+farm?.str("district").orEmpty()),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelMedium,color=Muted)
            Row(verticalAlignment=Alignment.CenterVertically){
                Text(localized(p.rate(p.num("qty")).rupees()),fontWeight=FontWeight.ExtraBold,fontSize=17.sp)
                Small(" / "+p.str("unit"))
            }
            val left=p.num("available")
            Text(localized(when{
                left<1->"Out of stock"
                left<5->localized("Remaining")+" · $left"
                p.num("discount")>0->"Save "+p.num("discount").rupees()
                p.num("bulk_price")>0->"Bulk from "+p.str("bulk_min")+" "+p.str("unit")
                else->"In stock"
            }),color=Leaf,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
            Buy(vm,p)
        }
    }
}
internal fun LazyListScope.shelf(vm:MarketplaceViewModel,title:String,products:List<RowData>,open:(String)->Unit){
    if(products.isEmpty())return
    item(title){
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
            Heading(title)
            LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                items(products.take(12),key={it.id}){ProduceCard(vm,it,Modifier.width(150.dp),open)}
            }
        }
    }
}
internal fun LazyListScope.browse(vm:MarketplaceViewModel,list:List<RowData>,home:Boolean,region:RowData,choose:(String)->Unit,open:(String)->Unit){
    val d=vm.data
    if(list.isEmpty()){
        item{Panel{
            if(vm.page=="Saved"){
                Heading("No matching saved products.")
                Text(localized("Open a product and choose Save for later to find it here."))
                Action("Browse products"){vm.go("Shop")}
            }else AnimatedEmptyState(localized("No matching products. Try a different search or filter."))
        }}
        return
    }
    if(home){
        val cats=list.map{it.str("category")}.distinct().sortedBy{listOf("Vegetables","Fruits","Organic produce","Grains","Pulses","Spices").indexOf(it)}
        val photos=d.obj("categoryPhotos")
        val hero=list.sortedByDescending{it.str("harvested")}.firstOrNull{it.num("bulk_price")>0 && it.num("available")>=it.num("bulk_min")}
        if(hero!=null)item{
            Card(onClick={open(hero.id)},modifier=Modifier.pressFeedback(),colors=CardDefaults.cardColors(containerColor=Color(0xff164c34),contentColor=Color.White),shape=RoundedCornerShape(22.dp)){
                Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        Text(localized("BULK SPECIAL"),color=Color(0xffdaf792),style=MaterialTheme.typography.labelMedium)
                        Text(hero.str("name"),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                        Text(localized(money(hero.num("bulk_price"))+" / "+hero.str("unit")+" from "+hero.str("bulk_min")+" "+hero.str("unit")),style=MaterialTheme.typography.bodyMedium)
                        Text(localized("Shop this lot  →"),color=Color(0xffdaf792),fontWeight=FontWeight.Bold)
                    }
                    Box(Modifier.width(100.dp)){ProduceImage(hero.valuesOf("images").firstOrNull().orEmpty(),hero.str("name"),100)}
                }
            }
        }
        item {
            Heading("Shop by category")
            cats.chunked(3).forEach{row->
                Row(Modifier.padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    row.forEach{cat->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).pressFeedback().clickable{choose(cat)}.padding(5.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            ProduceImage(photos.str(cat).ifEmpty{list.first{it.str("category")==cat}.valuesOf("images").firstOrNull().orEmpty()},cat,72)
                            Text(localized(cat),style=MaterialTheme.typography.labelMedium,minLines=2,textAlign=TextAlign.Center,modifier=Modifier.padding(top=5.dp))
                        }
                    }
                    repeat(3-row.size){Spacer(Modifier.weight(1f))}
                }
            }
        }
        val inStock=list.filter{it.num("available")>0}
        val fresh=inStock.filter{it.str("harvested").isNotEmpty()}.sortedByDescending{it.str("harvested")}
        val local=d.rows("sellers").filter{region.str("district").isNotBlank()&&it.str("district").equals(region.str("district"),true)}.map{it.id}
        shelf(vm,"Nearby farmers",inStock.filter{it.str("seller") in local}.distinctBy{it.str("seller")},open)
        if(local.isEmpty())shelf(vm,"Meet the farmers",inStock.distinctBy{it.str("seller")},open)
        shelf(vm,"Fresh arrivals",fresh.distinctBy{it.str("name")},open)
        shelf(vm,"Popular products",d.valuesOf("popular").mapNotNull{id->inStock.find{it.id==id}},open)
        shelf(vm,"Seasonal produce",fresh.filter{it.str("category") in listOf("Fruits","Vegetables") && it.str("harvested").take(7)==java.text.SimpleDateFormat("yyyy-MM",java.util.Locale.US).format(java.util.Date())}.distinctBy{it.str("name")},open)
        item{Heading("All products")}
    }
    items(list.chunked(2)){row->
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
            row.forEach{ProduceCard(vm,it,Modifier.weight(1f),open)}
            if(row.size==1)Spacer(Modifier.weight(1f))
        }
    }
}
