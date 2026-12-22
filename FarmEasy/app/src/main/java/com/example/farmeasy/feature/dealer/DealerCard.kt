package com.example.farmeasy.feature.dealer

import com.example.farmeasy.ui.components.*

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.farmeasy.domain.model.Dealer
import com.example.farmeasy.ui.*
import kotlinx.coroutines.delay
import java.util.Locale

internal fun dial(number:String) = Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",number,null))

@Composable internal fun DealerCard(d:Dealer,saving:Boolean,toggle:()->Unit,details:(()->Unit)?){
    val open=externalAction()
    val language=LocalAppLanguage.current
    val number=phoneNumber(d.phone)
    val extra=details==null
    ElevatedCard(modifier=Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large){
        Column(Modifier.fillMaxWidth().then(if(details==null)Modifier else Modifier.pressFeedback().clickable(onClick=details)).padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)){
            d.image?.let{ url ->
                SubcomposeAsyncImage(model=url,contentDescription=d.name,
                    modifier=Modifier.fillMaxWidth().height(if(extra)200.dp else 128.dp),
                    loading={ SkeletonImage(Modifier.fillMaxSize()) },contentScale=ContentScale.Crop)
            }
            Row(verticalAlignment=Alignment.CenterVertically){
                Surface(shape=CircleShape,color=MaterialTheme.colorScheme.secondaryContainer){
                    Icon(Icons.Default.Storefront,null,Modifier.padding(10.dp))
                }
                Column(Modifier.weight(1f).padding(horizontal=10.dp)){
                    Text(d.name,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
                    Text(String.format(Locale.US,"%.2f km",d.distanceKm)+" · "+if(d.verified)localized("Verified by FarmEasy") else if(d.id.startsWith("overture:")) "Overture · Meta" else "OpenStreetMap",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                }
                IconToggleButton(d.favourite,{toggle()},enabled=!saving){
                    Icon(if(d.favourite)Icons.Default.Favorite else Icons.Default.FavoriteBorder,localized("Favourites"),androidx.compose.ui.Modifier.selectedMotion(d.favourite))
                }
            }
            Text(d.categories.joinToString(" · "){ translateLabel(categories[it] ?: it,language) },fontWeight=FontWeight.Medium)
            if(d.address.isNotBlank())Text(d.address)
            if(d.phone.isNotBlank())Text(d.phone)
            if(d.rating!=null)Text("★ ${d.rating}"+(d.reviewCount?.let{" ($it)"} ?: ""))
            d.communityRating?.let { Text("★ $it (${d.votes}) · FarmEasy") }
            if(d.hours.isNotBlank()){
                val status by produceState<Boolean?>(null,d.hours) {
                    while(true){value=openNow(d.hours);delay(60000)}
                }
                Text(when(status){true->localized("Open now")+" · ";false->localized("Closed")+" · ";null->""}+d.hours)
            }
            if(extra){
                d.businessPage?.let { url ->
                    TextButton({open(view(url))}) { Text(localized("Business page on Facebook")+" ↗") }
                }
                TextButton({
                    val area=d.address.ifBlank { "${d.latitude},${d.longitude}" }
                    open(view("https://www.google.com/maps/search/?api=1&query="+Uri.encode("${d.name}, $area")))
                }) { Text(localized("Search Maps for photos and reviews")+" ↗") }
                if(d.id.startsWith("overture:")) Text(localized("Community listing. Check details before travelling."))
                d.reviewsUrl?.let{ url->TextButton({open(view(url))}){Text(localized("Reviews"))} }
                if(d.id.startsWith("osm:")){
                    Text(localized("Community listing. Check details before travelling."))
                    TextButton({open(view("https://www.openstreetmap.org/"+d.id.removePrefix("osm:").replace(':','/')))}){Text("OpenStreetMap ↗")}
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                if(number!=null)OutlinedButton({open(dial(number))},Modifier.weight(1f)){
                    Icon(Icons.Default.Phone,null,Modifier.size(18.dp));Text(" "+localized("Call"))
                }
                Button({open(view(directions(d)))},Modifier.weight(1.3f)){
                    Icon(Icons.Default.Directions,null,Modifier.size(18.dp));Text(" "+localized("Map Directions"))
                }
            }
        }
    }
}
