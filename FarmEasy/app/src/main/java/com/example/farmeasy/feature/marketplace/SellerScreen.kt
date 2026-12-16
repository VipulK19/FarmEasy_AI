package com.example.farmeasy.feature.marketplace

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

internal fun LazyListScope.manage(vm:MarketplaceViewModel,admin:Boolean,photo:(String)->Unit) {
    val d=vm.data
    val uid=d.str("uid")
    val sellers=d.rows("sellers").filter{admin||it.id==uid}
    if(sellers.isEmpty()) {
        item {
            if(admin)Text("No seller applications yet.") else Panel {
                val profile=d.obj("profile")
                var name by remember { mutableStateOf("") }
                var state by remember { mutableStateOf(profile.str("state")) }
                var district by remember { mutableStateOf(profile.str("district")) }
                Heading("Apply to sell")
                Field("Public business name",name){name=it}
                Field("District",district){district=it}
                Field("State",state){state=it}
                Action("Submit for approval",listOf(name,state,district).all{it.trim().length>1}){
                    vm.run("register",fields("name" to name,"state" to state,"district" to district))
                }
            }
        }
        if(!admin)return
    }
    val orders=d.rows("orders").filter{admin || it.str("seller")==uid}
    val payments=orders.flatMap{it.rows("payments")}
    item {
        Panel {
            Heading("Test sales • ${orders.size} orders")
            Text("Captured less completed refunds "+money(payments.filter{it.str("status")=="captured"}.sumOf{it.num("amount")}))
            Text("Refunded "+money(payments.filter{it.str("status")=="refunded"}.sumOf{it.num("amount")}))
            Text("Refresh to load new orders and transactions.")
        }
    }
    items(sellers,key={it.id}){seller->
        val id=seller.id
        var expanded by remember{mutableStateOf(!admin)}
        Panel {
            Heading(seller.str("name")+" • "+seller.str("status"))
            Text(seller.str("district")+", "+seller.str("state"))
            if(admin){
                Text("Seller ID "+id)
                if(id!=uid){
                    val target=if(seller.str("status")=="approved")"suspended" else "approved"
                    Action(if(target=="approved")"Approve verified seller" else "Suspend seller"){
                        vm.run("approval",fields("id" to id,"target" to target))
                    }
                }
                TextButton({expanded=!expanded}){Text(if(expanded)"Close" else "Manage store")}
            }
            if(expanded && seller.str("status")=="approved"){
                var tab by remember{mutableStateOf("Listings")}
                Choices(listOf("Listings","Delivery","Coupons"),tab){tab=it}
                when(tab){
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
                            val price=paise(values.getValue("price"))
                            val discount=paise(values.getValue("discount"))
                            val stock=values.getValue("stock").toIntOrNull()
                            Action("Save listing",category.isNotBlank()&&price!=null&&discount!=null&&price-discount>=100&&stock!=null&&stock>=0){
                                vm.run("product",fields("seller" to id,"id" to p.id.takeIf{it.isNotEmpty()},"category" to category,
                                    "name" to values["name"],"unit" to values["unit"],"description" to values["description"],
                                    "price" to price,"discount" to discount,"stock" to stock,"previous" to p.num("stock")))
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
                                TextButton({vm.run("remove_image",fields("id" to p.id,"path" to path))}){Text("Remove image ${i+1}")}
                            }
                            if(p.yes("active")) TextButton({vm.run("archive",fields("id" to p.id))}){Text("Delete listing")}
                        }
                    }
                }
            }
        }
    }
    item {Heading("Fulfillment and transactions")}
    purchases(vm,orders,true)
}
