package com.example.farmeasy.feature.marketplace

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

internal fun LazyListScope.basket(vm:MarketplaceViewModel,cart:List<RowData>,selected:RowData?) {
    if(cart.isEmpty()) {
        item { Text("Your cart is empty."); Action("Browse products"){vm.go("Shop")} }
        return
    }
    val farm=vm.data.rows("sellers").firstOrNull{it.id==cart.first().str("seller")} ?: empty
    val canCollect=farm.str("pickup").isNotBlank()
    item { Text("One seller per order. Final prices and delivery are checked at checkout.") }
    items(cart,key={it.id}){p->
        fun change(n:Long){vm.run("cart",fields("id" to p.id,"qty" to n))}
        val qty=p.num("qty")
        Panel {
            ProduceImage(p.valuesOf("images").firstOrNull().orEmpty(),p.str("name"),80)
            Heading(p.str("name")+" × "+qty+" "+p.str("unit")+"   "+money(p.rate(qty)*qty))
            Text(money(p.rate(qty))+" / "+p.str("unit")+if(p.yes("demo"))" • Demo" else "")
            if(p.num("bulk_price")>0)Text("From "+p.str("bulk_min")+" units • "+money(p.num("bulk_price"))+" each")
            var typed by remember(qty){mutableStateOf(qty.toString())}
            Field("Quantity in "+p.str("unit"),typed){if(it.length<=5 && it.all(Char::isDigit))typed=it}
            val n=typed.toLongOrNull()?:0
            if(n!=qty)Action("Update quantity",n in 1..minOf(10000L,p.num("available"))){change(n)}
            if(!p.yes("listed")||qty>p.num("available")) Text("Unavailable • Reduce quantity or remove")
            Row {
                Action("−",qty>1){change(qty-1)}
                Action("+",qty<p.num("available")&&qty<10000){change(qty+1)}
                TextButton({change(0)}){Text("Remove")}
            }
        }
    }
    item {
        Panel {
            Heading("Subtotal "+money(cart.sumOf{it.rate(it.num("qty"))*it.num("qty")}))
            Heading(farm.str("name"))
            Choices(listOf("Household","Retailer","Restaurant","Wholesaler"),vm.buyerType){vm.buyerType=it;vm.quote=empty}
            LaunchedEffect(canCollect){if(!canCollect)vm.pickup=false}
            Choices(if(canCollect)listOf("Home delivery","Farm pickup") else listOf("Home delivery"),
                if(vm.pickup)"Farm pickup" else "Home delivery"){vm.pickup=it=="Farm pickup";vm.quote=empty}
            if(vm.pickup && canCollect)Text(farm.str("pickup")+" • Free pickup")
            else {
                selected?.let { Text(it.address()) }
                Action(if(selected==null)"Add address" else "Change address"){vm.go("Addresses")}
            }
            Field("Coupon (optional)",vm.coupon){vm.coupon=it;vm.quote=empty}
            Action("Check price and delivery",((selected!=null&&!vm.pickup)||(vm.pickup&&canCollect))&&!vm.busy){vm.run("quote")}
            val q=vm.quote
            if(q.isNotEmpty()){
                Text("Platform fee "+money(q.num("platform_fee")))
                Text("Delivery "+money(q.num("fee"))+" • Coupon −"+money(q.num("coupon")))
                Heading("Total "+money(q.num("total")))
                if(vm.data.yes("online")) Button({vm.run("place",fields("method" to "online"))},enabled=!vm.busy){Text("Pay with Razorpay • Test")}
                else Text("Online payments await merchant test setup.")
                if(q.yes("cod"))Action("Place COD test order",!vm.busy){vm.run("place",fields("method" to "cod"))}
                else Text("Cash on delivery unavailable for this PIN.")
            }
        }
    }
}

internal fun LazyListScope.purchases(vm:MarketplaceViewModel,orders:List<RowData>,manage:Boolean) {
    if(orders.isEmpty()) item{Text("No orders yet.")}
    items(orders,key={"order"+it.id}){o->
        val status=o.str("status")
        val id=fields("id" to o.id)
        var note by remember(o.id,status){mutableStateOf("")}
        Panel {
            if(o.yes("demo")) Text("DEMO • Test order only")
            Text((if(o.yes("pickup"))"Farm pickup" else "Home delivery")+" • "+o.str("buyer_type"))
            Heading(status.replace('_',' ').uppercase()+" • "+money(o.num("total")))
            Text("Order "+o.id+" • "+o.str("created").take(10))
            Text(vm.data.rows("sellers").find{it.id==o.str("seller")}?.str("name").orEmpty())
            if(o.obj("address").isNotEmpty()) Text(if(o.yes("pickup"))o.obj("address").str("line") else o.obj("address").address())
            if(manage){
                Text("Platform fee "+money(o.num("platform_fee")))
                if(o.str("paid").isNotEmpty() && status=="delivered")Text("Farmer proceeds "+money(o.num("total")-o.num("platform_fee")))
                if(o.str("settlement").isNotEmpty()) Text(o.str("settlement")+" "+o.str("transfer"))
                if(!o.yes("demo") && o.str("method")=="online" && status=="delivered" && vm.data.yes("admin") && vm.data.yes("route"))
                    Action("Check or initiate test Route transfer"){vm.run("route",id)}
            }
            o.rows("lines").forEach{l->
                Text(l.str("name")+" / "+l.str("unit")+" × "+l.str("qty")+" • "+money(l.num("qty")*l.num("price")))
                if(!manage && status=="delivered") key(l.str("product")){
                    var stars by remember{mutableStateOf("5")}
                    var review by remember{mutableStateOf("")}
                    Choices(listOf("1","2","3","4","5"),stars){stars=it}
                    Field("Verified review • $stars stars",review){review=it}
                    Action("Publish review",review.isNotBlank()){vm.run("review",fields("id" to o.id,"product" to l.str("product"),"stars" to stars,"body" to review))}
                }
            }
            Text("Delivery "+money(o.num("shipping"))+" • Coupon −"+money(o.num("coupon"))+" • "+o.str("method"))
            o.rows("tracking").forEach { Text(it.str("at").take(16).replace('T',' ')+" UTC • "+it.str("status").replace('_',' ')+" "+it.str("note")) }
            o.rows("payments").forEach { p->
                Heading("Test transaction • "+p.str("status"))
                Text(p.id+" • "+money(p.num("amount"))+" • "+p.str("at").take(10))
                if(p.str("refund").isNotBlank()){
                    Text("Refund "+p.str("refund")+" "+p.str("refund_id"))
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
                    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(label+"?")},
                        confirmButton={TextButton({confirm=false;vm.run("transition",fields("id" to o.id,"target" to target,"note" to note))}){Text("Confirm")}},
                        dismissButton={TextButton({confirm=false}){Text("Go back")}})
                }
            }
        }
    }
}
