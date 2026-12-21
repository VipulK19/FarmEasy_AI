package com.example.farmeasy

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.farmeasy.domain.repository.MarketplaceRepository
import com.example.farmeasy.domain.usecase.ManageMarketplaceUseCase
import com.example.farmeasy.feature.marketplace.*
import kotlinx.serialization.json.*
import org.junit.*

class StoreLayoutTest {
    @get:Rule val ui = createComposeRule()
    @Test fun supplierReviewButtons(){
        val runner=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val proof=java.io.File(runner.targetContext.cacheDir,"test-proof.jpg")
        runner.context.assets.open("produce/1.jpg").use{src->proof.outputStream().use{src.copyTo(it)}}
        val fake=object:MarketplaceRepository{
            var decision=""
            override suspend fun request(data:JsonObject,image:ByteArray?):JsonObject {
                return when(data.str("op")){
                    "snapshot"->Json.parseToJsonElement("""{
                      "uid":"admin","admin":true,
                      "sellers":[{"id":"farmer","status":"pending","kind":"Supplier","name":"Test grower"}],
                      "applications":[{"applicant":"farmer","revision":"current"}]
                    }""").jsonObject
                    "document"->fields("url" to proof.toURI().toString())
                    "approval"->{
                        check(data.str("revision")=="current" && data.id=="farmer")
                        decision=data.str("target")
                        empty
                    }
                    else->error("unexpected call")
                }
            }
        }
        ui.setContent {
            val vm=androidx.compose.runtime.remember{MarketplaceViewModel(ManageMarketplaceUseCase(fake))}
            MarketplaceScreen(vm){}
        }
        fun waitText(t:String){
            ui.waitUntil(15000){ui.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()}
        }
        ui.waitUntil(15000){ui.onAllNodesWithContentDescription("Admin").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("Admin").performClick()
        ui.onNodeWithText("Approve supplier").assertIsNotEnabled()
        ui.onNodeWithText("Reject application").assertIsNotEnabled()
        ui.onNodeWithText("View private document").performScrollTo().performClick()
        waitText("I verified this document")
        ui.onNodeWithText("I verified this document").performScrollTo().performClick()
        ui.onNodeWithText("Approve supplier").performScrollTo().assertIsEnabled().performClick()
        ui.waitUntil(5000){fake.decision=="approved"}
        proof.delete()
    }

    @Test fun testOnlyCatalog() {
        val sample = Json.parseToJsonElement("""{
          "uid":"buyer","categories":["Seeds","Tools"],
          "profile":{"pin":"411001"},"sellers":[{"id":"vendor","name":"Test store"}],
          "zones":[{"seller":"vendor","pin":"411001","fee":100,"cod":true}],
          "products":[{"id":"seed","seller":"vendor","category":"Seeds","name":"Test seeds","listed":true,
                       "price":2500,"discount":500,"available":5,"qty":2,"description":"Sample description"},
                      {"id":"tool","seller":"vendor","category":"Tools","name":"Sample tool","listed":true,"price":5000}]
        }""").jsonObject
        val fake=object:MarketplaceRepository{
            override suspend fun request(data:JsonObject,image:ByteArray?):JsonObject {
                check(data.str("op")=="snapshot")
                return sample
            }
        }
        ui.setContent {
            val vm=androidx.compose.runtime.remember { MarketplaceViewModel(ManageMarketplaceUseCase(fake)) }
            MarketplaceScreen(vm){}
        }
        ui.waitUntil(timeoutMillis=15000){ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()}
        ui.onNode(hasSetTextAction()).performTextInput("seeds")
        ui.onNodeWithText("Sample tool",substring=true).assertDoesNotExist()
        ui.onNodeWithText("Test seeds",substring=true).assertExists()
        ui.onNodeWithText("Test seeds").performScrollTo().performClick()
        ui.onNodeWithText("Sample description").assertExists()
        ui.onNodeWithText("Cart (2)",substring=true).performClick()
        ui.onNodeWithText("Subtotal ₹40.00").assertExists()
        ui.onNodeWithText("Add address").performScrollTo().performClick()
        ui.onNodeWithText("New delivery address").assertExists()
    }
}
