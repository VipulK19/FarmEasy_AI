package com.example.farmeasy

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.remote.KtorClientProvider
import com.example.farmeasy.data.repository.ShopRepository
import com.example.farmeasy.feature.marketplace.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Test
import org.junit.Assume.assumeTrue
import java.util.UUID

/** Explicit test-only command. Never touches a pre-existing cart or a real farmer. */
class FarmPilotTest {
    @Test fun farmOrder() = runBlocking {
        val mode=InstrumentationRegistry.getArguments().getString("pilot")
        assumeTrue(mode in listOf("demoApply","fulfill","gatewayCheck","seedPhotos","read","cod","payment","status","cancel","refund"))
        val runner=InstrumentationRegistry.getInstrumentation()
        val app=runner.targetContext.applicationContext as FarmEasyApplication
        fun report(msg:String)=runner.sendStatus(0,Bundle().apply { putString("stream","\n$msg\n") })
        app.auth.restore().getOrThrow()
        val api=ShopRepository(app.auth,KtorClientProvider.client)
        suspend fun call(op:String,vararg pairs:Pair<String,Any?>) = api.request(fields("op" to op,*pairs))
        val d=call("snapshot")
        val farms=d.rows("sellers").filter{it.yes("demo")}
        val products=d.rows("products").filter{it.yes("demo")&&it.yes("listed")}
        report("Demo farms ${farms.size}, products ${products.size}, test gateway ${d.yes("online")}, admin ${d.yes("admin")}")
        check(products.size>=50 && farms.size>=15)
        check(products.all { it.num("available")>=0 && it.valuesOf("images").isNotEmpty() })
        if(mode=="demoApply"){
            val uid=d.str("uid")
            val fingerprint=java.security.MessageDigest.getInstance("MD5").digest(uid.toByteArray()).joinToString(""){"%02x".format(it)}
            check(!d.yes("admin") && fingerprint==InstrumentationRegistry.getArguments().getString("expectedUser")){"Wrong seller session"}
            check(d.rows("sellers").none{it.id==uid} && d.rows("applications").none{it.str("applicant")==uid})
            val proof=android.graphics.Bitmap.createBitmap(960,540,android.graphics.Bitmap.Config.ARGB_8888)
            val canvas=android.graphics.Canvas(proof)
            canvas.drawColor(android.graphics.Color.WHITE)
            val ink=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{textSize=44f;color=android.graphics.Color.rgb(8,90,52)}
            canvas.drawText("FarmEasy | DEMO ONLY",60f,130f,ink)
            canvas.drawText("Kolhapur test farm, Maharashtra",60f,240f,ink)
            canvas.drawText("Sample for UI testing. No verification.",60f,350f,ink)
            val buffer=java.io.ByteArrayOutputStream()
            proof.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,buffer)
            api.request(fields("id" to "supplier-proof"),buffer.toByteArray())
            call("register","kind" to "Farmer","name" to "Demo • Kolhapur Test Farm","district" to "Kolhapur","state" to "Maharashtra","bio" to "Test account for FarmEasy. No real sales or deliveries.")
            check(call("snapshot").rows("sellers").single{it.id==uid}.str("status")=="pending")
            report("Kolhapur demo application submitted")
            return@runBlocking
        }
        if(mode=="seedPhotos"){
            check(d.yes("admin"))
            val start=InstrumentationRegistry.getArguments().getString("startPhoto")?.toInt()?:1
            (start..36).chunked(3).forEach { batch ->
                batch.map { i -> async(Dispatchers.IO) {
                    val path="produce/$i.jpg"
                    val bytes=runner.context.assets.open(path).use { it.readBytes() }
                    for(attempt in 1..4)try {
                        check(api.request(fields("id" to path),bytes).str("path")==path)
                        break
                    } catch(e:Exception){
                        if(attempt==4 || e is CancellationException)throw e
                        delay(1500L*attempt)
                    }
                } }.awaitAll()
                report("Published through image "+batch.last())
            }
            return@runBlocking
        }
        if(mode=="read")return@runBlocking
        if(mode in listOf("fulfill","cancel","status","refund")){
            val expected=InstrumentationRegistry.getArguments().getString("pilotOrder")
            val o=d.rows("orders").single{it.id==expected && it.yes("mine") && it.yes("demo") && it.str("method")=="online" && it.yes("pickup")}
            check(expected==o.id)
            if(mode=="fulfill"){
                check(d.yes("admin") && o.str("status")=="confirmed" && o.num("total")==3200L)
                check(o.rows("payments").any{it.id==o.str("paid") && it.str("status")=="captured"})
                val steps=listOf("accepted","packed","ready","delivered")
                for(step in steps) call("transition","id" to o.id,"target" to step,"note" to "Demo pickup only")
                val order=call("snapshot").rows("orders").single{it.id==expected}
                check(order.rows("tracking").takeLast(4).map{it.str("status")}==steps)
                report("Demo fulfillment timeline verified")
            }
            if(mode=="cancel" && o.str("status") in listOf("pending","confirmed"))call("transition","id" to o.id,"target" to "cancelled")
            if(mode=="refund" && o.str("status")=="cancelled")call("refund","id" to o.id,"payment" to o.str("paid"))
            val latest=call("snapshot").rows("orders").first{it.id==o.id}
            report("Order ${latest.str("status")}, transactions ${latest.rows("payments").map{it.str("status")+" "+it.str("refund")}}")
            return@runBlocking
        }
        check(d.rows("products").none{it.num("qty")>0})
        val online=mode=="payment"||mode=="gatewayCheck"
        check(if(online)d.yes("online") else d.yes("admin"))
        val product=products.first{it.str("name")=="Tomato" && it.num("available")>=it.num("bulk_min")}
        val quantity=if(online)1L else product.num("bulk_min")
        val changed=async {withTimeoutOrNull(40000){api.changes().drop(1).first()}}
        delay(2500)
        call("cart","id" to product.id,"qty" to quantity)
        val kind=if(online)"Household" else "Restaurant"
        val quote=call("quote","pickup" to true,"buyer_type" to kind)
        check(quote.yes("demo") && quote.yes("pickup") && quote.num("fee")==0L && quote.num("total")==product.rate(quantity)*quantity)
        val id=call("place","id" to UUID.randomUUID().toString(),"pickup" to true,"buyer_type" to kind,
            "quote" to quote,"method" to if(online)"online" else "cod").id
        report("Test order $id • paise ${quote.num("total")}")
        if(online){
            val pay=call("pay","id" to id)
            check(pay.str("key").startsWith("rzp_test_") && pay.str("gateway").startsWith("order_"))
            check(call("pay","id" to id).str("gateway")==pay.str("gateway"))
            report("Razorpay test order created and reused")
            if(mode=="gatewayCheck"){
                call("abort","id" to id)
                val end=call("snapshot")
                check(end.rows("orders").single{it.id==id}.str("status")=="failed")
                check(end.rows("products").single{it.id==product.id}.num("available")==product.num("available"))
                report("Unpaid attempt reconciled and stock restored")
            }
        } else {
            for(step in listOf("accepted","packed","ready","delivered"))call("transition","id" to id,"target" to step)
            val end=call("snapshot")
            check(end.rows("orders").first{it.id==id}.str("status")=="delivered")
            check(end.rows("products").first{it.id==product.id}.num("available")==product.num("available")-quantity)
            report("Bulk COD farm pickup delivered, stock verified")
        }
        report("Realtime notification received = ${changed.await()!=null}")
        Unit
    }
}
