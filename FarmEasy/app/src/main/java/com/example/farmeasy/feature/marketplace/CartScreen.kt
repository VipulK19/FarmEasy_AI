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

internal fun LazyListScope.basket(vm:MarketplaceViewModel,cart:List<RowData>,selected:RowData?,open:(String)->Unit){
    if(cart.isEmpty()){
        item {Panel{AnimatedEmptyState(localized("Your cart is empty."));Small("Choose fresh produce directly from a farm.");Action("Browse products"){vm.go("Shop")}}}
        return
    }
    val farm=vm.data.rows("sellers").find{it.id==cart.first().str("seller")}?:empty
    val pickup=farm.str("pickup").isNotBlank()
    item{Panel{
        Heading("Subtotal "+money(cart.sumOf{it.rate(it.num("qty"))*it.num("qty")}))
        Small("One seller per order · "+farm.str("name"))
        cart.forEach{p->key(p.id){
            HorizontalDivider()
            val qty=p.num("qty")
            var bulk by remember{mutableStateOf(false)}
            Row(verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.width(54.dp).clickable{open(p.id)}){ProduceImage(p.photo(),p.str("name"),56)}
                Column(Modifier.weight(1f).padding(horizontal=6.dp)){
                    Text(p.str("name"),fontWeight=FontWeight.Bold)
                    Small(p.rate(qty).rupees()+" / "+p.str("unit"))
                    Text((p.rate(qty)*qty).rupees(),fontWeight=FontWeight.Bold)
                }
                Box(Modifier.width(112.dp)){Buy(vm,p)}
            }
            if(!p.yes("listed")||p.num("available")<qty)Text(localized("Unavailable · Reduce quantity or remove"),color=MaterialTheme.colorScheme.error)
            Row(Modifier.horizontalScroll(rememberScrollState())){
                TextButton({bulk=!bulk}){Text(localized("Edit quantity"))}
                TextButton({vm.run("wish",fields("id" to p.id,"save" to !p.yes("saved")))}){Text(localized(if(p.yes("saved"))"Unsave" else "Save"))}
                TextButton({vm.run("cart",fields("id" to p.id,"qty" to 0))}){Text(localized("Remove"))}
            }
            if(bulk){
                var typed by remember(qty){mutableStateOf(qty.toString())}
                Field("Quantity in "+p.str("unit"),typed){if(it.length<=5&&it.all(Char::isDigit))typed=it}
                if(p.num("bulk_price")>0)Small("From "+p.num("bulk_min")+" units · "+p.num("bulk_price").rupees()+" each")
                val n=typed.toLongOrNull()?:0
                Action("Update quantity",!vm.busy&&n in 1..minOf(10000L,p.num("available"))){
                    vm.run("cart",fields("id" to p.id,"qty" to n));bulk=false
                }
            }
        }}
    }}
    item{Panel{
        Heading("How will you receive it?")
        LaunchedEffect(pickup){if(!pickup)vm.pickup=false}
        if(pickup)Choices(listOf("Home delivery","Farm pickup"),if(vm.pickup)"Farm pickup" else "Home delivery"){vm.pickup=it=="Farm pickup";vm.quote=empty}
        if(pickup&&vm.pickup)Text(localized("Free pickup · "+farm.str("pickup")))
        else {
            if(selected!=null){
                Text(selected.address())
                val zone=vm.data.rows("zones").find{it.str("seller")==farm.id&&it.str("pin")==selected.str("pin")}
                Small(if(zone==null)"Delivery unavailable here. Choose another address." else "Delivery fee · "+zone.num("fee").rupees())
            }
            Action(if(selected==null)"Add address" else "Change address"){vm.go("Addresses")}
        }
        var buyerMenu by remember{mutableStateOf(false)}
        Box {
            TextButton({buyerMenu=true}){Text(localized("Buying for · "+vm.buyerType+"  ▾"))}
            DropdownMenu(buyerMenu,{buyerMenu=false}){
                listOf("Household","Retailer","Restaurant","Wholesaler").forEach {kind->
                    DropdownMenuItem(text={Text(localized(kind))},onClick={vm.buyerType=kind;buyerMenu=false})
                }
            }
        }
        Field("Coupon (optional)",vm.coupon){vm.coupon=it}
    }}
    shelf(vm,"You might also like",vm.data.rows("products").filter{it.str("seller")==farm.id&&it.yes("listed")&&it.num("available")>0&&it.num("qty")==0L},open)
}
@Composable internal fun CartAction(vm:MarketplaceViewModel,cart:List<RowData>,selected:RowData?){
    if(cart.isEmpty())return
    val address=!vm.pickup&&(selected==null||vm.data.rows("zones").none{it.str("seller")==cart.first().str("seller")&&it.str("pin")==selected.str("pin")})
    Button({if(address)vm.go("Addresses") else vm.run("quote")},Modifier.fillMaxWidth().padding(12.dp).heightIn(min=52.dp),
        enabled=!vm.busy&&cart.all{it.yes("listed")&&it.num("available")>=it.num("qty")},shape=RoundedCornerShape(14.dp)){
        Text(localized(if(vm.busy)"Updating…" else if(address)"Choose delivery address" else "Review bill & payment  →"),fontWeight=FontWeight.Bold)
    }
}
@Composable private fun Charge(label:String,amount:Long){
    Row(Modifier.fillMaxWidth()){Text(localized(label),Modifier.weight(1f));Text(money(amount),fontWeight=FontWeight.SemiBold)}
}
internal fun LazyListScope.checkout(vm:MarketplaceViewModel){
    val q=vm.quote
    if(q.isEmpty()){item{Action("Review cart"){vm.go("Cart")}};return}
    item {Panel{
        BadgeText(if(q.yes("pickup"))"Farm pickup" else "Deliver to")
        Text(if(q.yes("pickup"))q.obj("address").str("line") else q.obj("address").address())
        TextButton({vm.go("Cart")}){Text(localized("Change delivery or items"))}
    }}
    item {Panel{
        Heading("Bill summary")
        Small(vm.data.rows("sellers").find{it.id==q.str("seller")}?.str("name").orEmpty())
        q["items"]?.let{items->
            (items as? kotlinx.serialization.json.JsonArray)?.forEach{line->
                val parts=line as kotlinx.serialization.json.JsonArray
                fun at(i:Int)=(parts[i] as kotlinx.serialization.json.JsonPrimitive).content
                Row(verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.width(52.dp)){ProduceImage(vm.data.rows("products").find{it.id==at(0)}?.photo().orEmpty(),at(1),50)}
                    Spacer(Modifier.width(8.dp))
                    Charge(at(1)+" × "+at(4)+" "+at(2),at(3).toLong()*at(4).toLong())
                }
            }
        }
        HorizontalDivider()
        if(q.num("coupon")>0)Charge("Subtotal",q.num("subtotal"))
        Charge("Delivery",q.num("fee"))
        Charge("Platform fee",q.num("platform_fee"))
        if(q.num("coupon")>0)Charge("Coupon",-q.num("coupon"))
        HorizontalDivider()
        Heading("Total "+money(q.num("total")))
    }}
}
@Composable internal fun PaymentAction(vm:MarketplaceViewModel){
    val q=vm.quote
    if(q.isEmpty())return
    val methods=listOfNotNull(if(vm.data.yes("online"))"Razorpay" else null,if(q.yes("cod"))"Cash" else null)
    var method by remember(q){mutableStateOf(methods.firstOrNull().orEmpty())}
    Column(Modifier.padding(14.dp)){
        if(methods.isEmpty()){Text(localized("No payment method available. Change delivery."));return@Column}
        Text(localized("Payment method"),fontWeight=FontWeight.Bold)
        Choices(methods,method){method=it}
        Small(if(method=="Cash")"Test order · No cash changes hands" else "Razorpay Test Mode · No real money")
        Spacer(Modifier.height(8.dp))
        Button({vm.run("place",fields("method" to if(method=="Cash")"cod" else "online"))},Modifier.fillMaxWidth().heightIn(min=52.dp).pressFeedback(),enabled=!vm.busy,shape=RoundedCornerShape(14.dp)){
            Text(localized(if(vm.busy)"Confirming…" else (if(method=="Cash")"Place cash order" else "Pay with Razorpay")+" · "+money(q.num("total"))))
        }
    }
}

