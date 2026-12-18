package com.example.farmeasy

import android.graphics.*
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import com.example.farmeasy.domain.repository.MarketplaceRepository
import com.example.farmeasy.domain.usecase.ManageMarketplaceUseCase
import kotlinx.serialization.json.*
import org.junit.Rule
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.repository.ShopError
import com.example.farmeasy.feature.marketplace.*
import org.junit.Test
import java.io.File

class MarketplacePhotoTest {
    private val runner=InstrumentationRegistry.getInstrumentation()
    private val context=runner.targetContext

    private fun encode(bytes:ByteArray):ByteArray {
        val file=File.createTempFile("photo-test",".png",File(context.cacheDir,"crop-photos").apply{mkdirs()})
        try {
            file.writeBytes(bytes)
            val uri=FileProvider.getUriForFile(context,context.packageName+".crop.photos",file)
            return marketplaceJpeg(context,uri)
        } finally { file.delete() }
    }

    @Test fun documentPhoto() {
        val bitmap=Bitmap.createBitmap(2800,1800,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        Canvas(bitmap).drawText("Sample proof",50f,200f,Paint().apply{textSize=150f})
        val out=java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG,100,out)
        bitmap.recycle()
        val jpeg=encode(out.toByteArray())
        check(jpeg.size<=1500000)
        val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(jpeg,0,jpeg.size,options)
        check(options.outMimeType=="image/jpeg" && options.outWidth==1400 && options.outHeight==900)
    }
    @Test(expected=ShopError::class) fun invalidImage(){ encode(byteArrayOf(0)) }
    @Test fun productPhoto(){
        val jpeg=encode(runner.context.assets.open("produce/1.jpg").use{it.readBytes()})
        check(BitmapFactory.decodeByteArray(jpeg,0,jpeg.size)!=null)
    }
}


class SellerPickerTest {
    @get:Rule val ui=createComposeRule()

    @Test fun proofSelection()=select(true)
    @Test fun productSelection()=select(false)

    private fun select(proof:Boolean) {
        val runner=InstrumentationRegistry.getInstrumentation()
        val context=runner.targetContext
        val file=File.createTempFile("picker",".jpg",File(context.cacheDir,"crop-photos").apply{mkdirs()})
        try {
            runner.context.assets.open("produce/1.jpg").use{src->file.outputStream().use{src.copyTo(it)}}
            val uri=FileProvider.getUriForFile(context,context.packageName+".crop.photos",file)
            val owner=object:ActivityResultRegistryOwner {
                override val activityResultRegistry=object:ActivityResultRegistry(){
                    override fun <I,O> onLaunch(requestCode:Int,contract:ActivityResultContract<I,O>,input:I,options:ActivityOptionsCompat?){
                        dispatchResult(requestCode,android.app.Activity.RESULT_OK,android.content.Intent().setData(uri))
                    }
                }
            }
            val repo=object:MarketplaceRepository {
                var received=false
                override suspend fun request(data:JsonObject,image:ByteArray?):JsonObject {
                    if(data.str("op")=="snapshot"){
                        if(proof)return fields("uid" to "me","applications" to JsonArray(if(received)listOf(fields("applicant" to "me")) else emptyList()))
                        return Json.parseToJsonElement("""{"uid":"me","sellers":[{"id":"me","status":"approved","name":"Farm"}],"products":[{"id":"fruit","seller":"me","name":"Fruit"}]}""").jsonObject
                    }
                    check(data.str("op")==if(proof)"proof" else "image")
                    check(data.id==if(proof)"supplier-proof" else "fruit")
                    check(image!=null && BitmapFactory.decodeByteArray(image,0,image.size)!=null)
                    received=true
                    return empty
                }
            }
            ui.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner){
                    val vm=androidx.compose.runtime.remember{MarketplaceViewModel(ManageMarketplaceUseCase(repo)).apply{go("Seller")}}
                    MarketplaceScreen(vm){}
                }
            }
            val label=if(proof)"Upload proof" else "Upload product image"
            ui.waitUntil(12000){ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(label).performScrollTo().performClick()
            val success=if(proof)"Private proof uploaded" else "Product photo uploaded"
            ui.waitUntil(12000){ui.onAllNodesWithText(success).fetchSemanticsNodes().isNotEmpty()}
            check(repo.received)
            if(proof)ui.onNodeWithText("Preview private proof").assertExists()
        } finally {file.delete()}
    }
}
