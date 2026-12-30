package com.aadil.novaupdater.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.TextTools
import com.aadil.novaupdater.core.TextTools.Action

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TextToolsPage() {
    // Keep the draft out of saved state. Leaving this page discards the undo copy too.
    var editor by remember { mutableStateOf(TextTools.Editor()) }
    val value = editor.text
    val count = remember(value) { TextTools.wordCount(value) }
    Column(
        Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.txt_session), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = value,
            onValueChange = { editor = editor.edit(it) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.txt_input)) },
            minLines = 5,
            maxLines = 10,
            isError = editor.tooLong,
            supportingText = {
                Text(if (editor.tooLong) stringResource(R.string.txt_limit)
                     else stringResource(R.string.txt_words, count))
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ editor = editor.transform(Action.UPPER) }, enabled = value.isNotEmpty()) {
                Text(stringResource(R.string.txt_upper))
            }
            OutlinedButton({ editor = editor.transform(Action.LOWER) }, enabled = value.isNotEmpty()) {
                Text(stringResource(R.string.txt_lower))
            }
            OutlinedButton({ editor = editor.transform(Action.UNIQUE_LINES) }, enabled = value.isNotEmpty()) {
                Text(stringResource(R.string.txt_unique))
            }
        }
        Text(stringResource(R.string.txt_exact), style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ editor = editor.undo() }, enabled = editor.canUndo) {
                Text(stringResource(R.string.txt_undo))
            }
            TextButton({ editor = TextTools.Editor() }, enabled = value.isNotEmpty() || editor.tooLong) {
                Text(stringResource(R.string.txt_clear))
            }
        }
    }
}