@Composable private fun Timeline(o:RowData){
    HorizontalDivider()
    Heading("Order timeline")
    o.rows("tracking").asReversed().forEachIndexed { index,t->
        Row(verticalAlignment=Alignment.CenterVertically){
            Icon(Icons.Default.CheckCircle,null,tint=if(index==0)Leaf else Muted,modifier=Modifier.size(20.dp))
            Column(Modifier.padding(start=12.dp)){
                Text(localized(t.str("status").replace('_',' ').uppercase()),fontWeight=FontWeight.SemiBold)
                Small(orderTime(t.str("at"))+"  "+t.str("note"))
            }
        }
    }
}

private fun orderTime(value:String)=runCatching{
    val utc=java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss",java.util.Locale.US)
    utc.timeZone=java.util.TimeZone.getTimeZone("UTC")
    java.text.SimpleDateFormat("dd MMM · h:mm a",java.util.Locale.getDefault()).format(utc.parse(value.take(19))!!)
}.getOrDefault(value.take(16))

internal fun LazyListScope.purchases(vm:MarketplaceViewModel,orders:List<RowData>,manage:Boolean) {
    if(orders.isEmpty()) item{Panel{
        Icon(Icons.Default.ShoppingBag,null,tint=Leaf,modifier=Modifier.size(36.dp))
        Heading("No orders yet.")
        Small("New orders will appear here when a customer checks out. You can accept, pack and track them from this screen.")
        Action("Back to dashboard"){vm.go(if(vm.page=="Manage orders")"Admin" else "Seller")}
    }}
    items(orders,key={"order"+it.id}){o->
        val status=o.str("status")
        val id=fields("id" to o.id)
        var note by remember(o.id,status){mutableStateOf("")}
        Panel {
            if(o.yes("demo")) Small("DEMO ORDER",Leaf)
            Text(localized((if(o.yes("pickup"))"Farm pickup" else "Home delivery")+" • "+o.str("buyer_type")))
            BadgeText(status.replace('_',' ').uppercase()+" • "+money(o.num("total")))
            var reference by remember{mutableStateOf(false)}
            Small("Order #"+o.id.take(8)+" · "+o.str("created").take(10))
            if(!manage){
                Timeline(o)
                HorizontalDivider()
            }
            Text(vm.data.rows("sellers").find{it.id==o.str("seller")}?.str("name").orEmpty())
            if(o.obj("address").isNotEmpty()) Text(if(o.yes("pickup"))o.obj("address").str("line") else o.obj("address").address())
            if(manage){
                Text(localized("Platform fee "+money(o.num("platform_fee"))))
                if(o.str("paid").isNotEmpty() && status=="delivered")Text(localized("Farmer proceeds "+money(o.num("total")-o.num("platform_fee"))))
                if(o.str("settlement").isNotEmpty()) Text(localized(o.str("settlement")+" "+o.str("transfer")))
                if(!o.yes("demo") && o.str("method")=="online" && status=="delivered" && vm.data.yes("admin") && vm.data.yes("route"))
                    Action("Check or initiate test Route transfer"){vm.run("route",id)}
            }
            o.rows("lines").forEach{l->
                Text(localized(l.str("name")+" / "+l.str("unit")+" × "+l.str("qty")+" • "+money(l.num("qty")*l.num("price"))))
                if(!manage && status=="delivered") key(l.str("product")){
                    var rating by remember{mutableStateOf(false)}
                    TextButton({rating=!rating}){Text(localized(if(rating)"Close review" else "Rate this product"))}
                    if(rating){
                    var stars by remember{mutableStateOf("5")}
                    var review by remember{mutableStateOf("")}
                    Choices(listOf("1","2","3","4","5"),stars){stars=it}
                    Field("Verified review • $stars stars",review){review=it}
                    Action("Publish review",review.isNotBlank()){vm.run("review",fields("id" to o.id,"product" to l.str("product"),"stars" to stars,"body" to review))}
                }
            }
            }
            Small("Delivery "+money(o.num("shipping"))+ (if(o.num("coupon")>0)" · Coupon −"+money(o.num("coupon")) else "")+" · "+o.str("method"))
            TextButton({reference=!reference}){Text(localized(if(reference)"Hide reference" else "Full order reference"))}
            if(reference)androidx.compose.foundation.text.selection.SelectionContainer{Text(o.id)}
            if(manage){
                Timeline(o)
            }
            o.rows("payments").forEach { p->
                val receipt = "Test transaction • "+p.str("status")
                if (o.showsVerifiedReceipt(p)) {
                    AnimatedSuccessState(localized(receipt))
                } else Heading(receipt)
                Text(localized(p.id+" • "+money(p.num("amount"))+" • "+p.str("at").take(10)))
                if(p.str("refund").isNotBlank()){
                    Text(localized("Refund "+p.str("refund")+" "+p.str("refund_id")))
                    if(manage && p.str("refund")!="processed"){
                        val cash=o.str("method")=="cod"
                        if(cash)Field("Admin • cash repayment reference",note){note=it}
                        if(!cash||vm.data.yes("admin"))Action(if(cash)"Record cash repaid" else "Process or check full refund"){
                            vm.run("refund",fields("id" to o.id,"payment" to p.id,"note" to note))
                        }
                    }
                }
            }
            if(o.str("method")=="online" && (!manage||vm.data.yes("admin"))) {
                if(status=="pending"&&!manage)Action("Resume test payment"){vm.run("pay",id)}
                Action("Check payment status"){vm.run("sync",id)}
            }
            if(!manage && status in listOf("expired","cancelled","failed") && o.str("paid").isBlank())
                Action("Retry with current prices"){vm.run("retry",id,"Cart")}
            val actions=if(manage)when(status){
                "confirmed" -> listOf("accepted","cancelled")
                "accepted" -> listOf("packed","cancelled")
                "packed" -> listOf(if(o.yes("pickup"))"ready" else "shipped","cancelled")
                "ready" -> listOf("delivered","cancelled")
                "shipped" -> listOf("delivered")
                "return_requested" -> listOf("return_approved","delivered")
                "return_approved" -> listOf("returned")
                else -> emptyList()
            }else when(status){
                "pending","confirmed","accepted","packed","ready" -> listOf("cancelled")
                "delivered" -> listOf("return_requested")
                else -> emptyList()
            }
            if(actions.isNotEmpty()){
                Field(when {
                    manage && status=="packed" && !o.yes("pickup") -> "Carrier and tracking number"
                    manage && status=="return_requested" -> "Return instructions or rejection reason"
                    !manage && status=="delivered" -> "Return reason"
                    else -> "Note (optional)"
                },note){note=it}
                actions.forEach{target->
                    val label=when(target){
                        "accepted" -> "Accept order"
                        "ready" -> "Ready for pickup"
                        "cancelled" -> "Cancel order"
                        "return_requested" -> "Request full return"
                        "return_approved" -> "Approve return"
                        "returned" -> "Received return • restock and queue refund"
                        "delivered" -> if(status=="return_requested") "Reject return" else if(o.str("method")=="cod") "Confirm delivery and cash received" else "Mark delivered"
                        else -> "Mark $target"
                    }
                    var confirm by remember{mutableStateOf(false)}
                    Action(label,!vm.busy){confirm=true}
                    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(localized(label)+"?")},
                        confirmButton={TextButton({confirm=false;vm.run("transition",fields("id" to o.id,"target" to target,"note" to note))}){Text(localized("Confirm"))}},
                        dismissButton={TextButton({confirm=false}){Text(localized("Go back"))}})
                }
            }
        }
    }
}
