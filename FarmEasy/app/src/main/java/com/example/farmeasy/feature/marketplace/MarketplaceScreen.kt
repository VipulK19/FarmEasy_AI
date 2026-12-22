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
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.repeatOnLifecycle
import com.example.farmeasy.BuildConfig
import com.example.farmeasy.MainActivity
@Composable internal fun Panel(content:@Composable ColumnScope.()->Unit) {
    Card(Modifier.fillMaxWidth().animateContentSize(),shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}
@Composable internal fun Heading(text:String) = Text(localized(text),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.ExtraBold)
@Composable internal fun Field(label:String,value:String,change:(String)->Unit) {
    OutlinedTextField(value,change,label={ Text(localized(label)) },modifier=Modifier.fillMaxWidth(),singleLine=true)
}
@Composable internal fun Action(label:String,enabled:Boolean=true,action:()->Unit) {
    FilledTonalButton(action,modifier=Modifier.pressFeedback(),enabled=enabled,shape=RoundedCornerShape(12.dp)) { Text(localized(label)) }
}
@Composable internal fun Choices(list:List<String>,current:String,change:(String)->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        list.forEach { FilterChip(current==it,{change(it)},{Text(localized(it))}) }
    }
}
internal fun RowData.address() = listOf("recipient","phone","line","district","state","pin").joinToString(", "){ str(it) }
internal fun imageUrl(path:String) = if(path.startsWith("https://upload.wikimedia.org/wikipedia/commons/"))path.substringBefore('#') else BuildConfig.SUPABASE_URL.trimEnd('/')+"/storage/v1/object/public/shop-images/"+path.substringBefore('#')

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
        (com.example.farmeasy.ui.matchesTranslation(query, p.str("category")) || (p.str("name")+" "+p.str("description")+" "+p.str("category")+" "+sellers[seller]?.str("name")).contains(query.trim(),true))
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
@Composable fun MarketplaceScreen(vm:MarketplaceViewModel,appBar:@Composable ()->Unit={},onNavigateBack:()->Unit) {
    val activity=generateSequence(LocalContext.current) { (it as? android.content.ContextWrapper)?.baseContext }
        .filterIsInstance<MainActivity>().firstOrNull()
    val d=vm.data
    val page=vm.page
    val uid=d.str("uid")
    val products=d.rows("products")
    val cart=products.filter{it.num("qty")>0}
    val selected=d.rows("addresses").firstOrNull{it.yes("selected")}
    val region=selected ?: d.obj("profile")

    var query by rememberSaveable{ mutableStateOf("") }
    var category by rememberSaveable{ mutableStateOf("All") }
    var sort by rememberSaveable{ mutableStateOf("Nearby") }
    var deliver by rememberSaveable{ mutableStateOf(false) }
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm,lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED){vm.watchOrders()}
    }
    var filters by rememberSaveable { mutableStateOf(false) }
    var grade by rememberSaveable { mutableStateOf("Any grade") }
    var district by rememberSaveable { mutableStateOf("All districts") }
    var maximum by rememberSaveable { mutableStateOf("") }
    var onlyPickup by rememberSaveable { mutableStateOf(false) }
    var detail by rememberSaveable{ mutableStateOf("") }
    var photoId by rememberSaveable{ mutableStateOf("") }
    val context=LocalContext.current
    val photo=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if(uri!=null && photoId.isNotBlank()) vm.run(if(photoId=="supplier-proof")"proof" else "image",fields("id" to photoId),photo=context.applicationContext to uri)
        photoId=""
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
    var type by rememberSaveable {mutableStateOf("All")}
    val browsing=page=="Shop"||page=="Saved"
    val hasFilters=deliver||onlyPickup||maximum.isNotEmpty()||grade!="Any grade"||district!="All districts"||sort!="Nearby"
    val home=page=="Shop" && category=="All" && query.isBlank() && !hasFilters && detail==""
    val categories=products.filter{it.yes("listed")}.map{it.str("category")}.distinct().sorted()
    val count=cart.sumOf{it.num("qty")}
    val focus=LocalFocusManager.current
    fun reset(){category="All";type="All";query="";sort="Nearby";deliver=false;grade="Any grade";district="All districts";maximum="";onlyPickup=false}
    fun go(next:String){
        focus.clearFocus()
        detail=""
        if(next=="Shop"||next=="Saved")reset()
        vm.go(next)
    }
    fun open(id:String){focus.clearFocus();detail=id}
    fun choose(name:String){reset();category=name;focus.clearFocus()}
    fun back(){
        when {
            detail!="" -> detail=""
            page=="Addresses" -> go(vm.addressReturn)
            page=="Manage orders" -> go("Admin")
            page=="Farm orders" -> go("Seller")
            page=="Checkout" -> go("Cart")
            page=="Orders" && vm.orderId!="" -> vm.orderId=""
            page!="Shop" -> go("Shop")
            !home -> reset()
            else -> onNavigateBack()
        }
    }
    BackHandler {back()}
    val selectedProduct=products.find{it.id==detail}
    val address=listOf(region.str("line").substringBefore(","),region.str("district"),region.str("pin")).filter{it.isNotBlank()}.joinToString(" · ").ifBlank{"Choose delivery address"}
    val title=when{
        detail!=""->"Product details"
        page=="Orders"&&vm.orderId!=""->"Order details"
        page=="Shop"->if(category=="All")"FarmEasy Market" else category
        page=="Seller"->"Seller centre"
        page=="Admin"->"Manage market"
        page=="Cart"->"Your cart"
        else->page
    }
    val darkShop = MaterialTheme.colorScheme.surface.luminance() < .4f
    MaterialTheme(colorScheme=if(darkShop)MaterialTheme.colorScheme else ShopColors){
        if(filters)ModalBottomSheet(onDismissRequest={filters=false},containerColor=MaterialTheme.colorScheme.surface){
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Heading("Sort and filter")
                Choices(listOf("Nearby","Low price","High price","In stock"),sort){sort=it}
                Choices(listOf("Any grade","Premium","Grade A","Grade B","Standard"),grade){grade=it}
                Choices(listOf("All districts")+d.rows("sellers").map{it.str("district")}.distinct().sorted(),district){district=it}
                Field("Maximum ₹ per unit",maximum){if(it.isBlank()||paise(it)!=null)maximum=it}
                FilterChip(onlyPickup,{onlyPickup=!onlyPickup},{Text(localized("Farm pickup available"))})
                if(validPin(region.str("pin")))FilterChip(deliver,{deliver=!deliver},{Text(localized("Delivers to my PIN"))})
                Row {TextButton({reset()}){Text(localized("Clear all"))};Button({filters=false}){Text(localized("Show results"))}}
            }
        }
        Scaffold(topBar={
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(if(home && darkShop)listOf(Mint,MaterialTheme.colorScheme.surface) else if(home)listOf(Color(0xffffdd77),Color(0xfffff6d9)) else listOf(MaterialTheme.colorScheme.surface,MaterialTheme.colorScheme.surface))).statusBarsPadding()){
                Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                    if(!home)IconButton({back()}){Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back")}
                    Column(Modifier.weight(1f).clickable(enabled=browsing&&detail==""){go("Addresses")}.padding(start=6.dp)){
                        Text(localized(title),fontWeight=FontWeight.ExtraBold,fontSize=if(home)22.sp else 18.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(localized(if(browsing&&detail=="")"$address ▾" else "Test store · No real charges"),fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis,color=Pine)
                    }
                    if(home&&d.yes("admin"))IconButton({go("Admin")}){Icon(Icons.Default.AdminPanelSettings,"Admin")}
                    if(browsing&&detail==""){
                        IconButton({go("Orders")}){Icon(Icons.AutoMirrored.Filled.ReceiptLong,"Orders")}
                        IconButton({go("Account")},Modifier.background(MaterialTheme.colorScheme.surface,CircleShape)){Icon(Icons.Default.Person,"Account")}
                    }else if(selectedProduct!=null)Heart(vm,selectedProduct)
                    else if(page!="Checkout")IconButton({vm.run("snapshot")},enabled=!vm.busy){Icon(Icons.Default.Refresh,"Refresh")}
                }
                if(browsing && detail==""){
                    Row(Modifier.padding(horizontal=12.dp).padding(bottom=6.dp).fillMaxWidth().background(Fog.copy(alpha=.92f),RoundedCornerShape(16.dp)),verticalAlignment=Alignment.CenterVertically){
                        TextField(query,{query=it;type="All"},Modifier.weight(1f),singleLine=true,
                            placeholder={Text(localized("Search products or sellers"),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=14.sp)},
                            leadingIcon={Icon(Icons.Default.Search,null)},
                            colors=TextFieldDefaults.colors(focusedContainerColor=Color.Transparent,unfocusedContainerColor=Color.Transparent,focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
                        if(query.isNotEmpty())IconButton({query=""}){Icon(Icons.Default.Close,"Clear search")}
                        IconButton({focus.clearFocus();filters=true}){Icon(Icons.Default.Tune,"Filters & sort",tint=if(hasFilters)Leaf else Ink)}
                    }
                    if(home){
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=10.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            listOf("All","Vegetables","Fruits","Grains","Pulses","Spices","Organic produce").filter{it=="All"||it in categories}.forEach{cat->
                                TextButton({choose(cat)}){Text(localized(cat),fontWeight=FontWeight.Bold,color=Pine)}
                            }
                        }
                    }
                    if(hasFilters)TextButton({reset()}){Text(localized("Clear filters"))}
                }
                if(vm.busy && d.isNotEmpty()) LoadingOverlay()
            }
        },bottomBar={
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()){
                AnimatedVisibility(cart.isNotEmpty() && (browsing || detail!="")){
                    Button({go("Cart")},Modifier.padding(horizontal=14.dp,vertical=6.dp).fillMaxWidth(),shape=RoundedCornerShape(15.dp)){
                        Box(Modifier.width(36.dp)){ProduceImage(cart.firstOrNull()?.photo().orEmpty(),"Cart preview",36)}
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)){
                            AnimatedContent(count,label="Bag count") { quantity -> Text(localized("Cart ($quantity)"),fontWeight=FontWeight.Bold) }
                            Text(localized(money(cart.sumOf{it.rate(it.num("qty"))*it.num("qty")})),fontSize=12.sp)
                        }
                        Text(localized("View cart  →"),fontWeight=FontWeight.Bold)
                    }
                }
                if(page=="Cart"&&detail=="")CartAction(vm,cart,selected)
                if(page=="Checkout")PaymentAction(vm)
                if(home)appBar()
            }
        }){pad->
            Column(Modifier.padding(pad).fillMaxSize()){
                if(vm.liveUpdate.isNotBlank())TextButton({go("Updates")}){Text(localized(vm.liveUpdate))}
                if(vm.message.isNotBlank()) Box(Modifier.padding(12.dp)) {
                    if(vm.failed) AnimatedErrorState(localized(vm.message))
                    else Text(localized(vm.message),Modifier.revealContent(),fontWeight=FontWeight.SemiBold)
                }
                if(vm.operation in listOf("pay","verify","place","sync")) Text(localized("Confirming…"),Modifier.padding(12.dp).revealContent())
                if(d.isEmpty()){
                    if(vm.busy) FeatureSkeleton(when {
                        detail.isNotBlank() -> Skeleton.Product
                        page=="Cart" -> Skeleton.Cart
                        page=="Checkout" -> Skeleton.Checkout
                        page.endsWith("orders",true) -> Skeleton.Orders
                        page=="Seller"||page=="Admin" -> Skeleton.Seller
                        page=="Account" -> Skeleton.Profile
                        page=="Updates" -> Skeleton.Inbox
                        else -> Skeleton.Market
                    })
                    else Action("Retry"){vm.run("snapshot")}
                }else Box(Modifier.fillMaxSize()) {
                    val quoting = vm.operation=="quote" && page=="Cart"
                    Row(Modifier.fillMaxSize().graphicsLayer { alpha=if(quoting)0f else 1f }){
                    if(browsing&&category!="All"&&detail==""){
                        LazyColumn(Modifier.width(76.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surface)){
                            items(listOf("All")+categories){cat->
                                Column(Modifier.fillMaxWidth().background(if(category==cat)Mint else MaterialTheme.colorScheme.surface).clickable{choose(cat)}.padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally){
                                    if(cat=="All")Icon(Icons.Default.GridView,null)
                                    else ProduceImage(d.obj("categoryPhotos").str(cat).ifBlank{products.find{it.str("category")==cat}?.photo().orEmpty()},cat,50)
                                    Text(localized(cat),fontSize=11.sp,lineHeight=14.sp,textAlign=TextAlign.Center,fontWeight=FontWeight.Bold)
                                }
                            }
                        }
                    }
                    val listState=rememberLazyListState()
                    LaunchedEffect(page,detail,category,type,query,vm.orderId){listState.scrollToItem(0)}
                    val entrance = key(page,detail,category,vm.orderId) { reveal() }
                    LazyColumn(Modifier.weight(1f).fillMaxHeight().graphicsLayer { alpha=entrance.value; translationY=(1f-alpha)*8.dp.toPx() },state=listState,verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(if(category!="All"&&browsing)8.dp else 14.dp)){
                        when{
                            detail!="" -> if(selectedProduct==null)item{Text(localized("Listing unavailable"))} else productDetails(vm,selectedProduct,region,::open){name->go("Shop");query=name}
                            browsing -> {
                                val list=catalog(d,query,category,sort,page=="Saved",deliver && validPin(region.str("pin")),grade,district,paise(maximum),onlyPickup)
                                if(home)item{
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                                        BadgeText("Demo · Test only")
                                        Spacer(Modifier.weight(1f))
                                        TextButton({go("Saved")}){Icon(Icons.Default.FavoriteBorder,null,Modifier.size(18.dp));Text(" "+localized("Saved"))}
                                        IconButton({go("Cart")}){Icon(Icons.Default.ShoppingBag,"Cart")}
                                    }
                                }
                                if(category!="All")item{
                                    Choices(listOf("All")+list.map{it.str("name")}.distinct(),type){type=it}
                                }
                                browse(vm,list.filter{type=="All"||it.str("name")==type},home,region,::choose,::open)
                            }
                            page=="Addresses" -> addresses(vm,vm.addressReturn)
                            page=="Cart" -> basket(vm,cart,selected,::open)
                            page=="Checkout" -> checkout(vm)
                            page=="Orders" -> orderHistory(vm)
                            page=="Account" -> account(vm,::go)
                            page=="Help" -> support(vm,::go)
                            page=="Updates" -> {
                                if(d.rows("notices").isEmpty())item{Text(localized("Order updates will appear here."))}
                                items(d.rows("notices")){n->Panel{
                                    Heading(n.str("status").replace('_',' '))
                                    Small(n.str("created").take(16).replace('T',' ')+" UTC")
                                    Action("View details"){
                                        val id=n.str("purchase")
                                        if(n.str("status").startsWith("Support"))go("Help")
                                        else if(id.isNotEmpty() && d.rows("orders").any{it.id==id&&it.yes("mine")}){go("Orders");vm.orderId=id}
                                        else go(if(d.yes("admin")&&(id.isNotEmpty()||n.str("status").contains("requested")))"Admin" else "Seller")
                                    }
                                }}
                            }
                            page=="Manage orders"&&d.yes("admin") -> purchases(vm,d.rows("orders"),true)
                            page=="Farm orders" -> purchases(vm,d.rows("orders").filter{it.str("seller")==uid},true)
                            page=="Admin"||page=="Seller" -> manage(vm,page=="Admin"){photoId=it;photo.launch(imageOnly())}
                        }
                    }
                    }
                    if(quoting) Surface(Modifier.fillMaxSize().pointerInput(Unit) {
                        awaitPointerEventScope { while(true) awaitPointerEvent().changes.forEach { it.consume() } }
                    }) { FeatureSkeleton(Skeleton.Checkout) }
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
        var form by remember{mutableStateOf(addresses.isEmpty())}
        var remove by remember{mutableStateOf("")}
        if(remove!="")AlertDialog(onDismissRequest={remove=""},title={Text(localized("Remove address?"))},confirmButton={TextButton({vm.run("delete_address",fields("id" to remove));remove=""}){Text(localized("Remove"))}},dismissButton={TextButton({remove=""}){Text(localized("Keep"))}})
        if(!form)Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        Action("Add address"){edit=empty;form=true}
        addresses.forEach { a->
            Panel {
                Heading(a.str("recipient"))
                Text(a.str("line")+", "+a.str("district")+" · "+a.str("pin"))
                Small(a.str("phone")+" · "+a.str("state"))
                if(a.yes("selected"))BadgeText("Selected") else Action("Deliver here"){vm.run("select_address",fields("id" to a.id),returnTo)}
                Row {
                    TextButton({edit=a;form=true}){Text(localized("Edit"))}
                    TextButton({remove=a.id}){Text(localized("Remove"))}
                }
            }
        }
        }
        if(form)key(edit){
            Panel{
                Heading(if(edit.isEmpty())"New delivery address" else "Edit address")
                val keys=listOf("recipient","phone","line","district","state","pin")
                val values=remember{mutableStateMapOf<String,String>().apply{keys.forEach{k->put(k,if(edit.isEmpty())profile.str(if(k=="recipient")"name" else k) else edit.str(k))}}}
                keys.zip(listOf("Recipient","Mobile number","Village, street and landmark","District","State","6-digit PIN")).forEach{(k,label)->
                    Field(label,values.getValue(k)){values[k]=it}
                }
                val valid=validPin(values.getValue("pin"))&&values.getValue("phone").matches(Regex("[6-9][0-9]{9}"))&&keys.all{values.getValue(it).trim().length>=2}&&values.getValue("line").trim().length>=5
                if(!valid)Text(localized("Complete all fields with a 10-digit mobile and a valid PIN."))
                Action("Save and select",valid&&!vm.busy){
                    val same=addresses.firstOrNull{a->keys.all{k->a.str(k).equals(values[k]?.trim(),true)}}
                    if(same!=null)vm.run("select_address",fields("id" to same.id),returnTo)
                    else vm.run("address",fields("id" to edit.id.ifEmpty{null},*values.map{it.key to it.value.trim()}.toTypedArray()),returnTo)
                }
                if(addresses.isNotEmpty())TextButton({edit=empty;form=false}){Text(localized("Cancel"))}
            }
        }
    }
}


internal fun imageOnly() = androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
