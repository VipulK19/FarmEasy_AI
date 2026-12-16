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
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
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
internal fun imageUrl(path:String) = BuildConfig.SUPABASE_URL+"/storage/v1/object/public/shop-images/"+path

internal fun catalog(data:RowData, query:String,category:String,sort:String,saved:Boolean,deliver:Boolean):List<RowData> {
    val a=data.rows("addresses").firstOrNull{it.yes("selected")} ?: data.obj("profile")
    val sellers=data.rows("sellers").associateBy{it.id}
    val zones=data.rows("zones").filter{it.str("pin")==a.str("pin")}.map{it.str("seller")}.toSet()
    val products=data.rows("products").filter { p ->
        val seller=p.str("seller")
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
    var query by remember{ mutableStateOf("") }
    var category by remember{ mutableStateOf("All") }
    var sort by remember{ mutableStateOf("Nearby") }
    var deliver by remember{ mutableStateOf(false) }
    var detail by remember{ mutableStateOf("") }
    var photoId by remember{ mutableStateOf("") }
    val context=LocalContext.current
    val photo=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) vm.run("image",fields("id" to photoId),photo=context to uri)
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
    val back={ if(page=="Shop")onNavigateBack() else vm.go("Shop") }
    BackHandler(page!="Shop"){vm.go("Shop")}
    Scaffold(topBar={ TopAppBar(title={Text("FarmEasy store")},navigationIcon={
        IconButton(back){ Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back") }
    },actions={IconButton({vm.run("snapshot")},enabled=!vm.busy){Icon(Icons.Default.Refresh,"Refresh")}}) }){pad->
        Column(Modifier.padding(pad).padding(horizontal=16.dp)) {
            Text("Test store • No real payments or deliveries",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
            val cartTitle="Cart (${cart.sumOf{it.num("qty")}})"
            Choices(listOf("Shop",cartTitle,"Orders","Saved","Addresses","Seller") + if(d.yes("admin"))listOf("Admin") else emptyList(),
                if(page=="Cart")cartTitle else page){vm.go(if(it==cartTitle)"Cart" else it);detail=""}
            if(vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(vm.message.isNotBlank()) Text(vm.message,Modifier.padding(vertical=6.dp),fontWeight=FontWeight.SemiBold)
            if(d.isEmpty() && !vm.busy) Action("Retry"){vm.run("snapshot")}
            if(d.isNotEmpty()) key(page) {
                LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=60.dp)){
                    when(page){
                        "Shop","Saved" -> {
                            item {
                                Field("Search products or sellers",query){query=it}
                                Choices(listOf("All")+d.valuesOf("categories"),category){category=it}
                                Choices(listOf("Nearby","Low price","High price","In stock"),sort){sort=it}
                                TextButton({vm.go("Addresses")}){Text("Delivery • "+region.str("pin").ifBlank{"Select address"}+"  ›")}
                                if(validPin(region.str("pin"))) FilterChip(deliver,{deliver=!deliver},{Text("Delivers to my PIN")})
                            }
                            val list=catalog(d,query,category,sort,page=="Saved",deliver)
                            if(list.isEmpty())item{ Text(if(page=="Saved") "No matching saved products." else "No matching products from approved sellers. Try a different filter or check again later.") }
                            items(list,key={it.id}){p->
                                val seller=d.rows("sellers").first{it.id==p.str("seller")}
                                val zone=d.rows("zones").firstOrNull{it.str("seller")==seller.id && it.str("pin")==region.str("pin")}
                                Panel {
                                    val expanded=detail==p.id
                                    p.valuesOf("images").take(if(expanded)6 else 1).forEach {
                                        AsyncImage(imageUrl(it),p.str("name"),Modifier.fillMaxWidth().height(172.dp),contentScale=ContentScale.Fit)
                                    }
                                    Heading(p.str("name")+" • "+money(p.net())+" / "+p.str("unit"))
                                    if(p.num("discount")>0)Text("List "+money(p.num("price"))+" • Save "+money(p.num("discount")))
                                    Text(seller.str("name")+" • "+seller.str("district")+", "+seller.str("state"))
                                    Text(if(zone!=null)"Delivery "+money(zone.num("fee")) else if(region.str("pin").isBlank())"Choose a delivery address" else "Delivery unavailable for this PIN")
                                    Text(if(p.num("available")>0)"${p.num("available")} in stock" else "Out of stock")
                                    val reviews=p.rows("reviews")
                                    if(reviews.isNotEmpty()) Text("★ %.1f • %d verified reviews".format(reviews.map{it.num("stars")}.average(),reviews.size))
                                    TextButton({detail=if(expanded)"" else p.id}){Text(if(expanded)"Hide details" else "Details and reviews")}
                                    if(expanded){
                                        Text(p.str("description"))
                                        reviews.forEach{Text("★ "+it.str("stars")+"  "+it.str("body"))}
                                    }
                                    if(seller.id!=uid){
                                        Action("Add to cart",!vm.busy && p.num("available")>p.num("qty")){ vm.run("cart",fields("id" to p.id,"qty" to p.num("qty")+1)) }
                                        TextButton({vm.run("wish",fields("id" to p.id,"save" to !p.yes("saved")))}){Text(if(p.yes("saved"))"Remove from saved" else "Save for later")}
                                    }
                                }
                            }
                        }
                        "Addresses" -> addresses(vm)
                        "Cart" -> basket(vm,cart,selected)
                        "Orders" -> purchases(vm,d.rows("orders").filter{it.yes("mine")},false)
                        "Seller","Admin" -> manage(vm,page=="Admin"){photoId=it;photo.launch("image/*")}
                    }
                }
            }
        }
    }
}

private fun LazyListScope.addresses(vm:MarketplaceViewModel){
    item {
        val profile=vm.data.obj("profile")
        var edit by remember { mutableStateOf(empty) }
        val addresses=vm.data.rows("addresses")
        addresses.forEach { a->
            Panel {
                Text(a.address())
                if(a.yes("selected"))Heading("Selected") else Action("Deliver here"){vm.run("select_address",fields("id" to a.id),"Cart")}
                Row {
                    TextButton({edit=a}){Text("Edit")}
                    TextButton({vm.run("delete_address",fields("id" to a.id))}){Text("Remove")}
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
                    vm.run("address",fields("id" to edit.id.ifEmpty{null},*values.map{it.key to it.value.trim()}.toTypedArray()),"Cart")
                }
                if(edit.isNotEmpty())TextButton({edit=empty}){Text("Cancel edit")}
            }
        }
    }
}
