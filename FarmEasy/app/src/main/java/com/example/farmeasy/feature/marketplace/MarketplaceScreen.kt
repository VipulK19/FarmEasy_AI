package com.example.farmeasy.feature.marketplace

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.farmeasy.BuildConfig
import com.example.farmeasy.MainActivity


@Composable internal fun Panel(content:@Composable ColumnScope.()->Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}
@Composable internal fun Heading(text:String) = Text(text,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
@Composable internal fun Field(label:String,value:String,change:(String)->Unit) {
    OutlinedTextField(value,change,label={ Text(label) },modifier=Modifier.fillMaxWidth(),singleLine=true)
}
@Composable internal fun Action(label:String,enabled:Boolean=true,action:()->Unit) {
    FilledTonalButton(action,enabled=enabled) { Text(label) }
}
@Composable internal fun Choices(list:List<String>,current:String,change:(String)->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        list.forEach { FilterChip(current==it,{change(it)},{Text(it)}) }
    }
}
internal fun RowData.address() = listOf("recipient","phone","line","district","state","pin").joinToString(", "){ str(it) }
internal fun imageUrl(path:String) = if(path.startsWith("https://upload.wikimedia.org/wikipedia/commons/"))path.substringBefore('#') else BuildConfig.SUPABASE_URL+"/storage/v1/object/public/shop-images/"+path.substringBefore('#')

