package com.example.farmeasy.feature.tools

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.farmeasy.ui.localized
import com.example.farmeasy.ui.components.FarmEasyTopBar
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import com.example.farmeasy.feature.farm.FarmUiEvent
import com.example.farmeasy.feature.farm.FarmUiState
import java.util.Calendar
import java.util.UUID
import java.util.TimeZone

private fun money(paise: Long) = "₹" + java.math.BigDecimal.valueOf(paise, 2).stripTrailingZeros().toPlainString()

@Composable
private fun DayField(title: String, date: Int, change: (Int) -> Unit) {
    val ctx = LocalContext.current
    OutlinedButton(onClick = {
        val c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        c.timeInMillis = date * DAY
        DatePickerDialog(ctx, { _, y, m, d ->
            c.set(y, m, d)
            change(farmDay(c.timeInMillis))
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }, modifier = Modifier.fillMaxWidth()) { Text(localized(title) + "  " + dayText(date)) }
}

@Composable
internal fun SeasonScreen(owner: String, ledger: Boolean, farm: FarmUiState, event: (FarmUiEvent) -> Unit,
                         back: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember(owner) { ctx.getSharedPreferences("seasons_" + UUID.nameUUIDFromBytes(owner.toByteArray()), 0) }
    val scope = rememberCoroutineScope()
    var seasons by remember(owner) { mutableStateOf<List<Season>?>(null) }
    var error by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Entry?>(null) }
    var deletingSeason by remember { mutableStateOf(false) }
    var expenses by rememberSaveable { mutableStateOf(ledger) }
    LaunchedEffect(prefs) {
        try {
            seasons = withContext(Dispatchers.IO) {
                Json.decodeFromString<List<Season>>(prefs.getString("records", "[]")!!)
            }
        } catch (_: Exception) { error = true }
    }
    fun write(next: List<Season>, id: String) {
        if (saving) return
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                prefs.edit().putString("records", Json.encodeToString(next)).commit()
            }
            saving = false
            error = !ok
            if (ok) {
                seasons = next
                selected = id
                editing = false
                creating = false
                removing = null
                deletingSeason = false
            }
        }
    }
    val all = seasons.orEmpty()
    val season = all.find { it.id == selected } ?: all.firstOrNull()
    fun save(item: Season) = write(all.map { if (it.id == item.id) item else it }, item.id)
    Scaffold(topBar = { FarmEasyTopBar(if (expenses) "Farm Expense Tracker" else "Smart Crop Calendar", true, back) }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            Text(localized("Saved on this phone for your account"), style = MaterialTheme.typography.bodySmall)
            if (error) Text(localized("Storage error. Please retry."), color = MaterialTheme.colorScheme.error)
            if (seasons == null || saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (seasons == null) return@Column
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { OutlinedButton({ creating = true }) { Text(localized("+ New season")) } }
                items(all) { item ->
                    FilterChip(item.id == season?.id, { selected = item.id },
                        { Text(item.name + " · " + dayText(item.start)) })
                }
            }
            if (season == null) {
                Text(localized("Add a crop season to plan tasks and record money in one place."),
                    modifier = Modifier.padding(vertical = 20.dp))
            } else key(season.id) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!expenses, { expenses = false }, { Text(localized("Calendar")) })
                    FilterChip(expenses, { expenses = true }, { Text(localized("Accounts")) })
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 28.dp)) {
                    item { Text(season.name, style = MaterialTheme.typography.titleLarge) }
                    if (!expenses) {
                        item {
                            val done = season.done.size
                            Text(dayText(season.start) + " – " + dayText(season.harvest) + "  •  $done/6")
                            LinearProgressIndicator(progress = { done / 6f }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
                            Text(localized("Planning dates only. Check actual crop growth."), style = MaterialTheme.typography.bodySmall)
                        }
                        season.schedule().forEachIndexed { index, (date, task) ->
                            item {
                                val done = index in season.done
                                Card(Modifier.fillMaxWidth().clickable(enabled = !saving) {
                                    save(season.copy(done = if (done) season.done - index else season.done + index))
                                }) {
                                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(done, null)
                                        Column(Modifier.padding(start = 14.dp)) {
                                            val status = when {
                                                done -> "Done"
                                                date < farmDay() -> "Overdue"
                                                date == farmDay() -> "Today"
                                                else -> "Upcoming"
                                            }
                                            Text(dayText(date) + " · " + localized(status), color = MaterialTheme.colorScheme.primary)
                                            Text(localized(task), fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            val net = season.income - season.spent
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Text(localized(if (net < 0) "Loss" else "Net profit") + "  " + money(kotlin.math.abs(net)),
                                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                        color = if (net < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                                    val scale = maxOf(season.income, season.spent, 1L).toFloat()
                                    for ((label, value) in listOf("Income" to season.income, "Expenses" to season.spent)) {
                                        Text(localized(label) + "  " + money(value))
                                        LinearProgressIndicator(progress = { value / scale }, modifier = Modifier.fillMaxWidth(),
                                            color = if (label == "Income") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
                                    }
                                }
                            }
                            Button({ editing = true }, Modifier.fillMaxWidth()) { Text(localized("+ Add entry")) }
                        }
                        if (season.entries.isEmpty()) item { Text(localized("No entries yet")) }
                        items(season.entries.sortedByDescending { it.day }, key = { it.id }) { entry ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.label, fontWeight = FontWeight.Bold)
                                    Text(dayText(entry.day) + "  " + (if (entry.paise < 0) "−" else "+") + money(kotlin.math.abs(entry.paise)))
                                }
                                TextButton({ removing = entry }) { Text(localized("Delete")) }
                            }
                        }
                    }
                    item { TextButton({ deletingSeason = true }) { Text(localized("Delete season"), color = MaterialTheme.colorScheme.error) } }
                }
            }
        }
    }
    if (creating) {
        var name by rememberSaveable { mutableStateOf("") }
        var start by rememberSaveable { mutableIntStateOf(farmDay()) }
        var end by rememberSaveable { mutableIntStateOf(start + 90) }
        val valid = name.isNotBlank() && end > start && all.none { it.name.equals(name.trim(), true) && it.start == start }
        ToolDialog("New season", valid && !saving, { creating = false }, {
            val new = Season(UUID.randomUUID().toString(), name.trim(), start, end)
            write(listOf(new) + all, new.id)
        }) {
            if (farm.farms.isNotEmpty()) {
                LazyRow {
                    items(farm.farms) { parcel ->
                        FilterChip(farm.selectedFarm?.id == parcel.id, { event(FarmUiEvent.FarmSelected(parcel)) }, { Text(parcel.name) })
                    }
                }
                LazyRow {
                    items(farm.cropsForSelectedFarm) { crop ->
                        TextButton({
                            name = crop.cropName + " · " + farm.selectedFarm?.name.orEmpty()
                            start = farmDay(crop.sowingDate)
                            end = if (crop.expectedHarvestDate > crop.sowingDate) farmDay(crop.expectedHarvestDate) else start + 90
                        }) { Text("+ " + crop.cropName) }
                    }
                }
            }
            OutlinedTextField(name, { name = it.take(80) }, Modifier.testTag("cropName"), singleLine = true,
                label = { Text(localized("Crop and field")) })
            DayField("Sowing", start) { end = it + (end - start).coerceAtLeast(1); start = it }
            DayField("Expected harvest", end) { end = it }
            Text(localized("Check both dates for your variety. Use a unique crop and field per sowing date."), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (editing && season != null) {
        var income by rememberSaveable { mutableStateOf(false) }
        var label by rememberSaveable { mutableStateOf("") }
        var amount by rememberSaveable { mutableStateOf("") }
        var date by rememberSaveable { mutableIntStateOf(farmDay()) }
        val value = parsePaise(amount)
        ToolDialog("Add entry", value != null && label.isNotBlank() && date <= farmDay() && !saving, { editing = false }, {
            val entry = Entry(UUID.randomUUID().toString(), label.trim(), date, requireNotNull(value) * (if (income) 1 else -1))
            save(season.copy(entries = listOf(entry) + season.entries))
        }) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(!income, { income = false }, { Text(localized("Expenses")) })
                FilterChip(income, { income = true }, { Text(localized("Income")) })
            }
            OutlinedTextField(label, { label = it.take(80) }, Modifier.testTag("description"), singleLine = true,
                label = { Text(localized("Description")) })
            OutlinedTextField(amount, { amount = it.take(14) }, Modifier.testTag("amount"), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = amount.isNotEmpty() && value == null, label = { Text(localized("Amount (₹)")) })
            DayField("Date", date) { date = it }
            if (date > farmDay()) Text(localized("Choose today or earlier"))
        }
    }
    if ((deletingSeason || removing != null) && season != null) {
        AlertDialog(onDismissRequest = { deletingSeason = false; removing = null },
            title = { Text(localized(if (deletingSeason) "Delete season and all entries?" else "Delete entry?")) },
            text = { Text(removing?.label ?: season.name) },
            confirmButton = { TextButton(enabled = !saving, onClick = {
                if (deletingSeason) write(all - season, "")
                else save(season.copy(entries = season.entries.filterNot { it.id == removing?.id }))
            }) { Text(localized("Delete")) } },
            dismissButton = { TextButton({ deletingSeason = false; removing = null }) { Text(localized("Cancel")) } })
    }
}

@Composable
private fun ToolDialog(title: String, enabled: Boolean, dismiss: () -> Unit, save: () -> Unit,
                       fields: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(localized(title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp), content = fields) },
        confirmButton = { Button(save, enabled = enabled) { Text(localized("Save")) } },
        dismissButton = { TextButton(dismiss) { Text(localized("Cancel")) } })
}
