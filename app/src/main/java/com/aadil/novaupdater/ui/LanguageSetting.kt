package com.aadil.novaupdater.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.aadil.novaupdater.R

/** Native names keep the picker usable even after choosing an unfamiliar language. */
@Composable
fun LanguageSetting() {
    var open by rememberSaveable { mutableStateOf(false) }
    val choices = linkedMapOf(
        "" to stringResource(R.string.follow_system),
        "en" to "English", "ur" to "اردو", "hi" to "हिन्दी", "ar" to "العربية",
        "zh-Hans" to "简体中文", "tr" to "Türkçe",
    )
    val locale = AppCompatDelegate.getApplicationLocales()[0]
    val selected = locale?.let { current ->
        when {
            current.toLanguageTag() in choices -> current.toLanguageTag()
            current.language == "zh" && (current.script == "Hans" ||
                (current.script.isEmpty() && current.country in setOf("CN", "SG"))) -> "zh-Hans"
            current.language in choices -> current.language
            else -> current.toLanguageTag()
        }
    }.orEmpty()
    val title = stringResource(R.string.language)
    SettingsGroup {
        SettingRow(Icons.Rounded.Language, Nova.Accent, title, choices[selected] ?: selected,
            onClick = { open = true })
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        containerColor = Nova.Card,
        title = { Text(title, color = Nova.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                choices.forEach { (tag, label) ->
                    val checked = selected == tag
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(checked, role = Role.RadioButton) {
                            open = false
                            if (!checked) AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                        }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(checked, onClick = null, colors = RadioButtonDefaults.colors(
                            selectedColor = Nova.Accent, unselectedColor = Nova.TextDim))
                        Spacer(Modifier.width(12.dp))
                        Text(label, color = Nova.Text)
                    }
                }
                Text(stringResource(R.string.partial), color = Nova.TextDim)
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel), color = Nova.Accent) }
        },
    )
}
