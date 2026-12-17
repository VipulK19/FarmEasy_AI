package com.example.farmeasy.feature.marketplace

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

@Composable internal fun ProduceImage(path:String,label:String,height:Int=108){
    val context=LocalContext.current
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(14.dp)).background(Color.White),contentAlignment=Alignment.Center){
        if(path.isBlank())Text("No photo",color=Color.DarkGray)
        else SubcomposeAsyncImage(
            model=remember(path){ImageRequest.Builder(context).data(imageUrl(path)).crossfade(180).build()},
            contentDescription=label,contentScale=ContentScale.Fit,modifier=Modifier.fillMaxSize().padding(4.dp),
            loading={Box(Modifier.fillMaxSize().background(Color(0xffeef3ea)))},
            error={Box(contentAlignment=Alignment.Center){Text("Photo unavailable",color=Color.DarkGray,style=MaterialTheme.typography.labelSmall)}})
    }
}

@Composable internal fun Buy(vm:MarketplaceViewModel,p:RowData){
    if(p.str("seller")==vm.data.str("uid"))return
    val n=p.num("qty")
    fun set(q:Long)=vm.run("cart",fields("id" to p.id,"qty" to q))
    if(n==0L) OutlinedButton({set(1)},Modifier.fillMaxWidth(),enabled=!vm.busy&&p.num("available")>0,
        shape=RoundedCornerShape(12.dp),contentPadding=PaddingValues(4.dp)){
        Text(if(p.num("available")>0)"＋  ADD" else "Sold out",fontWeight=FontWeight.Bold)
    } else Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer,RoundedCornerShape(12.dp)),
        horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
        IconButton({set(n-1)},enabled=!vm.busy){Text("−",style=MaterialTheme.typography.titleLarge)}
        Text(n.toString(),color=MaterialTheme.colorScheme.onPrimaryContainer,style=MaterialTheme.typography.labelMedium)
        IconButton({set(n+1)},enabled=!vm.busy&&n<minOf(10000L,p.num("available"))){Text("+",style=MaterialTheme.typography.titleLarge)}
    }
}

@Composable private fun ProduceCard(vm:MarketplaceViewModel,p:RowData,modifier:Modifier,open:(String)->Unit){
    val farm=vm.data.rows("sellers").firstOrNull{it.id==p.str("seller")}
    OutlinedCard(onClick={open(p.id)},modifier=modifier,shape=RoundedCornerShape(18.dp)){
        Column(Modifier.padding(9.dp)){
            Box {
                ProduceImage(p.valuesOf("images").firstOrNull().orEmpty(),p.str("name"))
                val discount=p.num("discount")
                if(discount>0)Surface(color=Color(0xff19613d),contentColor=Color.White,shape=RoundedCornerShape(8.dp)){
                    Text("−"+money(discount),Modifier.padding(4.dp),style=MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(p.str("name"),fontWeight=FontWeight.Bold,minLines=2,maxLines=2,overflow=TextOverflow.Ellipsis)
            Text((if(p.yes("demo"))"Demo · " else "")+farm?.str("district").orEmpty(),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(money(p.rate(p.num("qty"))).removeSuffix(".00")+" / "+p.str("unit"),fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
            Buy(vm,p)
        }
    }
}

internal fun LazyListScope.browse(vm:MarketplaceViewModel,list:List<RowData>,home:Boolean,region:RowData,choose:(String)->Unit,open:(String)->Unit){
    val d=vm.data
    if(list.isEmpty()){
        item{Panel{
            if(vm.page=="Saved"){
                Heading("No matching saved products.")
                Text("Open a product and choose Save for later to find it here.")
                Action("Browse products"){vm.go("Shop")}
            }else Text("No matching products. Try a different search or filter.")
        }}
        return
    }
    fun shelf(title:String,products:List<RowData>){
        if(products.isEmpty())return
        item(title){
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                Heading(title)
                LazyRow(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    items(products.take(12),key={it.id}){ProduceCard(vm,it,Modifier.width(165.dp),open)}
                }
            }
        }
    }
    if(home){
        val cats=list.map{it.str("category")}.distinct().sorted()
        val photos=d.obj("categoryPhotos")
        val hero=list.firstOrNull{it.num("bulk_price")>0 && it.num("available")>=it.num("bulk_min")}
        if(hero!=null)item{
            Card(onClick={open(hero.id)},colors=CardDefaults.cardColors(containerColor=Color(0xff164c34),contentColor=Color.White),shape=RoundedCornerShape(22.dp)){
                Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        Text("FARM DIRECT  /  BULK",color=Color(0xffdaf792),style=MaterialTheme.typography.labelMedium)
                        Text(hero.str("name"),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                        Text(money(hero.num("bulk_price"))+" / "+hero.str("unit")+" from "+hero.str("bulk_min")+" "+hero.str("unit"),style=MaterialTheme.typography.bodyMedium)
                        Text("View offer  →",color=Color(0xffdaf792),fontWeight=FontWeight.Bold)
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
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable{choose(cat)},horizontalAlignment=Alignment.CenterHorizontally){
                            ProduceImage(photos.str(cat).ifEmpty{list.first{it.str("category")==cat}.valuesOf("images").firstOrNull().orEmpty()},cat,72)
                            Text(cat,style=MaterialTheme.typography.labelMedium,modifier=Modifier.padding(top=5.dp))
                        }
                    }
                    repeat(3-row.size){Spacer(Modifier.weight(1f))}
                }
            }
        }
        val inStock=list.filter{it.num("available")>0}
        val fresh=inStock.filter{it.str("harvested").isNotEmpty()}.sortedByDescending{it.str("harvested")}
        val local=d.rows("sellers").filter{region.str("district").isNotBlank()&&it.str("district").equals(region.str("district"),true)}.map{it.id}
        shelf("Nearby farmers",inStock.filter{it.str("seller") in local}.distinctBy{it.str("seller")})
        if(local.isEmpty())shelf("Meet the farmers",inStock.distinctBy{it.str("seller")})
        shelf("Fresh arrivals",fresh.distinctBy{it.str("name")})
        shelf("Popular products",d.valuesOf("popular").mapNotNull{id->inStock.find{it.id==id}})
        shelf("Seasonal produce",fresh.filter{it.str("category") in listOf("Fruits","Vegetables") && it.str("harvested").take(7)==java.text.SimpleDateFormat("yyyy-MM",java.util.Locale.US).format(java.util.Date())}.distinctBy{it.str("name")})
        item{Heading("All products")}
    }
    items(list.chunked(2)){row->
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
            row.forEach{ProduceCard(vm,it,Modifier.weight(1f),open)}
            if(row.size==1)Spacer(Modifier.weight(1f))
        }
    }
}
