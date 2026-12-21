package com.example.farmeasy

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.farmeasy.data.remote.KtorClientProvider
import com.example.farmeasy.data.repository.DealerRepositoryImpl
import com.example.farmeasy.domain.model.*
import com.example.farmeasy.feature.dealer.*
import kotlinx.coroutines.*
import org.junit.*
import java.util.Calendar

class DealerLocatorTest {
    @get:Rule val ui=createComposeRule()
    private val centre=WeatherPlace("Pune","","",18.520,73.857)
    private val fixture=Dealer("osm:node:1","Test nursery",listOf("nursery"),18.530,73.857)

    @Test fun distancesAndMerging(){
        val near=fixture.copy(id="near",name="Other",latitude=18.525)
        val far=fixture.copy(id="far",latitude=18.620)
        val verified=fixture.copy(id="registered",verified=true)
        val rows=rankDealers(listOf(fixture.copy(favourite=true),far,verified,near),centre,5)
        check(rows.map{it.id}==listOf("near","registered"))
        check(rows.last().distanceKm in 1.105..1.11 && rows.last().savedId=="osm:node:1")
        check(rankDealers(listOf(far),centre,10).isEmpty())
        check(rankDealers(listOf(far),centre,20).size==1)
        check(radii==listOf(5,10,20,50,100))
    }

    @Test fun safeHandoffsAndHours(){
        check(phoneNumber("n/a")==null && phoneNumber("*123456789#")==null)
        val intent=dial(requireNotNull(phoneNumber("+91 91469 14965, +91 90965 55385")))
        check(intent.action==Intent.ACTION_DIAL && intent.data?.schemeSpecificPart=="+919146914965")
        val nav=view(directions(fixture))
        check(nav.action==Intent.ACTION_VIEW && nav.data?.getQueryParameter("destination")=="18.53,73.857")
        val clock=Calendar.getInstance().apply { set(2026,11,21,10,0) }
        check(openNow("Mo-Sa 09:00-18:00",clock)==true)
        check(openNow("08:00-10:00",clock)==false)
        check(openNow("PH off",clock)==null)
    }

    @Test fun unavailableLocationAndOffline(){
        var state by mutableStateOf(DealerUiState(place=centre,locationFailed=true,failed=true))
        ui.setContent { DealerLocatorScreen(state,{},{}) }
        ui.onNodeWithText("Location unavailable.",substring=true).assertExists()
        ui.onNodeWithText("Retry").performScrollTo().assertExists()
        ui.onNodeWithText("Change location").performScrollTo().performClick()
        ui.onNodeWithText("Village or city").assertExists()
    }

    @Test fun listAndFilters(){
        var state by mutableStateOf(DealerUiState(place=centre,dealers=listOf(fixture)))
        ui.setContent { DealerLocatorScreen(state,{ event ->
            if(event is DealerUiEvent.Radius)state=state.copy(radius=event.km)
        },{}) }
        ui.onNodeWithText("5 km").performClick().assertIsSelected()
        ui.onNodeWithText("Seeds").performClick()
        ui.onNodeWithText("No Dealers Found").performScrollTo().assertExists()
        ui.onNodeWithText("All").performScrollTo().performClick()
        ui.onNodeWithText("Test nursery").performScrollTo().performClick()
        ui.waitUntil(8000){ui.onAllNodesWithText("Community listing.",substring=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onAllNodesWithText("Call").assertCountEquals(0)
    }

    @Test fun rateFromDetails(){
        val dealer=fixture.copy(id="overture:test",businessPage="https://www.facebook.com/123")
        var request:DealerUiEvent.Rate?=null
        ui.setContent {
            DealerLocatorScreen(DealerUiState(place=centre,dealers=listOf(dealer)),{
                if(it is DealerUiEvent.Rate)request=it
            },{})
        }
        ui.onNodeWithText(dealer.name).performScrollTo().performClick()
        ui.waitUntil(8000){ui.onAllNodesWithText("Business page on Facebook",substring=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Search Maps for photos and reviews",substring=true).assertExists()
        ui.onNodeWithContentDescription("Rate this business 4 / 5").performScrollTo().performClick()
        ui.runOnIdle { check(request==DealerUiEvent.Rate(dealer.id,4)) }
    }

    @Test fun deviceLocationOnly(){
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("liveDealers")=="yes")
        val runner=InstrumentationRegistry.getInstrumentation()
        ui.setContent { androidx.compose.material3.Text("Checking location availability") }
        ui.onNodeWithText("Checking location availability").assertIsDisplayed()
        // No network call with the device's coordinates. Report availability only.
        val fix=runBlocking { currentFix(runner.targetContext) }
        runner.sendStatus(0,Bundle().apply {putString("stream","\nDevice fix available: ${fix!=null}\n")})
        if(fix!=null) check(fix.latitude in -90.0..90.0 && fix.longitude in -180.0..180.0)
    }

    @Test fun villageSearch(){
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("liveDealers")=="yes")
        val runner=InstrumentationRegistry.getInstrumentation()
        val result=runBlocking {com.example.farmeasy.data.remote.weather.PlaceFinder(runner.targetContext).search("Kolhapur")}
        check(result.any{it.valid && it.lat in 16.5..16.9 && it.lng in 74.0..74.5})
    }

    @Test fun realCitySearchAndMap(){
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("liveDealers")=="yes")
        val runner=InstrumentationRegistry.getInstrumentation()
        val app=runner.targetContext.applicationContext as FarmEasyApplication
        val api=DealerRepositoryImpl(app.auth,KtorClientProvider.client)
        val pune=runBlocking {
            app.auth.restore().getOrThrow()
            val locations=listOf(centre,WeatherPlace("Sangli","","",16.85,74.57),
                WeatherPlace("Kolhapur","","",16.705,74.243),WeatherPlace("Nashik","","",19.997,73.79))
            locations.map { city ->
                val rows=rankDealers(api.nearby(city,50),city,50)
                runner.sendStatus(0,Bundle().apply {putString("stream","\n${city.name} · ${rows.size} nearby, ${rows.count{phoneNumber(it.phone)!=null}} phones, ${rows.count{it.businessPage!=null}} pages, ${rows.count{it.image!=null}} images, ${rows.count{it.communityRating!=null || it.rating!=null}} rated\n")})
                if(city.name!="Nashik") check(rows.any{it.businessPage!=null && phoneNumber(it.phone)!=null})
                check(rows.isNotEmpty() && rows.zipWithNext().all{it.first.distanceKm<=it.second.distanceKm})
                check(rows.all { it.distanceKm<=50 && it.name.isNotBlank() })
                rows
            }.first()
        }
        ui.setContent { DealerLocatorScreen(DealerUiState(place=centre,dealers=pune),{},{}) }
        ui.onNodeWithText("Map").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Recenter").performScrollTo().performClick()
        ui.waitUntil(22000){ui.onAllNodesWithTag("dealer-map-tile",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("marker-"+pune.first().id).performClick()
        val choice="choice-"+pune.first().id
        if(ui.onAllNodesWithTag(choice).fetchSemanticsNodes().isNotEmpty())ui.onNodeWithTag(choice).performClick()
        ui.waitUntil(8000){ui.onAllNodesWithText("Rate this business",substring=true).fetchSemanticsNodes().isNotEmpty()}
    }
}
