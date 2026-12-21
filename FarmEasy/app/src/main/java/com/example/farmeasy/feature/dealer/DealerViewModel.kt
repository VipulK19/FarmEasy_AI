package com.example.farmeasy.feature.dealer

import android.location.Location
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.farmeasy.domain.model.Dealer
import com.example.farmeasy.domain.model.WeatherPlace
import com.example.farmeasy.domain.repository.DealerRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock
import java.util.Calendar
import java.util.TimeZone

internal val radii = listOf(5,10,20,50,100)
internal val categories = linkedMapOf("seed" to "Seeds", "fertilizer" to "Fertilizer",
    "pesticide" to "Pesticides", "equipment" to "Farm tools", "tractor" to "Tractors",
    "irrigation" to "Irrigation", "nursery" to "Nurseries", "service" to "Farm services")

internal fun phoneNumber(input:String):String? = input.split(';',',','/').asSequence()
    .map { it.replace(Regex("[ ()-]"),"") }.firstOrNull { it.matches(Regex("[+]?[0-9]{7,15}")) }

internal fun directions(d:Dealer)="https://www.google.com/maps/dir/?api=1&destination=${d.latitude},${d.longitude}"

// Only evaluate unambiguous same-day schedules in the Indian directory.
internal fun openNow(hours:String, now:Calendar=Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))):Boolean? {
    if(hours=="24/7") return true
    val parts=Regex("(?:(Mo-Su|Mo-Sa|Mo-Fr) )?([01]?[0-9]|2[0-3]):([0-5][0-9])-([01]?[0-9]|2[0-3]):([0-5][0-9])")
        .matchEntire(hours.trim())?.groupValues ?: return null
    val start=parts[2].toInt()*60+parts[3].toInt()
    val end=parts[4].toInt()*60+parts[5].toInt()
    if(end<=start)return null
    val day=now.get(Calendar.DAY_OF_WEEK)
    if(parts[1] in listOf("Mo-Sa","Mo-Fr") && day==Calendar.SUNDAY)return false
    if(parts[1]=="Mo-Fr" && day==Calendar.SATURDAY)return false
    return now.get(Calendar.HOUR_OF_DAY)*60+now.get(Calendar.MINUTE) in start until end
}

private fun km(a:Double,b:Double,c:Double,d:Double):Double {
    val result=FloatArray(1)
    Location.distanceBetween(a,b,c,d,result)
    return result[0]/1000.0
}

internal fun rankDealers(rows:List<Dealer>, place:WeatherPlace, radius:Int):List<Dealer> {
    val ranked=rows.map { it.copy(distanceKm=km(place.lat,place.lng,it.latitude,it.longitude)) }
        .filter { it.distanceKm<=radius }.sortedByDescending { it.verified }
    val result=mutableListOf<Dealer>()
    fun key(d:Dealer)=d.name.lowercase().filter { it.isLetterOrDigit() || it.code in 0x900..0x97f }
    for(d in ranked) {
        val duplicate=result.indexOfFirst { old ->
            old.id==d.id || ((key(d)==key(old) || phoneNumber(d.phone)?.let { it==phoneNumber(old.phone) }==true)
                && km(d.latitude,d.longitude,old.latitude,old.longitude)<0.075)
        }
        if(duplicate<0) result.add(d)
        else {
            val first=result[duplicate]
            result[duplicate]=first.copy(categories=(first.categories+d.categories).distinct(),
                favourite=first.favourite || d.favourite,
                savedId=first.savedId ?: if(!first.favourite && d.favourite) d.id else null,
                phone=first.phone.ifBlank { d.phone },address=first.address.ifBlank { d.address })
        }
    }
    return result.sortedBy { it.distanceKm }
}

data class DealerUiState(
    val place:WeatherPlace?=null, val radius:Int=50, val dealers:List<Dealer> = emptyList(),
    val loading:Boolean=false, val failed:Boolean=false, val saving:String?=null, val saveError:Boolean=false,
    val ratingFailed:Boolean=false, val locating:Boolean=false, val gps:Boolean=false, val accuracy:Int?=null, val locationFailed:Boolean=false
)

sealed interface DealerUiEvent {
    data class Centre(val place:WeatherPlace,val accuracy:Int?=null):DealerUiEvent
    data class Radius(val km:Int):DealerUiEvent
    data class Rate(val id:String,val stars:Int):DealerUiEvent
    data class Save(val dealer:Dealer):DealerUiEvent
    object Refresh:DealerUiEvent
    object Locating:DealerUiEvent
    object Unavailable:DealerUiEvent
}

class DealerViewModel(private val repository:DealerRepository):ViewModel() {
    private val state=MutableStateFlow(DealerUiState())
    val uiState=state.asStateFlow()
    private var search:Job?=null
    private val writes=kotlinx.coroutines.sync.Mutex()

    fun onEvent(event:DealerUiEvent) {
        when(event){
            DealerUiEvent.Locating -> state.update { it.copy(locating=true,locationFailed=false) }
            DealerUiEvent.Unavailable -> state.update { it.copy(locating=false,locationFailed=true) }
            is DealerUiEvent.Centre -> {
                if(!event.place.valid)return
                state.update { it.copy(place=event.place,dealers=emptyList(),gps=event.accuracy!=null,
                    accuracy=event.accuracy,locating=false,locationFailed=false) }
                load()
            }
            is DealerUiEvent.Radius -> if(event.km in radii && event.km!=state.value.radius){
                state.update { it.copy(radius=event.km,dealers=emptyList()) }
                load()
            }
            DealerUiEvent.Refresh -> load()
            is DealerUiEvent.Rate -> {
                if(state.value.saving!=null || state.value.loading)return
                state.update { it.copy(saving=event.id,ratingFailed=false) }
                viewModelScope.launch {
                    try {
                        writes.withLock { repository.rate(event.id,event.stars) }
                        load()
                    } catch(e:CancellationException){throw e}
                    catch(_:Exception){state.update { it.copy(ratingFailed=true) }}
                    finally { state.update { it.copy(saving=null) } }
                }
            }
            is DealerUiEvent.Save -> {
                if(state.value.saving!=null || state.value.loading)return
                val d=event.dealer
                state.update { it.copy(saving=d.id,saveError=false) }
                viewModelScope.launch {
                    try {
                        writes.withLock { repository.favourite(d.savedId ?: d.id,!d.favourite) }
                        state.update { s -> s.copy(dealers=s.dealers.map { if(it.id==d.id) it.copy(favourite=!d.favourite,savedId=null) else it }) }
                    } catch(e:CancellationException){throw e}
                    catch(_:Exception){state.update { it.copy(saveError=true) }}
                    finally { state.update { it.copy(saving=null) } }
                }
            }
        }
    }
    private fun load(){
        val place=state.value.place ?: return
        val radius=state.value.radius
        search?.cancel()
        state.update { it.copy(loading=true,failed=false,saveError=false) }
        search=viewModelScope.launch {
            try {
                val sorted=writes.withLock {
                    val rows=repository.nearby(place,radius)
                    withContext(Dispatchers.Default){rankDealers(rows,place,radius)}
                }
                ensureActive()
                state.update { it.copy(dealers=sorted,loading=false) }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){state.update { it.copy(loading=false,failed=true) }}
        }
    }
}
