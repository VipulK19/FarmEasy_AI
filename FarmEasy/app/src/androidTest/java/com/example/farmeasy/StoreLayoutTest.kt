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
        ui.onNodeWithText("Details and reviews").performScrollTo().performClick()
        ui.onNodeWithText("Sample description").assertExists()
        ui.onNodeWithText("Cart (2)").performClick()
        ui.onNodeWithText("Subtotal ₹40.00").assertExists()
        ui.onNodeWithText("Add address").performScrollTo().performClick()
        ui.onNodeWithText("New delivery address").assertExists()
    }
}
