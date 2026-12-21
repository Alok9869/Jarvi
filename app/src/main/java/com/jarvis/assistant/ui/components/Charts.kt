package com.jarvis.assistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.LocalJarvisColors

/** Line chart of values in order (oldest first), with optional dashed reference band. */
@Composable
fun LineChart(values: List<Double>, modifier: Modifier = Modifier, band: ClosedFloatingPointRange<Double>? = null, color: Color = LocalJarvisColors.current.primary) {
    val c = LocalJarvisColors.current
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        if (values.isEmpty()) return@Canvas
        val lo = minOf(values.min(), band?.start ?: values.min())
        val hi = maxOf(values.max(), band?.endInclusive ?: values.max()).let { if (it == lo) lo + 1 else it }
        fun y(v: Double) = (size.height - 6f) - ((v - lo) / (hi - lo)).toFloat() * (size.height - 12f)
        fun x(i: Int) = if (values.size == 1) size.width / 2 else i * size.width / (values.size - 1)
        band?.let {
            drawRect(c.success.copy(alpha = 0.08f), topLeft = Offset(0f, y(it.endInclusive)), size = Size(size.width, y(it.start) - y(it.endInclusive)))
            listOf(it.start, it.endInclusive).forEach { v ->
                drawLine(c.success.copy(alpha = 0.4f), Offset(0f, y(v)), Offset(size.width, y(v)), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            }
        }
        val path = Path()
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        val fill = Path().apply { addPath(path); lineTo(x(values.lastIndex), size.height); lineTo(x(0), size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.25f), Color.Transparent)))
        drawPath(path, color, style = Stroke(3f, cap = StrokeCap.Round))
        values.forEachIndexed { i, v -> drawCircle(color, 3.5f, Offset(x(i), y(v))) }
    }
}

/** Simple bar chart with labels underneath. */
@Composable
fun BarChart(values: List<Double>, labels: List<String>, modifier: Modifier = Modifier, highlightLast: Boolean = true) {
    val c = LocalJarvisColors.current
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Canvas(modifier.fillMaxWidth().height(100.dp)) {
        if (values.isEmpty()) return@Canvas
        val slot = size.width / values.size
        val bw = slot * 0.55f
        values.forEachIndexed { i, v ->
            val h = (v / max * (size.height - 6f)).toFloat().coerceAtLeast(if (v > 0) 2f else 0f)
            drawRoundRect(
                if (highlightLast && i == values.lastIndex) c.primary else c.primary.copy(alpha = 0.4f),
                topLeft = Offset(i * slot + (slot - bw) / 2, size.height - h), size = Size(bw, h), cornerRadius = CornerRadius(5f, 5f),
            )
        }
    }
    Row(Modifier.fillMaxWidth()) {
        labels.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = c.textSecondary, textAlign = TextAlign.Center, maxLines = 1) }
    }
}
