package com.example.farmeasy.feature.marketplace

import android.content.Context
import android.graphics.Bitmap
import com.example.farmeasy.core.ml.decodeCropImage
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.farmeasy.domain.usecase.ManageMarketplaceUseCase
import com.example.farmeasy.data.repository.ShopError
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.util.UUID

internal typealias RowData = JsonObject
internal val empty = JsonObject(emptyMap())
internal fun RowData.str(k:String) = (get(k) as? JsonPrimitive)?.contentOrNull.orEmpty()
internal fun RowData.num(k:String) = str(k).toLongOrNull() ?: 0L
internal fun RowData.yes(k:String) = str(k) == "true"
internal fun RowData.obj(k:String) = get(k) as? JsonObject ?: empty
internal fun RowData.rows(k:String) = (get(k) as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
internal fun RowData.valuesOf(k:String) = (get(k) as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
internal val RowData.id get() = str("id")
// Render success only from the matched captured receipt in a server snapshot.
internal fun RowData.showsVerifiedReceipt(payment: RowData): Boolean =
    str("method")=="online" && payment.id.isNotBlank() && str("paid")==payment.id &&
        payment.str("status")=="captured" && payment.str("refund").isBlank() &&
        str("status") in setOf("confirmed","accepted","packed","shipped","ready","delivered")

internal fun validPin(s:String) = s.matches(Regex("[1-9][0-9]{5}"))
internal fun paise(s:String) = s.takeIf { it.matches(Regex("[0-9]{1,7}([.][0-9]{1,2})?")) }
    ?.toBigDecimal()?.movePointRight(2)?.longValueExact()
internal fun money(n:Long) = "₹" + java.math.BigDecimal.valueOf(n,2).toPlainString()
internal fun RowData.net() = num("price") - num("discount")
internal fun RowData.rate(qty:Long) = if (num("bulk_price")>0 && qty>=num("bulk_min")) num("bulk_price") else net()
internal fun fields(vararg args: Pair<String,Any?>) = buildJsonObject {
    for ((k,v) in args) when(v) {
        null -> Unit
        is JsonElement -> put(k,v)
        is Number -> put(k,v)
        is Boolean -> put(k,v)
        else -> put(k,v.toString())
    }
}

class MarketplaceViewModel(private val service:ManageMarketplaceUseCase): ViewModel() {
    var data by mutableStateOf(empty)
        private set
    var documentId by mutableStateOf("")
    var documentUrl by mutableStateOf("")
    var page by mutableStateOf("Shop")
    var quote by mutableStateOf(empty)
    var launchPayment by mutableStateOf(empty)
    var message by mutableStateOf("")
    var operation by mutableStateOf("")
        private set
    var failed by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
    var coupon by mutableStateOf("")
    var pickup by mutableStateOf(false)
    var buyerType by mutableStateOf("Household")
    var orderId by mutableStateOf("")
    var addressReturn by mutableStateOf("Shop")
    var liveUpdate by mutableStateOf("")
    suspend fun watchOrders() {
        service.changes().collect {
            while (busy) delay(250)
            val beforeData=data
            val before=data.rows("notices").firstOrNull()?.id
            try {
                val latest=service.request(fields("op" to "snapshot"))
                while(busy) delay(250)
                val snapshot=if(beforeData===data)latest else service.request(fields("op" to "snapshot"))
                if(!busy){
                    data=snapshot
                    if(before!=snapshot.rows("notices").firstOrNull()?.id)
                    liveUpdate="Update • "+latest.rows("notices").firstOrNull()?.str("status").orEmpty().replace('_',' ')
                }
            } catch(e:CancellationException) { throw e } catch(_:Exception) { liveUpdate="Refresh for the latest orders" }
        }
    }
    private var requestId = ""
    init { run("snapshot") }

    fun go(next:String) {
        if(next=="Addresses")addressReturn=page
        if(next=="Orders")orderId=""
        documentUrl="";page=next; message=""; quote=empty; liveUpdate="" }

    fun run(op:String, args:RowData=empty, next:String?=null, photo:Pair<Context,Uri>?=null, onSaved:(()->Unit)?=null) {
        if (busy) {
            if (photo != null) message="Wait for this update, then choose the photo again."
            return
        }
        if(op!="document")documentUrl=""
        operation=op
        failed=false
        busy=true
        message=if(photo==null) "" else "Preparing photo…"
        viewModelScope.launch {
            var uploaded=false
            var listingSaved=false
            try {
                val payload = buildJsonObject {
                    args.forEach { (k,v)-> put(k,v) }
                    put("op",op)
                    if (op=="quote" || op=="place") {
                        put("code",coupon)
                        put("buyer_type",buyerType)
                        put("pickup",pickup)
                    }
                    if (op=="place") { put("id",requestId); put("quote",quote) }
                }
                val image = photo?.let { withContext(Dispatchers.IO) { marketplaceJpeg(it.first,it.second) } }
                if(image!=null) message=if(op=="proof") "Uploading private proof…" else "Saving product photo…"
                val result = if(op=="product" && image!=null) {
                    val listing=service.request(payload)
                    listingSaved=true
                    onSaved?.invoke()
                    check(listing.id.isNotBlank())
                    service.request(fields("op" to "image","id" to listing.id),image)
                } else service.request(payload,image)
                uploaded=image!=null
                if(!listingSaved) onSaved?.invoke()
                if(op=="document"){ documentId=args.id;documentUrl=result.str("url");return@launch }
                if (op=="quote") {
                    quote=result
                    page="Checkout"
                    requestId=UUID.randomUUID().toString()
                    return@launch
                }
                if(page=="Checkout" && op=="snapshot") page="Cart"
                quote=empty
                if (op=="pay") { orderId=args.id;launchPayment=result; return@launch }
                if (op=="place") {
                    orderId=result.id
                    page="Orders"
                    coupon=""
                    message=if (args.str("method")=="cod") "COD order confirmed" else "Order reserved. Complete payment within 15 minutes."
                } else {
                    if(op in listOf("abort","verify","sync"))orderId=args.id
                    if (next!=null) page=next
                    message=when(op){
                        "proof" -> "Private proof uploaded"
                        "image" -> "Product photo uploaded"
                        "product" -> if(uploaded) "Listing and photo saved" else "Listing saved"
                        "snapshot" -> ""
                        "verify","sync","abort" -> "Order status • "+result.str("status").replace('_',' ')
                        "register" -> "Application submitted for review"
                        "refund" -> "Check refund status below"
                        "cart","wish" -> ""
                        else -> "Updated"
                    }
                }
                data=if(op=="snapshot")result else service.request(fields("op" to "snapshot"))
                if(op=="place" && args.str("method")=="online")
                    launchPayment=service.request(fields("op" to "pay","id" to result.id))
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                failed=true
                quote=empty
                if(op in listOf("place","verify","abort","pay")) page="Orders" else if(page=="Checkout")page="Cart"
                if(listingSaved && !uploaded) {
                    try { data=service.request(fields("op" to "snapshot")) }
                    catch(cancel:CancellationException){throw cancel}
                    catch(_:Exception){ /* Refresh remains available. */ }
                }
                message=when {
                    uploaded -> "Photo saved. Refresh to see the latest version."
                    listingSaved -> "Listing saved. Refresh and check its photos before retrying the upload."
                    e is ShopError -> e.message.orEmpty()
                    photo!=null -> "Photo upload could not be confirmed. Check your connection and refresh."
                    else -> "Couldn’t confirm. Refresh and check orders before retrying."
                }
            } finally { busy=false; operation="" }
        }
    }

}

internal fun marketplaceJpeg(context:Context, uri:Uri):ByteArray {
    val bitmap=try { decodeCropImage(context,uri,1400) }
    catch(_:Exception) { throw ShopError("Cannot read this image. Choose another photo saved on your phone.") }
    try {
        val buffer=ByteArrayOutputStream()
        for(quality in listOf(88,78,65,50)) {
            buffer.reset()
            if(bitmap.compress(Bitmap.CompressFormat.JPEG,quality,buffer) && buffer.size() in 1..1_500_000)
                return buffer.toByteArray()
        }
        throw ShopError("Choose a smaller photo.")
    } finally { bitmap.recycle() }
}
