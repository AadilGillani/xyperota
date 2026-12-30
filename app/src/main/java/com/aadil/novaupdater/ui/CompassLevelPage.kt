package com.aadil.novaupdater.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.CompassLevel
import com.aadil.novaupdater.core.CompassLevel.Sample
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.NumberFormat

private class LevelSensors : SensorEventListener {
    var acceleration: Sample? = null
    var field: Sample? = null

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        val sample = if (v.size < 3) null else
            Sample(v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), event.timestamp)
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> acceleration = sample
            Sensor.TYPE_MAGNETIC_FIELD -> field = sample.takeIf {
                event.accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD && accuracy < SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) {
            field = null
        }
    }
}

@Composable
internal fun CompassLevelPage() {
    val view = LocalView.current
    var running by remember { mutableStateOf(true) }
    var hasLevel by remember { mutableStateOf<Boolean?>(null) }
    var hasCompass by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<CompassLevel.Reading?>(null) }

    LaunchedEffect(view, running) {
        if (!running) return@LaunchedEffect
        val owner = view.findViewTreeLifecycleOwner()
        val manager = view.context.getSystemService(SensorManager::class.java)
        if (owner == null || manager == null) {
            hasLevel = false
            return@LaunchedEffect
        }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val samples = LevelSensors()
            fun listen(type: Int): Boolean {
                val sensor = manager.getDefaultSensor(type) ?: return false
                return try {
                    manager.registerListener(samples, sensor, SensorManager.SENSOR_DELAY_UI)
                } catch (_: SecurityException) {
                    false
                }
            }
            try {
                hasLevel = listen(Sensor.TYPE_ACCELEROMETER)
                hasCompass = hasLevel == true && listen(Sensor.TYPE_MAGNETIC_FIELD)
                while (isActive && hasLevel == true) {
                    reading = CompassLevel.read(samples.acceleration, samples.field,
                        view.display?.rotation ?: -1, SystemClock.elapsedRealtimeNanos())
                    delay(100)
                }
            } finally {
                manager.unregisterListener(samples)
                reading = null
            }
        }
    }
    val value = reading.takeIf { running }
    val format = NumberFormat.getNumberInstance().apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.cl_tip))
        LevelDial(value)
        val status = when {
            !running -> stringResource(R.string.cl_paused)
            hasLevel == false -> stringResource(R.string.cl_missing_level)
            value == null -> stringResource(R.string.cl_wait)
            else -> stringResource(R.string.cl_tilt, format.format(value.tiltTenths / 10.0))
        }
        Text(status, style = MaterialTheme.typography.titleLarge)
        if (value != null) {
            val direction = when {
                !hasCompass -> stringResource(R.string.cl_missing_compass)
                value.heading == null -> stringResource(R.string.cl_weak)
                else -> stringResource(R.string.cl_heading, value.heading)
            }
            Text(direction, style = MaterialTheme.typography.titleMedium)
        }
        OutlinedButton(onClick = { running = !running }) {
            Text(stringResource(if (running) R.string.cl_pause else R.string.cl_resume))
        }
        Text(stringResource(R.string.cl_note), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LevelDial(reading: CompassLevel.Reading?) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f)) {
        val radius = size.minDimension * 0.46f
        val ring = radius * 0.68f
        val hair = 1.dp.toPx()
        drawCircle(colors.surfaceVariant, radius)
        drawCircle(colors.outline, ring, style = Stroke(hair))
        drawCircle(colors.outline, ring * 0.12f, style = Stroke(hair))
        for (i in 0 until 36) rotate(i * 10f) {
            val tick = if (i % 9 == 0) 0.16f else 0.06f
            drawLine(colors.outline, center - Offset(0f, radius),
                center - Offset(0f, radius * (1f - tick)), hair)
        }
        for (i in 0..1) rotate(i * 90f) {
            drawLine(colors.outline, center - Offset(ring, 0f), center + Offset(ring, 0f), hair)
        }
        if (reading != null) {
            drawCircle(colors.primary, ring * 0.10f,
                center + Offset(reading.bubbleX * ring, reading.bubbleY * ring))
            reading.heading?.let { heading ->
                rotate(-heading.toFloat()) {
                    val tip = center - Offset(0f, radius)
                    for (side in listOf(-1f, 1f)) {
                        drawLine(colors.tertiary, tip, tip + Offset(side * radius * 0.10f, radius * 0.17f),
                            4.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
            }
        }
    }
}
