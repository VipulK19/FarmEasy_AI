package com.example.farmeasy.feature.marketplace

import androidx.compose.foundation.layout.*
import coil.compose.SubcomposeAsyncImageContent
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

internal fun LazyListScope.manage(vm:MarketplaceViewModel,admin:Boolean,photo:(String)->Unit) {
    val d=vm.data
    val uid=d.str("uid")
    val sellers=d.rows("sellers").filter{admin||it.id==uid}.sortedBy{when{it.str("status")=="pending"->0;it.yes("demo")->2;else->1}}
    val applications=d.rows("applications").associateBy{it.str("applicant")}
    val own=sellers.firstOrNull{it.id==uid}?:empty
    val pending=sellers.filter{it.str("status")=="pending"}
    if(admin)item {
        Heading("Supplier applications · "+pending.size+" pending")
        if(pending.isEmpty())Text("No applications waiting for review.")
        Action("Support inbox · "+d.rows("support").count{it.str("answer").isBlank()}+" open"){vm.go("Help")}
    }
    if(!admin && own.str("status") !in listOf("approved","suspended")){
        item {
            val proof=applications[uid]
            val profile=d.obj("profile")
            val waiting=own.str("status")=="pending" && proof!=null
            Panel{
                Heading(if(waiting)"Awaiting review" else if(own.isEmpty())"Sell with FarmEasy" else "Update application")
                if(own.str("status")=="rejected")Text("Rejected · "+proof?.str("reason"))
                if(waiting)Text(own.str("name")+" · We’ll post the decision in Updates.")
                else {
                    var kind by remember{mutableStateOf(own.str("kind").ifBlank{"Farmer"})}
                    var name by remember{mutableStateOf(own.str("name"))}
                    var district by remember{mutableStateOf(own.str("district").ifBlank{profile.str("district")})}
                    var state by remember{mutableStateOf(own.str("state").ifBlank{profile.str("state")})}
                    var bio by remember{mutableStateOf(own.str("bio"))}
                    Choices(listOf("Farmer","Supplier"),kind){kind=it}
                    Field("Public business name",name){name=it.take(100)}
                    Field("District",district){district=it.take(80)}
                    Field("State",state){state=it.take(80)}
                    Field("What do you grow or supply?",bio){bio=it.take(450)}
                    Text("Upload one photo of farm or business proof for private review. Cover personal ID and bank numbers. Use sample documents in test mode.")
                    Action(if(proof==null)"Upload proof" else "Replace proof",!vm.busy){photo("supplier-proof")}
                    Action(if(own.isEmpty())"Submit for approval" else "Resubmit",!vm.busy&&proof!=null&&listOf(name,state,district).all{it.trim().length>=2}){
                        vm.run("register",fields("name" to name,"district" to district,"state" to state,"bio" to bio,"kind" to kind))
                    }
                }
            }
        }
        return
    }
    if(admin)items(pending,key={it.id}){seller->
        val app=applications[seller.id]
        Panel{
            Heading(seller.str("name"))
            Text(seller.str("kind")+" · "+seller.str("district")+", "+seller.str("state"))
            Text(seller.str("bio"))
            Text("Account "+seller.id)
            if(seller.id==uid)Text("Another administrator must review your application.")
            else key(app?.str("revision")){
                var reason by remember { mutableStateOf("") }
                var reviewed by remember { mutableStateOf(false) }
                val args=fields("id" to seller.id,"revision" to app?.str("revision"))
                if(app!=null){
                    Action("View private document",!vm.busy){vm.run("document",args)}
                    if(vm.documentId==seller.id && vm.documentUrl.isNotBlank()){
                        val context=androidx.compose.ui.platform.LocalContext.current
                        coil.compose.SubcomposeAsyncImage(
                            model=coil.request.ImageRequest.Builder(context).data(vm.documentUrl)
                                .memoryCachePolicy(coil.request.CachePolicy.DISABLED).diskCachePolicy(coil.request.CachePolicy.DISABLED).build(),
                            contentDescription="Application proof",
                            modifier=androidx.compose.ui.Modifier.fillMaxWidth(),
                            loading={CircularProgressIndicator()},error={Text("Reload document to retry.")},
                            success={ val imageScope=this; Column {
                                imageScope.SubcomposeAsyncImageContent()
                                FilterChip(reviewed,{reviewed=!reviewed},{Text("I verified this document")})
                            } })
                    }
                    Action("Approve supplier",reviewed&&!vm.busy){
                        vm.run("approval",fields("id" to seller.id,"revision" to app.str("revision"),"target" to "approved"))
                    }
                }else Text("Missing proof. Request a new submission.")
                Field("Reason if rejecting",reason){reason=it.take(300)}
                Action("Reject application",reason.trim().length>=4&&!vm.busy){
                    vm.run("approval",fields("id" to seller.id,"revision" to app?.str("revision"),"target" to "rejected","reason" to reason.trim()))
                }
            }
        }
    }
    val orders=d.rows("orders").filter{admin || it.str("seller")==uid}
    val payments=orders.flatMap{it.rows("payments")}
    item {
        Panel {
            Action("Fulfillment and transactions · "+orders.size){vm.go(if(admin)"Manage orders" else "Farm orders")}
            Heading("Test sales • ${orders.size} orders")
            Text("Captured less completed refunds "+money(payments.filter{it.str("status")=="captured"}.sumOf{it.num("amount")}))
            Text("Refunded "+money(payments.filter{it.str("status")=="refunded"}.sumOf{it.num("amount")}))
            val earned=orders.filter{it.str("status")=="delivered" && it.str("paid").isNotBlank() && !it.yes("demo")}.sumOf{it.num("total")-it.num("platform_fee")}
            Text("Non-demo delivered proceeds • "+money(earned))
            Text("Test payments only. Platform fee ₹0. No live payouts.")
            if(admin && sellers.any{it.yes("demo") && it.str("status")=="approved"}){
                var retire by remember{mutableStateOf(false)}
                Action("Hide all demo farms"){retire=true}
                if(retire) AlertDialog(onDismissRequest={retire=false},title={Text("Suspend demo accounts and archive their listings?")},confirmButton={TextButton({retire=false;vm.run("retire_demo")}){Text("Hide demos")}},dismissButton={TextButton({retire=false}){Text("Keep")}})
            }
        }
    }
    items(sellers.filter{it.str("status")!="pending"},key={it.id}){seller->
        val id=seller.id
        var expanded by remember{mutableStateOf(!admin)}
        Panel {
            Heading(seller.str("name")+" • "+seller.str("status"))
            Text(seller.str("bio"))
            Text(seller.str("district")+", "+seller.str("state"))
            if(admin){
                Text("Seller ID "+id)
                if(id!=uid && seller.str("status")!="rejected"){
                    val target=if(seller.str("status")=="approved")"suspended" else "approved"
                    Action(if(target=="approved"&&seller.yes("demo"))"Restore demo account" else if(target=="approved")"Approve verified seller" else "Suspend seller"){
                        vm.run("approval",fields("id" to id,"target" to target))
                    }
                }
                TextButton({expanded=!expanded}){Text(if(expanded)"Close" else "Manage store")}
            }
            if(expanded && seller.str("status")=="approved"){
                var tab by remember{mutableStateOf("Listings")}
                Choices(listOf("Listings","Farm","Delivery","Coupons"),tab){tab=it}
                when(tab){
                    "Farm" -> {
                        var bio by remember{mutableStateOf(seller.str("bio"))}
                        var pickup by remember{mutableStateOf(seller.str("pickup"))}
                        var cash by remember{mutableStateOf(seller.yes("pickup_cod"))}
                        Field("Public farm profile",bio){bio=it}
                        Field("Public pickup point and hours • blank to disable",pickup){pickup=it}
                        FilterChip(cash,{cash=!cash},{Text("Accept cash at pickup")})
                        Action("Save farm"){vm.run("farm",fields("seller" to id,"bio" to bio,"pickup" to pickup,"pickup_cod" to cash))}
                    }
                    "Delivery" -> {
                        var pin by remember{mutableStateOf("")}
                        var fee by remember{mutableStateOf("0")}
                        var cod by remember{mutableStateOf(false)}
                        Field("Serviceable PIN",pin){pin=it}
                        Field("Delivery charge ₹",fee){fee=it}
                        FilterChip(cod,{cod=!cod},{Text(if(cod)"COD enabled" else "Enable COD")})
                        Action("Save delivery rule",validPin(pin)&&paise(fee)!=null){
                            vm.run("zone",fields("seller" to id,"pin" to pin,"fee" to paise(fee),"cod" to cod))
                        }
                        d.rows("zones").filter{it.str("seller")==id}.forEach{z->
                            Text(z.str("pin")+" • "+money(z.num("fee"))+if(z.yes("cod"))" • COD" else "")
                            TextButton({vm.run("remove_zone",fields("seller" to id,"pin" to z.str("pin")))}){Text("Remove PIN")}
                        }
                    }
                    "Coupons" -> {
                        var code by remember{mutableStateOf("")}
                        var amount by remember{mutableStateOf("")}
                        Field("Coupon code",code){code=it.uppercase()}
                        Field("Discount ₹",amount){amount=it}
                        Action("Save for 30 days",code.matches(Regex("[A-Z0-9]{3,20}"))&&(paise(amount)?:0)>0){
                            vm.run("coupon",fields("seller" to id,"code" to code,"amount" to paise(amount)))
                        }
                        d.rows("coupons").filter{it.str("seller")==id}.forEach{c->
                            Text(c.str("code")+" • "+money(c.num("amount"))+" until "+c.str("expires").take(10))
                            TextButton({vm.run("remove_coupon",fields("seller" to id,"code" to c.str("code")))}){Text("Remove coupon")}
                        }
                    }
                    else -> {
                        var edit by remember{mutableStateOf<RowData?>(null)}
                        Action("Create product"){edit=empty}
                        edit?.let { p->key(p){
                            val keys=listOf("name","unit","description","price","discount","stock")
                            val values=remember{mutableStateMapOf<String,String>().apply{
                                keys.forEach{k->put(k,if(k in listOf("price","discount"))money(p.num(k)).drop(1) else p.str(k))}
                            }}
                            var category by remember{mutableStateOf(p.str("category"))}
                            Choices(d.valuesOf("categories"),category){category=it}
                            keys.zip(listOf("Product name","Pack size or unit","Description","List price ₹","Discount per unit ₹","Total stock including held")).forEach{(k,label)->
                                Field(label,values.getValue(k)){values[k]=it}
                            }
                            var grade by remember{mutableStateOf(p.str("grade").ifBlank{"Grade A"})}
                            var harvested by remember{mutableStateOf(p.str("harvested"))}
                            var freshness by remember{mutableStateOf(p.str("freshness"))}
                            var method by remember{mutableStateOf(p.str("farming"))}
                            var minimum by remember{mutableStateOf(p.str("bulk_min").ifBlank{"10"})}
                            var bulk by remember{mutableStateOf(if(p.num("bulk_price")>0)money(p.num("bulk_price")).drop(1) else "")}
                            Choices(listOf("kg","quintal","tonne","dozen","piece"),values["unit"].orEmpty()){values["unit"]=it}
                            Choices(listOf("Grade A","Grade B","Premium","Standard"),grade){grade=it}
                            Field("Harvest date YYYY-MM-DD",harvested){harvested=it}
                            Field("Freshness and storage",freshness){freshness=it}
                            Field("Growing method",method){method=it}
                            Field("Bulk minimum quantity",minimum){minimum=it}
                            Field("Optional bulk ₹ per unit",bulk){bulk=it}
                            val price=paise(values.getValue("price"))
                            val discount=paise(values.getValue("discount"))
                            val stock=values.getValue("stock").toIntOrNull()
                            Action("Save listing",category.isNotBlank()&&price!=null&&discount!=null&&price-discount>=100&&stock!=null&&stock>=0&&(bulk.isBlank()||paise(bulk)!=null)&&(minimum.toIntOrNull()?:0)>=2){
                                vm.run("product",fields("seller" to id,"id" to p.id.takeIf{it.isNotEmpty()},"category" to category,
                                    "name" to values["name"],"unit" to values["unit"],"description" to values["description"],
                                    "grade" to grade,"harvested" to harvested.takeIf{it.isNotBlank()},"freshness" to freshness,"farming" to method,
                                    "bulk_price" to paise(bulk),"bulk_min" to minimum.toInt(),"price" to price,"discount" to discount,"stock" to stock,"previous" to p.num("stock")))
                                edit=null
                            }
                            TextButton({edit=null}){Text("Close editor")}
                        }}
                        d.rows("products").filter{it.str("seller")==id}.forEach{p->
                            HorizontalDivider()
                            Heading(p.str("name")+" • "+money(p.net()))
                            Text(if(p.yes("active"))"Available ${p.num("available")} of ${p.num("stock")}" else "Archived")
                            Action("Edit or relist"){edit=p}
                            Action("Upload product image",p.valuesOf("images").size<6){photo(p.id)}
                            p.valuesOf("images").forEachIndexed{i,path->
                                ProduceImage(path,p.str("name"))
                                TextButton({vm.run("remove_image",fields("id" to p.id,"path" to path))}){Text("Remove image ${i+1}")}
                            }
                            if(p.yes("active")) TextButton({vm.run("archive",fields("id" to p.id))}){Text("Delete listing")}
                        }
                    }
                }
            }
        }
    }

}
