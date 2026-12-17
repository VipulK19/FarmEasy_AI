package com.example.farmeasy.feature.marketplace

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

    fun run(op:String, args:RowData=empty, next:String?=null, photo:Pair<Context,Uri>?=null) {
        if (busy) return
        if(op!="document")documentUrl=""
        busy=true
        message=""
        viewModelScope.launch {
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
                val image = photo?.let { withContext(Dispatchers.IO) { jpeg(it.first,it.second) } }
                val result = service.request(payload,image)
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
                quote=empty
                if(op in listOf("place","verify","abort","pay")) page="Orders" else if(page=="Checkout")page="Cart"
                message=(e as? ShopError)?.message ?: "Couldn’t confirm. Refresh and check orders before retrying."
            } finally { busy=false }
        }
    }

    private fun jpeg(context:Context, uri:Uri):ByteArray {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
        require(bounds.outWidth>0 && bounds.outHeight>0)
        val options=BitmapFactory.Options().apply {
            while(maxOf(bounds.outWidth,bounds.outHeight)/inSampleSize>1400) inSampleSize*=2
        }
        val bitmap=context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,options) }
            ?: throw ShopError("Select a valid product photo")
        return try { ByteArrayOutputStream().use {
            bitmap.compress(Bitmap.CompressFormat.JPEG,82,it)
            if(it.size()>1500000) throw ShopError("Choose a smaller photo")
            it.toByteArray()
        } } finally { bitmap.recycle() }
    }
}
