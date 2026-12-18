package com.example.farmeasy.feature.marketplace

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

internal fun LazyListScope.productDetails(vm:MarketplaceViewModel,p:RowData,region:RowData,open:(String)->Unit,farm:(String)->Unit){
    val d=vm.data
    val seller=d.rows("sellers").find{it.id==p.str("seller")}?:empty
    val zone=d.rows("zones").find{it.str("seller")==seller.id&&it.str("pin")==region.str("pin")}
    item{
        Panel {
            val photos=p.valuesOf("images")
            if(photos.size>1)LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                items(photos){path->Box(Modifier.width(245.dp)){ProduceImage(path,p.str("name"),210)}}
            }else ProduceImage(p.photo(),p.str("name"),210)
            BadgeText((if(p.yes("demo"))"Demo · " else "")+p.str("category")+" · "+p.str("grade"))
            Heading(p.str("name"))
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Heading(p.rate(p.num("qty")).rupees())
                    if(p.num("discount")>0)Text(localized(p.num("price").rupees()),textDecoration=TextDecoration.LineThrough,color=Muted)
                    Small("Per "+p.str("unit")+" · "+p.num("available")+" left")
                }
                Box(Modifier.width(122.dp)){Buy(vm,p)}
            }
            if(p.num("bulk_price")>0){
                val minimum=p.num("bulk_min")
                Text(localized("Bulk · "+p.num("bulk_price").rupees()+" each from $minimum "+p.str("unit")),color=Leaf)
                if(p.num("qty")<minimum&&seller.id!=d.str("uid"))Action("Set quantity to $minimum",!vm.busy&&p.num("available")>=minimum){
                    vm.run("cart",fields("id" to p.id,"qty" to minimum))
                }
            }
            HorizontalDivider()
            if(!p.yes("demo"))Text(p.str("description")) else Small("Demo listing · Illustrative image")
            Small(listOf(p.str("farming"),p.str("freshness"),p.str("harvested").let{if(it.isBlank())"" else "Harvested $it"}).filter{it.isNotEmpty()}.joinToString(" · "))
        }
    }
    item {Panel{
        Heading(seller.str("name"))
        Text(seller.str("district")+", "+seller.str("state"))
        if(!seller.yes("demo")&&seller.str("bio").isNotBlank())Small(seller.str("bio"))
        Text(localized(if(zone!=null)"Delivery to "+region.str("pin")+" · "+zone.num("fee").rupees() else if(region.str("pin").isBlank())"Select an address to check delivery" else "Home delivery unavailable for this PIN"))
        if(seller.str("pickup").isNotBlank())Text(localized("Free pickup · "+seller.str("pickup")))
        Action("Explore this farm"){farm(seller.str("name"))}
    }}
    val more=d.rows("products").filter{it.id!=p.id && it.str("seller")==seller.id&&it.yes("listed")&&it.num("available")>0}
    shelf(vm,"From the same farm",more,open)
    item {Panel{
        Heading("Verified reviews")
        if(p.rows("reviews").isEmpty())Small("No reviews yet.")
        p.rows("reviews").forEach{Text("★ "+it.str("stars")+"  "+it.str("body"))}
    }}
}

internal fun LazyListScope.account(vm:MarketplaceViewModel,go:(String)->Unit){
    item{ Panel{
        Heading(vm.data.obj("profile").str("name").ifBlank{"My account"})
        Small("FarmEasy · Test marketplace")
        val pages=listOf("Orders","Saved","Cart","Addresses","Updates","Seller")+
            (if(vm.data.yes("admin"))listOf("Admin") else emptyList())+"Help"
        pages.forEach{page->
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable{go(page)}.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
                Text(localized(when(page){"Seller"->"Sell on FarmEasy";"Saved"->"Saved products";"Help"->"Help and support";else->page}),Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                Icon(Icons.Default.ChevronRight,null,tint=Muted)
            }
        }
        Action("Refresh account",!vm.busy){vm.run("snapshot")}
    }}
}
internal fun LazyListScope.support(vm:MarketplaceViewModel,go:(String)->Unit){
    item {Panel{
        Heading("Contact market support")
        val order=vm.orderId.takeIf{key->vm.data.rows("orders").any{it.id==key&&it.yes("mine")}}
        if(order!=null)BadgeText("Order "+order.take(8))
        var message by remember{mutableStateOf("")}
        Small("Only you and FarmEasy administrators can see your request. Never include passwords or bank details.")
        OutlinedTextField(message,{message=it.take(500)},Modifier.fillMaxWidth(),label={Text(localized("What happened?"))},minLines=2)
        Action("Send request",!vm.busy&&message.trim().length>=5){vm.run("support",fields("id" to order,"body" to message.trim()))}
    }}
    items(vm.data.rows("support"),key={it.id}){ticket->Panel{
        val order=ticket.str("purchase").take(8)
        Small(ticket.str("created").take(10)+if(order.isEmpty())"" else " · Order $order")
        Text(ticket.str("question"))
        if(ticket.str("answer").isNotBlank())Text(ticket.str("answer"))
        else if(vm.data.yes("admin")){
            var reply by remember{mutableStateOf("")}
            Field("Administrator reply",reply){reply=it.take(500)}
            Action("Send reply",!vm.busy&&reply.trim().length>=2){vm.run("respond",fields("id" to ticket.id,"body" to reply.trim()))}
        } else Small("Waiting for a reply")
    }}
    item {Panel{
        Heading("Help with an order")
        Text(localized("Open your order to check payment, cancel eligible items or request a full return within seven days of delivery."))
        Action("Choose order"){go("Orders")}
        HorizontalDivider()
        Heading("Payment still pending?")
        Text(localized("Check payment status in Orders before paying again. Unpaid reservations expire after 15 minutes. This store uses test payments only."))
        HorizontalDivider()
        Heading("Delivery or pickup")
        Text(localized("Each order comes from one farm. Delivery depends on the selected PIN. Pickup is available only when the seller offers it."))
        Action("Manage addresses"){go("Addresses")}
        Action("Refresh updates",!vm.busy){vm.run("snapshot",next="Updates")}
    }}
}

internal fun LazyListScope.orderHistory(vm:MarketplaceViewModel){
    val orders=vm.data.rows("orders").filter{it.yes("mine")}
    val selected=orders.find{it.id==vm.orderId}
    if(selected!=null){
        purchases(vm,listOf(selected),false)
        item{Row{Action("All orders"){vm.go("Orders")};TextButton({vm.go("Help")}){Text(localized("Get help"))}}}
        return
    }
    if(orders.isEmpty())item{Panel{Heading("No orders yet.");Action("Start shopping"){vm.go("Shop")}}}
    items(orders,key={it.id}){o->
        val lines=o.rows("lines")
        val image=vm.data.rows("products").find{it.id==lines.firstOrNull()?.str("product")}?.photo()
        Panel{
            Row(verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.width(62.dp)){ProduceImage(image.orEmpty(),"Order items",62)}
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)){
                    BadgeText(o.str("status").replace('_',' ').uppercase())
                    Text(lines.joinToString(", "){it.str("name")},maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Bold)
                    Small("Order "+o.id.take(8)+" · "+o.str("created").take(10))
                }
                Text(localized(o.num("total").rupees()),fontWeight=FontWeight.Bold)
            }
            Row{
                Action("Track & view"){vm.orderId=o.id}
                if(o.str("status")=="pending")TextButton({vm.orderId=o.id}){Text(localized("Payment"))}
            }
        }
    }
}