internal fun catalog(data:RowData, query:String,category:String,sort:String,saved:Boolean,deliver:Boolean,grade:String="Any grade",district:String="All districts",max:Long?=null,onlyPickup:Boolean=false):List<RowData> {
    val a=data.rows("addresses").firstOrNull{it.yes("selected")} ?: data.obj("profile")
    val sellers=data.rows("sellers").associateBy{it.id}
    val zones=data.rows("zones").filter{it.str("pin")==a.str("pin")}.map{it.str("seller")}.toSet()
    val products=data.rows("products").filter { p ->
        val seller=p.str("seller")
        (grade=="Any grade"||grade==p.str("grade")) &&
        (district=="All districts"||district==sellers[seller]?.str("district")) &&
        (max==null||p.net()<=max) && (!onlyPickup||!sellers[seller]?.str("pickup").isNullOrEmpty()) &&
        p.yes("listed") && (!saved || p.yes("saved")) && (!deliver || seller in zones) &&
        (category=="All" || category==p.str("category")) &&
        (p.str("name")+" "+p.str("description")+" "+p.str("category")+" "+sellers[seller]?.str("name")).contains(query.trim(),true)
    }
    return when(sort) {
        "Low price" -> products.sortedBy{it.net()}
        "High price" -> products.sortedByDescending{it.net()}
        "In stock" -> products.filter{it.num("available")>0}
        else -> products.sortedBy {
            val seller=sellers[it.str("seller")] ?: empty
            (if(seller.id in zones) 0 else 4) + when {
                seller.str("state")!=a.str("state") -> 2
                seller.str("district")==a.str("district") -> 0
                else -> 1
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun MarketplaceScreen(vm:MarketplaceViewModel,onNavigateBack:()->Unit) {
    val activity=generateSequence(LocalContext.current) { (it as? android.content.ContextWrapper)?.baseContext }
        .filterIsInstance<MainActivity>().firstOrNull()
    val d=vm.data
    val page=vm.page
    val uid=d.str("uid")
    val products=d.rows("products")
    val cart=products.filter{it.num("qty")>0}
    val selected=d.rows("addresses").firstOrNull{it.yes("selected")}
    val region=selected ?: d.obj("profile")
    var addressReturn by remember{mutableStateOf("Shop")}
    var query by remember{ mutableStateOf("") }
    var category by remember{ mutableStateOf("All") }
    var sort by remember{ mutableStateOf("Nearby") }
    var deliver by remember{ mutableStateOf(false) }
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm,lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED){vm.watchOrders()}
    }
    var filters by remember { mutableStateOf(false) }
    var grade by remember { mutableStateOf("Any grade") }
    var district by remember { mutableStateOf("All districts") }
    var maximum by remember { mutableStateOf("") }
    var onlyPickup by remember { mutableStateOf(false) }
    var detail by remember{ mutableStateOf("") }
    var photoId by remember{ mutableStateOf("") }
    val context=LocalContext.current
    val photo=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) vm.run(if(photoId=="supplier-proof")"proof" else "image",fields("id" to photoId),photo=context to uri)
    }
    val result=activity?.paymentResult
    LaunchedEffect(result,vm.busy) {
        if(activity!=null && result!=null && !vm.busy) {
            activity.paymentResult=null
            vm.run(if(result.second==null)"abort" else "verify",fields("id" to result.first,
                "payment" to result.second,"signature" to result.third),"Orders")
        }
    }
    LaunchedEffect(vm.launchPayment) {
        val pay=vm.launchPayment
        if(pay.isNotEmpty()){
            vm.launchPayment=empty
            try { checkNotNull(activity).pay(pay.id,pay.str("key"),pay.str("gateway"),pay.num("total")) }
            catch(_:Exception){ vm.message="Checkout could not open. Retry from Orders." }
        }
    }
    LaunchedEffect(page){if(page=="Cart")addressReturn="Cart"}
    val back={ if(page=="Addresses")vm.go(addressReturn) else if(detail!="")detail="" else if(page=="Shop")onNavigateBack() else vm.go("Shop") }
    BackHandler(page!="Shop"||detail!=""){back()}
    val cartTitle="Cart (${cart.sumOf{it.num("qty")}})"
    var menu by remember{mutableStateOf(false)}
    Scaffold(topBar={ TopAppBar(title={Column(Modifier.clickable(enabled=page!="Addresses"){addressReturn=if(page=="Cart")"Cart" else "Shop";detail="";vm.go("Addresses")}){ Text(if(page=="Shop")"Farm direct" else page,style=MaterialTheme.typography.titleMedium);Text(listOf(region.str("district"),region.str("pin")).filter{it.isNotBlank()}.joinToString(" · ").ifBlank{"Choose delivery address"}+" ▾",style=MaterialTheme.typography.labelMedium,maxLines=1)}},navigationIcon={
        IconButton(back){ Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back") }
    },actions={if(d.yes("admin"))TextButton({detail="";vm.go("Admin")}){Text("Admin")};IconButton({vm.run("snapshot")},enabled=!vm.busy){Icon(Icons.Default.Refresh,"Refresh")}}) },bottomBar={
        Column(Modifier.navigationBarsPadding().padding(horizontal=12.dp)){
            androidx.compose.animation.AnimatedVisibility(cart.isNotEmpty() && page in listOf("Shop","Saved")){
                Button({detail="";vm.go("Cart")},Modifier.fillMaxWidth()){
                    Text(cartTitle+"   ·   "+money(cart.sumOf{it.rate(it.num("qty"))*it.num("qty")}));Spacer(Modifier.weight(1f));Text("View cart →")
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                listOf("Shop","Orders","Saved","More").forEach{label->
                    TextButton({ if(label=="More")menu=true else {detail="";vm.go(label)} }){Text(label,fontWeight=if(label==page)FontWeight.Bold else FontWeight.Normal)}
                }
                DropdownMenu(menu,{menu=false}){
                    listOf("Seller","Updates","Addresses","Cart").forEach{label->DropdownMenuItem(text={Text(label)},onClick={menu=false;addressReturn="Shop";detail="";vm.go(label)})}
                }
            }
        }
    }){pad->
        Column(Modifier.padding(pad).padding(horizontal=16.dp)) {
            Text("Demo store · Test payments only",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
            if(d.isEmpty()&&vm.busy)repeat(3){Surface(Modifier.fillMaxWidth().height(116.dp).padding(vertical=6.dp),shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceVariant){}}
            if(vm.liveUpdate.isNotBlank()) TextButton({vm.go("Updates")}){ Text(vm.liveUpdate) }
            if(vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(vm.message.isNotBlank()) Text(vm.message,Modifier.padding(vertical=6.dp),fontWeight=FontWeight.SemiBold)
            if(d.isEmpty() && !vm.busy) Action("Retry"){vm.run("snapshot")}
            if(d.isNotEmpty()) key(page,detail) {
                LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=60.dp)){
                    when(page){
                        "Shop","Saved" -> {
                            if(detail.isEmpty()){
                            item {
                                OutlinedTextField(query,{query=it},label={Text("Search products or sellers")},leadingIcon={Icon(Icons.Default.Search,null)},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp),singleLine=true)
                                if(category!="All"||filters)Choices(listOf("All")+d.valuesOf("categories"),category){category=it}
                                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                                    TextButton({filters=!filters}){Text(if(filters)"Hide filters" else "Filters & sort")}
                                    if(query.isNotEmpty())TextButton({query=""}){Text("Clear search")}
                                }
                                if(filters){
                                    Choices(listOf("Nearby","Low price","High price","In stock"),sort){sort=it}
                                    Choices(listOf("Any grade","Premium","Grade A","Grade B","Standard"),grade){grade=it}
                                    Choices(listOf("All districts")+d.rows("sellers").map{it.str("district")}.distinct().sorted(),district){district=it}
                                    Field("Maximum ₹ per unit",maximum){if(it.isBlank()||paise(it)!=null)maximum=it}
                                    FilterChip(onlyPickup,{onlyPickup=!onlyPickup},{Text("Farm pickup available")})
                                    if(validPin(region.str("pin")))FilterChip(deliver,{deliver=!deliver},{Text("Delivers to my PIN")})
                                    TextButton({deliver=false;onlyPickup=false;maximum="";grade="Any grade";district="All districts";sort="Nearby";category="All";query=""}){Text("Clear filters")}
                                }
                            }
                            val list=catalog(d,query,category,sort,page=="Saved",deliver && validPin(region.str("pin")),grade,district,paise(maximum),onlyPickup)
                            browse(vm,list,page=="Shop"&&query.isBlank()&&category=="All"&&!filters&&!deliver&&!onlyPickup&&maximum.isEmpty()&&grade=="Any grade"&&district=="All districts"&&sort=="Nearby",region,{category=it},{detail=it})
                            }else items(products.filter{it.id==detail},key={it.id}){p->
                                val seller=d.rows("sellers").first{it.id==p.str("seller")}
                                val zone=d.rows("zones").firstOrNull{it.str("seller")==seller.id && it.str("pin")==region.str("pin")}
                                Panel {
                                    p.valuesOf("images").take(6).forEach {
                                        ProduceImage(it,p.str("name"),210)
                                    }
                                    if(p.yes("demo")) Text("DEMO • Sample listing",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                                    Heading(p.str("name")+" • "+money(p.net())+" / "+p.str("unit"))
                                    if(p.num("discount")>0)Text("List "+money(p.num("price"))+" • Save "+money(p.num("discount")))
                                    if(p.num("bulk_price")>0)Text("Bulk • "+money(p.num("bulk_price"))+" each from "+p.str("bulk_min")+" "+p.str("unit"))
                                    if(p.str("harvested").isNotEmpty())Text(p.str("grade")+" • Harvested "+p.str("harvested"))
                                    Text(seller.str("name")+" • "+seller.str("district")+", "+seller.str("state"))
                                    if(seller.str("pickup").isNotBlank())Text("Free farm pickup")
                                    Text(if(zone!=null)"Delivery "+money(zone.num("fee")) else if(region.str("pin").isBlank())"Choose a delivery address" else "Delivery unavailable for this PIN")
                                    Text(if(p.num("available")>0)"${p.num("available")} in stock" else "Out of stock")
                                    val reviews=p.rows("reviews")
                                    if(reviews.isNotEmpty()) Text("★ %.1f • %d verified reviews".format(reviews.map{it.num("stars")}.average(),reviews.size))
                                    Heading("Details and reviews")
                                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                                        Text(p.str("description"))
                                        Text(listOf(p.str("farming"),p.str("freshness")).filter{it.isNotBlank()}.joinToString(" • "))
                                        Heading(if(seller.yes("demo"))"Demonstration farmer" else "Approved farmer")
                                        Text(seller.str("bio"))
                                        if(seller.str("pickup").isNotBlank())Text("Collect at "+seller.str("pickup"))
                                        TextButton({query=seller.str("name");category="All";detail=""}){Text("View this farm’s produce")}
                                        reviews.forEach{Text("★ "+it.str("stars")+"  "+it.str("body"))}
                                    }
                                    if(seller.id!=uid){
                                        Buy(vm,p)
                                        if(p.num("bulk_price")>0 && p.num("qty")<p.num("bulk_min")) Action("Set cart to "+p.str("bulk_min")+" "+p.str("unit"),!vm.busy && p.num("available")>=p.num("bulk_min")){vm.run("cart",fields("id" to p.id,"qty" to p.num("bulk_min")))}
                                        TextButton({vm.run("wish",fields("id" to p.id,"save" to !p.yes("saved")))}){Text(if(p.yes("saved"))"Remove from saved" else "Save for later")}
                                    }
                                }
                            }
                        }
                        "Updates" -> {
                            if(d.rows("notices").isEmpty())item{Text("Order updates will appear here.")}
                            items(d.rows("notices")){n->Panel {
                                Heading(n.str("status").replace('_',' '))
                                if(n.str("purchase").isEmpty())Action("View application"){vm.go(if(n.str("status").contains("requested"))"Admin" else "Seller")} else Column{
                                Text("Order "+n.str("purchase").take(8)+" • "+n.str("created").take(16).replace('T',' ')+" UTC")
                                Action("Open orders"){vm.go(if(d.rows("orders").any{it.id==n.str("purchase")&&it.yes("mine")})"Orders" else if(d.yes("admin"))"Admin" else "Seller")}
                                }
                            }}
                        }
                        "Addresses" -> addresses(vm,addressReturn)
                        "Cart" -> basket(vm,cart,selected)
                        "Orders" -> purchases(vm,d.rows("orders").filter{it.yes("mine")},false)
                        "Seller","Admin" -> manage(vm,page=="Admin"){photoId=it;photo.launch("image/*")}
                    }
                }
            }
        }
    }
}

