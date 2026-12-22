package com.example.farmeasy.feature.dealer

import com.example.farmeasy.ui.components.*

import android.Manifest
import android.content.Intent
import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.farmeasy.domain.model.*
import com.example.farmeasy.ui.*
import com.example.farmeasy.ui.components.PlacePicker
import kotlinx.coroutines.*
import java.util.Locale
import kotlin.math.roundToInt

@Composable internal fun externalAction(): (Intent)->Unit {
    val context=LocalContext.current
    val error=localized("No app available to open this")
    return { intent ->
        try {
            if (intent.data?.host=="www.google.com" && intent.data?.path?.startsWith("/maps/")==true) {
                try { context.startActivity(Intent(intent).setPackage("com.google.android.apps.maps")) }
                catch (_:ActivityNotFoundException) { context.startActivity(intent) }
            } else context.startActivity(intent)
        }
        catch(_:Exception){ Toast.makeText(context,error,Toast.LENGTH_SHORT).show() }
    }
}
internal fun view(url:String)=Intent(Intent.ACTION_VIEW,Uri.parse(url))

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun DealerLocatorScreen(uiState:DealerUiState,onEvent:(DealerUiEvent)->Unit,onNavigateBack:()->Unit) {
    val context=LocalContext.current
    val language=LocalAppLanguage.current
    var license by rememberSaveable { mutableStateOf(false) }
    if(license) AlertDialog(
        onDismissRequest={license=false},
        title={Text("Overture Maps · Meta")},
        text={
            val terms=remember { context.assets.open("CDLA-Permissive-2.0.txt").bufferedReader().use { it.readText() } }
            Text(terms,Modifier.verticalScroll(rememberScrollState()))
        },
        confirmButton={TextButton({license=false}){Text(localized("Back"))}}
    )
    val s=uiState
    val place=s.place
    var asked by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var saved by rememberSaveable { mutableStateOf(false) }
    var byName by rememberSaveable { mutableStateOf(false) }
    var map by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf("") }
    val open=externalAction()
    val coarse=Manifest.permission.ACCESS_COARSE_LOCATION
    val fine=Manifest.permission.ACCESS_FINE_LOCATION
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){
        if(it[coarse]==true || it[fine]==true || context.permitted(coarse))onEvent(DealerUiEvent.Locating)
        else {onEvent(DealerUiEvent.Unavailable);picking=true}
    }
    fun locate(){
        asked=true
        picking=false
        if(context.permitted(coarse)||context.permitted(fine))onEvent(DealerUiEvent.Locating)
        else permission.launch(arrayOf(fine,coarse))
    }
    LaunchedEffect(Unit){ if(!asked && place==null)locate() else if(place==null&&!s.locating)picking=true }
    LaunchedEffect(s.locating){
        if(s.locating){
            val fix=try{currentFix(context.applicationContext)}catch(e:CancellationException){throw e}catch(_:Exception){null}
            if(fix==null){picking=true;onEvent(DealerUiEvent.Unavailable)}
            else onEvent(DealerUiEvent.Centre(WeatherPlace("Your location","","",fix.latitude,fix.longitude),fix.accuracy.roundToInt()))
        }
    }
    val filtered=remember(s.dealers,query,category,saved,byName,language){
        val matches=s.dealers.filter { d ->
            (!saved || d.favourite) && (category.isEmpty() || category in d.categories) &&
                (d.name+" "+d.address+" "+d.categories.joinToString(" "){
                    val label=categories[it].orEmpty()
                    label+" "+translateLabel(label,language)
                }).contains(query.trim(),true)
        }
        if(byName)matches.sortedBy { it.name.lowercase() } else matches
    }
    val list=rememberLazyListState()
    LaunchedEffect(place,category,s.radius,map,saved,query){list.scrollToItem(0)}
    s.dealers.find { it.id==selected }?.let { d ->
        ModalBottomSheet(onDismissRequest={selected=""}){
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)){
                DealerCard(d,s.loading || s.saving!=null,{onEvent(DealerUiEvent.Save(d))},null)
                Text(localized("Rate this business"),Modifier.padding(top=12.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                    for(stars in 1..5) IconButton(
                        onClick={onEvent(DealerUiEvent.Rate(d.id,stars))},
                        enabled=!s.loading && s.saving==null
                    ){
                        Icon(if(stars<=(d.myStars ?: 0)) Icons.Default.Star else Icons.Default.StarBorder,
                            localized("Rate this business")+" $stars / 5",tint=MaterialTheme.colorScheme.primary)
                    }
                }
                if(s.ratingFailed) Text(localized("Could not save rating"))
                if(s.saveError)Text(localized("Could not update favourites"))
            }
        }
    }
    Scaffold(topBar={TopAppBar(
        title={Text(localized("Agri Dealer Locator"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)},
        navigationIcon={IconButton(onNavigateBack){Icon(Icons.AutoMirrored.Filled.ArrowBack,localized("Back"))}},
        actions={
            IconButton({locate()},enabled=!s.locating){Icon(Icons.Default.MyLocation,localized("Use my location"))}
            IconButton({if(place==null||s.gps)locate() else onEvent(DealerUiEvent.Refresh)},enabled=!s.loading&&!s.locating){
                Icon(Icons.Default.Refresh,localized("Refresh"))
            }
        }
    )}) { padding ->
        LazyColumn(state=list,modifier=Modifier.padding(padding).fillMaxSize().imePadding(),
            contentPadding=PaddingValues(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            item {
                Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.primaryContainer,onClick={
                    if(s.locating)onEvent(DealerUiEvent.Unavailable)
                    picking=!picking
                }){
                    Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically){
                        Icon(Icons.Default.LocationOn,null)
                        Column(Modifier.weight(1f).padding(horizontal=10.dp)){
                            Text(if(s.locating)localized("Finding your location…") else if(s.gps)localized("Your location") else place?.label ?: localized("Choose village or city"),fontWeight=FontWeight.Bold)
                            Text((s.accuracy?.let{"± $it m · "}.orEmpty())+localized("Change location"),style=MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Default.ExpandMore,null)
                    }
                }
                if(s.locating||s.loading) LoadingOverlay()
                if((s.gps || s.locationFailed) && context.permitted(coarse) && !context.permitted(fine))TextButton({permission.launch(arrayOf(fine,coarse))}){Text(localized("Improve accuracy"))}
                if(s.locationFailed)Text(localized("Location unavailable. Choose a village or enable location."),Modifier.padding(vertical=8.dp))
                if(picking || (place==null&&!s.locating)){
                    PlacePicker(initial="",language=language){picking=false;onEvent(DealerUiEvent.Centre(it))}
                    TextButton({locate()}){Text(localized("Use my location"))}
                }
                Text(localized("Only a rounded location is used for search. Map tiles load online."),style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=6.dp))
            }
            if(place!=null){
                item {
                    OutlinedTextField(value=query,onValueChange={query=it.take(100)},modifier=Modifier.fillMaxWidth(),singleLine=true,
                        leadingIcon={Icon(Icons.Default.Search,null)},placeholder={Text(localized("Search dealers or products"))},
                        trailingIcon={if(query.isNotEmpty())IconButton({query=""}){Icon(Icons.Default.Close,localized("Clear search"))}})
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        radii.forEach { r->FilterChip(s.radius==r,{onEvent(DealerUiEvent.Radius(r))},{Text("$r km")}) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        (listOf("" to "All")+categories.toList()).forEach { (key,label)->
                            FilterChip(key==category,{category=key},{Text(localized(label))})
                        }
                    }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        TextButton({map=!map}){
                            Icon(if(map)Icons.AutoMirrored.Filled.List else Icons.Default.Map,null)
                            Text(localized(if(map)"List" else "Map"))
                        }
                        TextButton({byName=!byName}){Icon(Icons.AutoMirrored.Filled.Sort,null);Text(localized(if(byName)"Name" else "Nearest"))}
                        Spacer(Modifier.weight(1f))
                        IconToggleButton(saved,{saved=it}){Icon(if(saved)Icons.Default.Favorite else Icons.Default.FavoriteBorder,localized("Favourites"),Modifier.selectedMotion(saved))}
                    }
                    Text("${filtered.size} · "+localized(if(saved)"Favourites" else "Nearby dealers")+" · "+localized("Straight-line distance"),style=MaterialTheme.typography.labelMedium)
                    if(s.failed){
                        Text(localized(if(s.dealers.isEmpty())"Could not load dealers. Check your internet and sign in." else "Offline or unavailable. Showing previous results."),color=MaterialTheme.colorScheme.error)
                        TextButton({onEvent(DealerUiEvent.Refresh)}){Text(localized("Retry"))}
                    }
                    if(s.saveError)Text(localized("Could not update favourites"),color=MaterialTheme.colorScheme.error)
                }
                if(s.loading && s.dealers.isEmpty()) item { FeatureSkeleton(Skeleton.Dealers,map=map) }
                else if(map)item { DealerMap(place,s.radius,filtered,s.gps){selected=it.id} }
                if(filtered.isEmpty()&&!s.failed&&!s.loading)item {
                    Text(localized(if(saved)"No favourites in this area" else "No Dealers Found"),fontWeight=FontWeight.Bold)
                    if(s.radius<100)TextButton({onEvent(DealerUiEvent.Radius(radii.first{it>s.radius}))}){Text(localized("Search a larger area"))}
                    if(query.isNotBlank()||category.isNotBlank()||saved)TextButton({query="";category="";saved=false}){Text(localized("Clear filters"))}
                }
                item {
                    val term=when(category){
                        "service"->"agricultural service centre"
                        "equipment"->"agricultural equipment supplier"
                        "nursery"->"plant nursery"
                        "irrigation"->"irrigation equipment"
                        ""->"agricultural supply store"
                        else->category+" dealer"
                    }
                    TextButton({
                        val area=String.format(Locale.US,"%.3f,%.3f",place.lat,place.lng)
                        open(view("https://www.google.com/maps/search/?api=1&query="+Uri.encode("$term near $area")))
                    }){Text(localized("Find more on Google Maps")+" ↗")}
                    Text("Overture Maps · Meta · CDLA 2.0",Modifier.clickable{license=true},
                        style=MaterialTheme.typography.labelSmall)
                    Text("© OpenStreetMap contributors · ODbL",Modifier.clickable{open(view("https://www.openstreetmap.org/copyright"))},
                        style=MaterialTheme.typography.labelSmall)
                }
                if(!map)items(filtered,key={it.id}){ d ->
                    DealerCard(d,s.loading || s.saving!=null,{onEvent(DealerUiEvent.Save(d))},{selected=d.id})
                }
            }
        }
    }
}
