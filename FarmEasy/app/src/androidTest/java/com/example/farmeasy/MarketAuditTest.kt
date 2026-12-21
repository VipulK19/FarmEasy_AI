package com.example.farmeasy

import android.graphics.Bitmap
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.remote.KtorClientProvider
import com.example.farmeasy.data.repository.ShopRepository
import com.example.farmeasy.domain.usecase.ManageMarketplaceUseCase
import com.example.farmeasy.feature.marketplace.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import java.io.File

/** Explicit demo-only visual audit. Never places an order. */
class MarketAuditTest {
    @get:Rule val ui=createComposeRule()
    @Test fun screens(){
        val mode=InstrumentationRegistry.getArguments().getString("audit")
        Assume.assumeTrue(mode in listOf("seller","admin","review"))
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val app=context.applicationContext as FarmEasyApplication
        val api=ShopRepository(app.auth,KtorClientProvider.client)
        val d=runBlocking{app.auth.restore().getOrThrow();api.request(fields("op" to "snapshot"))}
        lateinit var vm:MarketplaceViewModel
        fun shot(name:String){
            ui.waitForIdle()
            Thread.sleep(950)
            val bitmap=ui.onRoot().captureToImage().asAndroidBitmap()
            val mini=Bitmap.createScaledBitmap(bitmap,360,360*bitmap.height/bitmap.width,true)
            File(context.cacheDir,"market-$name.png").outputStream().use{mini.compress(Bitmap.CompressFormat.PNG,100,it)}
        }
        fun waitFor(text:String){
            ui.waitUntil(20000){ui.onAllNodesWithText(text,substring=true).fetchSemanticsNodes().isNotEmpty()}
        }
        ui.setContent{
            vm=remember{MarketplaceViewModel(ManageMarketplaceUseCase(api))}
            MarketplaceScreen(vm){}
        }
        ui.waitUntil(30000){!vm.busy && vm.data.isNotEmpty()}
        if(mode=="seller"){
            check(!d.yes("admin") && d.rows("sellers").any{it.id==d.str("uid") && it.yes("demo")})
            ui.runOnIdle{vm.go("Seller")}
            waitFor("Create product")
            shot("seller")
            ui.onNodeWithText("Create product",substring=true).performScrollTo().performClick()
            shot("form")
            for((page,title) in listOf("Account" to "Sell on FarmEasy","Help" to "Contact market support","Saved" to "Saved","Updates" to "Updates","Addresses" to "Addresses","Orders" to "Orders","Farm orders" to "Farm orders")){
                ui.runOnIdle{vm.go(page)}
                waitFor(title)
                ui.waitForIdle()
                if(page in listOf("Help","Farm orders"))shot(page.replace(" ",""))
            }
            return
        }
        check(d.yes("admin"))
        ui.runOnIdle{vm.go("Admin")}
        waitFor("Supplier applications")
        if(mode=="review"){
            val demo=d.rows("sellers").single{it.str("name")=="Demo • Kolhapur Test Farm"&&it.yes("demo")&&it.str("status")=="pending"}
            val card=hasAnyAncestor(hasTestTag("application-"+demo.id))
            ui.onNode(hasText("View private document") and card).performScrollTo().performClick()
            waitFor("I reviewed the sample")
            ui.onNode(hasText("I reviewed the sample") and card).performScrollTo().performClick()
            ui.onNode(hasText("Approve demo seller") and card).performScrollTo().performClick()
            ui.waitUntil(30000){vm.data.rows("sellers").any{it.id==demo.id&&it.str("status")=="approved"}}
            return
        }
        shot("admin")
        val order=d.rows("orders").first{it.yes("mine")&&it.yes("demo")&&it.yes("pickup")&&it.str("status")=="delivered"}
        ui.runOnIdle{vm.go("Orders");vm.orderId=order.id}
        waitFor("Order timeline")
        shot("tracking")
        ui.runOnIdle{vm.go("Shop")}
        ui.onNode(hasSetTextAction()).performTextInput("Tomato from Pune")
        val p=d.rows("products").single{it.id=="f2c20000-0000-4000-8000-000000000025"&&it.yes("demo")}
        ui.onNodeWithTag("lot-"+p.id).performClick()
        shot("details")
        check(d.rows("products").none{it.num("qty")>0}){"Existing cart preserved"}
        ui.onNodeWithText("ADD  +").performScrollTo().performClick()
        try{
            waitFor("Cart (1)")
            ui.onNodeWithText("View cart  →").performClick()
            ui.onNodeWithText("Farm pickup").performScrollTo().performClick()
            shot("cart")
            ui.onNodeWithText("Review bill & payment  →").performClick()
            waitFor("Bill summary")
            shot("checkout")
        }finally{
            runBlocking{
                if(api.request(fields("op" to "snapshot")).rows("products").single{it.id==p.id}.num("qty")==1L)
                    api.request(fields("op" to "cart","id" to p.id,"qty" to 0))
            }
        }
    }
}