private fun LazyListScope.addresses(vm:MarketplaceViewModel,returnTo:String){
    item {
        val profile=vm.data.obj("profile")
        var edit by remember { mutableStateOf(empty) }
        val addresses=vm.data.rows("addresses")
        Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        addresses.forEach { a->
            Panel {
                Text(a.address())
                if(a.yes("selected"))Heading("Selected") else Action("Deliver here"){vm.run("select_address",fields("id" to a.id),returnTo)}
                Row {
                    TextButton({edit=a}){Text("Edit")}
                    TextButton({vm.run("delete_address",fields("id" to a.id))}){Text("Remove")}
                }
            }
        }
        }
        key(edit){
            Panel{
                Heading(if(edit.isEmpty())"New delivery address" else "Edit address")
                val keys=listOf("recipient","phone","line","district","state","pin")
                val values=remember{mutableStateMapOf<String,String>().apply{keys.forEach{k->put(k,if(edit.isEmpty())profile.str(if(k=="recipient")"name" else k) else edit.str(k))}}}
                keys.zip(listOf("Recipient","Mobile number","Village, street and landmark","District","State","6-digit PIN")).forEach{(k,label)->
                    Field(label,values.getValue(k)){values[k]=it}
                }
                val valid=validPin(values.getValue("pin"))&&values.getValue("phone").matches(Regex("[6-9][0-9]{9}"))&&keys.all{values.getValue(it).trim().length>=2}&&values.getValue("line").trim().length>=5
                if(!valid)Text("Complete all fields with a 10-digit mobile and a valid PIN.")
                Action("Save and select",valid&&!vm.busy){
                    val same=addresses.firstOrNull{a->keys.all{k->a.str(k).equals(values[k]?.trim(),true)}}
                    if(same!=null)vm.run("select_address",fields("id" to same.id),returnTo)
                    else vm.run("address",fields("id" to edit.id.ifEmpty{null},*values.map{it.key to it.value.trim()}.toTypedArray()),returnTo)
                }
                if(edit.isNotEmpty())TextButton({edit=empty}){Text("Cancel edit")}
            }
        }
    }
}
