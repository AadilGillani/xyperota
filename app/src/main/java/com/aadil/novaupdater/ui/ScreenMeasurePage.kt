package com.aadil.novaupdater.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.ScreenMeasure
import java.text.NumberFormat

@Composable
internal fun ScreenMeasurePage() {
    val config = LocalConfiguration.current
    var widthPx by remember { mutableIntStateOf(0) }
    // Calibration describes this exact span. Do not restore it across resize or rotation.
    var span by remember(widthPx, config.orientation) { mutableStateOf("") }
    var target by remember(widthPx, config.orientation) { mutableStateOf("") }
    var width by remember { mutableStateOf("") }
    var height by remember { mutableStateOf("") }
    var diagonal by remember { mutableStateOf("") }
    val length = ScreenMeasure.span(span)
    val marker = ScreenMeasure.marker(target, length)
    val density = ScreenMeasure.ppi(width, height, diagonal)
    val colors = MaterialTheme.colorScheme
    val instructions = stringResource(R.string.measure_calibrate)
    Column(
        Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.measure_ruler), style = MaterialTheme.typography.titleMedium)
        Text(instructions)
        Canvas(Modifier.fillMaxWidth().height(72.dp).onSizeChanged { widthPx = it.width }
            .semantics { contentDescription = instructions }) {
            if (size.width <= 0f) return@Canvas
            val reversed = layoutDirection == LayoutDirection.Rtl
            fun point(at: Float, y: Float) = Offset(
                ScreenMeasure.position(size.width, at, reversed), size.height * y,
            )
            val line = 1.dp.toPx()
            drawLine(colors.onSurface, point(0f, .8f), point(1f, .8f), line)
            for (end in listOf(0f, 1f)) {
                drawLine(colors.onSurface, point(end, .1f), point(end, .9f), 2 * line)
            }
            if (length != null) {
                for (mm in 1..length.toInt()) {
                    if (mm >= length) break
                    val at = (mm / length).toFloat()
                    val top = when {
                        mm % 10 == 0 -> .25f
                        mm % 5 == 0 -> .45f
                        else -> .62f
                    }
                    drawLine(colors.onSurfaceVariant, point(at, top), point(at, .8f), 1f)
                }
            }
            if (marker != null) {
                drawLine(colors.primary, point(0f, .8f), point(marker, .8f), 3 * line)
                drawLine(colors.primary, point(marker, .1f), point(marker, .9f), 2 * line)
                drawCircle(colors.primary, 4.dp.toPx(), point(marker, .1f))
            }
        }
        MeasurementField(R.string.measure_span, span, invalid = span.isNotBlank() && length == null) {
            span = it
            target = ""
        }
        if (length != null) {
            Text(stringResource(R.string.measure_ticks), style = MaterialTheme.typography.bodySmall)
            MeasurementField(R.string.measure_target, target, invalid = target.isNotBlank() && marker == null) {
                target = it
            }
            if (target.isNotBlank() && marker == null) Text(stringResource(R.string.measure_range), color = colors.error)
        } else if (span.isNotBlank()) {
            Text(stringResource(R.string.measure_span_error), color = colors.error)
        }
        HorizontalDivider()
        Text(stringResource(R.string.measure_ppi), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.measure_panel))
        MeasurementField(R.string.measure_width, width, whole = true) { width = it }
        MeasurementField(R.string.measure_height, height, whole = true) { height = it }
        MeasurementField(R.string.measure_diagonal, diagonal) { diagonal = it }
        if (density != null) {
            val formatted = NumberFormat.getNumberInstance(config.locales[0]).apply {
                maximumFractionDigits = 2
            }.format(density)
            Text(stringResource(R.string.measure_result, formatted), style = MaterialTheme.typography.titleLarge)
        } else if (width.isNotBlank() && height.isNotBlank() && diagonal.isNotBlank()) {
            Text(stringResource(R.string.measure_invalid), color = colors.error)
        }
        TextButton(onClick = {
            span = ""
            target = ""
            width = ""
            height = ""
            diagonal = ""
        }) {
            Text(stringResource(R.string.txt_clear))
        }
    }
}

@Composable
private fun MeasurementField(
    label: Int, value: String, whole: Boolean = false, invalid: Boolean = false,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value = value, onValueChange = change, modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) }, singleLine = true, isError = invalid,
        keyboardOptions = KeyboardOptions(keyboardType = if (whole) KeyboardType.Number else KeyboardType.Decimal),
    )
}
