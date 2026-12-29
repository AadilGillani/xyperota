package com.aadil.novaupdater.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.OfflineConverter as Converter
import com.aadil.novaupdater.core.OfflineConverter.Kind
import com.aadil.novaupdater.core.OfflineConverter.Rate
import java.time.LocalDate

@Composable
internal fun OfflineConverterPage() {
    var kind by remember { mutableStateOf(Kind.LENGTH) }
    val kinds = mapOf(
        Kind.LENGTH to stringResource(R.string.cv_length),
        Kind.MASS to stringResource(R.string.cv_mass),
        Kind.TEMPERATURE to stringResource(R.string.cv_temp),
        Kind.STORAGE to stringResource(R.string.cv_storage),
        Kind.SPEED to stringResource(R.string.cv_speed),
        Kind.CURRENCY to stringResource(R.string.cv_currency),
    )
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        UnitMenu(stringResource(R.string.cv_type), kind, kinds.keys.toList(), { kinds.getValue(it) }) { kind = it }
        key(kind) { ConversionFields(kind) }
    }
}

@Composable
private fun ConversionFields(kind: Kind) {
    val units = Converter.units(kind)
    val currency = kind == Kind.CURRENCY
    val today = LocalDate.now()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("offline_converter", Context.MODE_PRIVATE) }
    var saved by remember { mutableStateOf(if (currency) Rate.decode(prefs.getString("last_rate", null), today) else null) }
    var from by remember { mutableStateOf(saved?.from ?: units[0]) }
    var to by remember { mutableStateOf(saved?.to ?: units[1]) }
    var amount by remember { mutableStateOf("") }
    var rateText by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    var temporary by remember { mutableStateOf<Rate?>(null) }

    fun clearDraft() {
        rateText = ""
        dateText = ""
        temporary = null
    }

    val editing = rateText.isNotEmpty() || dateText.isNotEmpty()
    val active = if (editing) Rate.create(from, to, rateText, dateText, today)
        else (temporary ?: saved)?.takeIf { it.matches(from, to) && it.date <= today }
    UnitMenu(stringResource(R.string.cv_from), from, units - to, { it }) {
        if (it != from) { clearDraft(); from = it }
    }
    UnitMenu(stringResource(R.string.cv_to), to, units - from, { it }) {
        if (it != to) { clearDraft(); to = it }
    }
    OutlinedButton(onClick = {
        // Keep the exact original quote. Never relabel a typed price as its reciprocal.
        val previous = from
        from = to
        to = previous
        clearDraft()
        temporary = active
    }, enabled = !editing || active != null) { Text(stringResource(R.string.cv_swap)) }

    val numeric = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.cv_amount, from)) }, singleLine = true, keyboardOptions = numeric,
        trailingIcon = if (kind == Kind.TEMPERATURE) ({
            TextButton(onClick = {
                amount = if (amount.startsWith("-") || amount.startsWith("−")) amount.drop(1) else "-" + amount
            }) { Text("±") }
        }) else null)
    Text(stringResource(R.string.cv_decimal), style = MaterialTheme.typography.bodySmall)
    if (currency) {
        Text(stringResource(R.string.cv_manual))
        OutlinedTextField(rateText, { rateText = it }, Modifier.fillMaxWidth(),
            label = { Text("1 $from = … $to") }, singleLine = true, keyboardOptions = numeric)
        OutlinedTextField(dateText, { dateText = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.cv_date)) }, singleLine = true,
            trailingIcon = { TextButton(onClick = { dateText = LocalDate.now().toString() }) {
                Text(stringResource(R.string.cv_today))
            } })
        if (active != null) {
            val quote = "1 " + active.from + " = " + active.value.toPlainString() + " " + active.to
            Text(stringResource(R.string.cv_quote, quote, active.date.toString()))
            if (active.date < today) Text(stringResource(R.string.cv_stale), color = MaterialTheme.colorScheme.error)
            if (active.encode() != saved?.encode()) {
                OutlinedButton(onClick = {
                    prefs.edit().putString("last_rate", active.encode()).apply()
                    saved = active
                    clearDraft()
                }) { Text(stringResource(R.string.cv_save)) }
            }
        } else if (editing) Text(stringResource(R.string.cv_bad_rate), color = MaterialTheme.colorScheme.error)
        saved?.let { rate ->
            TextButton(onClick = {
                prefs.edit().remove("last_rate").apply()
                saved = null
                clearDraft()
            }) { Text(stringResource(R.string.cv_forget, rate.from, rate.to)) }
        }
    }
    if (amount.isNotEmpty() && (!currency || active != null)) {
        val result = Converter.convert(kind, amount, from, to, active, today)
        if (result == null) Text(stringResource(R.string.cv_invalid), color = MaterialTheme.colorScheme.error)
        else Text(stringResource(R.string.cv_result, Converter.display(result), to),
            style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun <T> UnitMenu(label: String, value: T, choices: List<T>, title: (T) -> String, pick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(label + " · " + title(value) + " ▾")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.forEach { option ->
                DropdownMenuItem(text = { Text(title(option)) }, onClick = { open = false; pick(option) })
            }
        }
    }
}
