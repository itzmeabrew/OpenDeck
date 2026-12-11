package dev.opendeck.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.opendeck.MetricsSample
import dev.opendeck.R
import java.util.Locale

private val background = Color(0xFF0D141D)
private val panel = Color(0xFF182533)
private val muted = Color(0xFF9AABBA)
private val mint = Color(0xFF8DE3C1)
private val blue = Color(0xFF7BBFFF)
private val amber = Color(0xFFFFC889)

@Composable
fun MetricsScreen(status: String, sample: MetricsSample?, connected: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = true, onBack = onBack)
    val history = remember { mutableStateListOf<MetricsSample>() }
    LaunchedEffect(sample, connected) {
        if (!connected || sample == null) {
            history.clear()
        } else {
            history.add(sample)
            while (history.isNotEmpty() && sample.receivedAt - history.first().receivedAt > 60_000L) {
                history.removeAt(0)
            }
        }
    }
    val current = sample.takeIf { connected }
    Column(Modifier.fillMaxSize().background(background).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ToolbarButton("Back", R.drawable.ic_back, onBack)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text("System monitor", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(if (!connected) "Disconnected · reconnecting" else if (current == null) status else "LIVE · updates every 3 seconds",
                    color = if (current == null) amber else muted, fontSize = 11.sp)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("CPU", percent(current?.cpu), current?.temperature?.let { "Sensor ${number(it)}°C" } ?: "Temperature unavailable",
                history.map { it.receivedAt to it.cpu }, mint, Modifier.weight(1f), 100f)
            MetricCard("GPU", percent(current?.gpu), listOfNotNull(current?.gpuTemperature?.let { "${number(it)}°C" },
                current?.gpuFan?.let { "Fan target ${number(it)}%" }).joinToString(" · ").ifEmpty { "Sensor unavailable" },
                history.map { it.receivedAt to it.gpu }, blue, Modifier.weight(1f), 100f)
            val ram = current?.takeIf { it.memoryTotal > 0 }?.let { it.memoryUsed.toDouble() * 100 / it.memoryTotal }
            MetricCard("MEMORY", percent(ram), current?.takeIf { it.memoryTotal > 0 }?.let {
                "${number(it.memoryUsed / 1073741824.0)} / ${number(it.memoryTotal / 1073741824.0)} GiB"
            } ?: "Unavailable", history.map { it.receivedAt to (if (it.memoryTotal > 0) it.memoryUsed.toDouble() * 100 / it.memoryTotal else null) },
                amber, Modifier.weight(1f), 100f)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("NETWORK", "↓ ${rate(current?.networkRx)}", "↑ ${rate(current?.networkTx)}",
                history.map { it.receivedAt to it.networkRx }, mint, Modifier.weight(1f), null, "Download · auto scale")
            MetricCard("DISK", "Read ${rate(current?.diskRead)}", "Write ${rate(current?.diskWrite)}",
                history.map { it.receivedAt to it.diskRead }, blue, Modifier.weight(1f), null, "Read · auto scale")
        }
        Spacer(Modifier.height(6.dp))
        Text("Charts: last 60 seconds · left: 60s ago · right: now", color = muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, detail: String, history: List<Pair<Long, Double?>>, color: Color,
                       modifier: Modifier = Modifier, maximum: Float?, caption: String = "Recent usage · 0–100%") {
    Surface(modifier = modifier, shape = RoundedCornerShape(12.dp), color = panel) {
        Column(Modifier.padding(12.dp)) {
            Text(title, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(5.dp))
            Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(detail, color = muted, fontSize = 11.sp, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            Sparkline(history, color, maximum, Modifier.fillMaxWidth().height(34.dp))
            Spacer(Modifier.height(4.dp))
            Text(caption, color = muted, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun Sparkline(values: List<Pair<Long, Double?>>, color: Color, maximum: Float?, modifier: Modifier) {
    Canvas(modifier) {
        drawLine(color.copy(alpha = 0.18f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        val scale = maximum ?: (values.mapNotNull { it.second }.maxOrNull()?.toFloat()?.coerceAtLeast(1f) ?: 1f)
        val path = Path()
        var drawing = false
        val latest = values.lastOrNull()?.first ?: 0L
        values.forEach { (time, value) ->
            if (value == null) {
                drawing = false
            } else {
                val x = size.width * (1f - (latest - time) / 60_000f)
                val y = size.height * (1f - (value.toFloat() / scale).coerceIn(0f, 1f))
                if (drawing) path.lineTo(x, y) else path.moveTo(x, y)
                drawing = true
            }
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
    }
}

private fun number(value: Double) = String.format(Locale.getDefault(), "%.1f", value)
private fun percent(value: Double?) = value?.let { "${number(it)}%" } ?: "—"
private fun rate(value: Double?): String = when {
    value == null -> "—"
    value >= 1048576 -> "${number(value / 1048576)} MiB/s"
    else -> "${number(value / 1024)} KiB/s"
}
