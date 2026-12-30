package com.aadil.novaupdater.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.PakistanPrayers
import com.aadil.novaupdater.core.PakistanPrayers.City
import com.aadil.novaupdater.core.PakistanPrayers.Event
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.Instant
import java.time.format.DateTimeFormatter

private val City.labelId get() = when (this) {
    City.LAHORE -> R.string.pt_lahore
    City.KARACHI -> R.string.pt_karachi
    City.ISLAMABAD -> R.string.pt_islamabad
    City.RAWALPINDI -> R.string.pt_rawalpindi
    City.FAISALABAD -> R.string.pt_faisalabad
    City.PESHAWAR -> R.string.pt_peshawar
    City.QUETTA -> R.string.pt_quetta
    City.MULTAN -> R.string.pt_multan
    City.HYDERABAD -> R.string.pt_hyderabad
    City.GUJRANWALA -> R.string.pt_gujranwala
    City.SIALKOT -> R.string.pt_sialkot
    City.SARGODHA -> R.string.pt_sargodha
    City.BANNU -> R.string.pt_bannu
}

private val Event.labelId get() = when (this) {
    Event.FAJR -> R.string.pt_fajr
    Event.SUNRISE -> R.string.pt_sunrise
    Event.DHUHR -> R.string.pt_dhuhr
    Event.ASR -> R.string.pt_asr
    Event.MAGHRIB -> R.string.pt_maghrib
    Event.ISHA -> R.string.pt_isha
}

@Composable
internal fun PakistanPrayerPage() {
    var city by rememberSaveable { mutableStateOf(City.LAHORE) }
    var hanafi by rememberSaveable { mutableStateOf(true) }
    var expanded by remember { mutableStateOf(false) }
    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var now by remember { mutableStateOf(PakistanPrayers.pakistanTime(Instant.now())) }
    val view = LocalView.current
    LaunchedEffect(view) {
        view.findViewTreeLifecycleOwner()?.lifecycle?.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val instant = Instant.now()
                now = PakistanPrayers.pakistanTime(instant)
                delay(60_000L - instant.toEpochMilli() % 60_000L)
            }
        }
    }
    val today = now.toLocalDate()
    val date = selectedDay?.let { java.time.LocalDate.ofEpochDay(it) } ?: today
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofPattern("EEE, d MMM uuuu", locale) }
    val clock = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }
    val schedule = remember(city, date, hanafi) { PakistanPrayers.day(city, date, hanafi) }
    val next = if (date == today) schedule.next(now.toLocalTime()) else null
    val bearing = remember(city) { PakistanPrayers.bearing(city) }
    fun move(days: Long) {
        val target = date.plusDays(days)
        selectedDay = if (target == today) null else target.toEpochDay()
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(city.labelId), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                City.entries.forEach { choice ->
                    DropdownMenuItem(
                        text = { Text(stringResource(choice.labelId)) },
                        onClick = { city = choice; expanded = false },
                    )
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = { move(-1) }, enabled = date > today.minusDays(366)) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.pt_before))
                    }
                    Text(date.format(dateFormat), modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { move(1) }, enabled = date < today.plusDays(366)) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.pt_after))
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.pt_method), modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall)
                    if (selectedDay != null) TextButton(onClick = { selectedDay = null }) {
                        Text(stringResource(R.string.cv_today))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Event.entries.forEach { event ->
                    val active = event == next
                    val weight = if (active) FontWeight.Bold else FontWeight.Normal
                    val color = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val label = stringResource(event.labelId)
                        Text(if (active) stringResource(R.string.pt_next, label) else label,
                            modifier = Modifier.weight(1f), color = color, fontWeight = weight)
                        Text(schedule.times.getValue(event).format(clock), color = color, fontWeight = weight)
                    }
                }
                if (date == today && next == null) {
                    val tomorrow = remember(city, today, hanafi) { PakistanPrayers.day(city, today.plusDays(1), hanafi) }
                    Text(stringResource(R.string.pt_tomorrow, tomorrow.times.getValue(Event.FAJR).format(clock)),
                        modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Row(Modifier.fillMaxWidth().toggleable(value = hanafi, role = Role.Switch,
                    onValueChange = { hanafi = it }).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (hanafi) R.string.pt_hanafi else R.string.pt_standard),
                        modifier = Modifier.weight(1f))
                    Switch(checked = hanafi, onCheckedChange = null)
                }
            }
        }
        OutlinedCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                QiblaDiagram(bearing.toFloat())
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.pt_qibla, String.format(locale, "%.1f", bearing)), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.pt_diagram), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text(stringResource(R.string.pt_note), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.pt_credit), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun QiblaDiagram(bearing: Float) {
    val accent = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    // A north-up map diagram. Do not mirror a physical bearing in RTL locales.
    Canvas(Modifier.size(92.dp)) {
        val r = size.minDimension * 0.45f
        drawCircle(outline, r, style = Stroke(1.dp.toPx()))
        repeat(12) { i ->
            rotate(i * 30f) {
                drawLine(if (i == 0) accent else outline, center - Offset(0f, r),
                    center - Offset(0f, r * 0.86f), (if (i == 0) 4.dp else 1.dp).toPx())
            }
        }
        rotate(bearing) {
            val tip = center - Offset(0f, r * 0.76f)
            val stroke = 3.dp.toPx()
            drawLine(accent, center + Offset(0f, r * 0.35f), tip, stroke, StrokeCap.Round)
            for (side in listOf(-1f, 1f)) {
                drawLine(accent, tip, tip + Offset(side * r * 0.18f, r * 0.24f), stroke, StrokeCap.Round)
            }
            drawCircle(accent, 4.dp.toPx())
        }
    }
}
