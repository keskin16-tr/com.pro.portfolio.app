package com.portfolio.app.ui.chart

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max

data class AllocationSlice(val label: String, val value: Double, val percentage: Double)
private data class Tile(val index: Int, val slice: AllocationSlice, val color: Color, val bounds: RectF)

@Composable
fun PortfolioAllocationChart(
    slices: List<AllocationSlice>,
    categorySlices: List<AllocationSlice>,
    totalLabel: String,
    currencyCode: String
) {
    val palette = listOf(Color(0xFF10B981), Color(0xFF3B82F6), Color(0xFF8B5CF6),
        Color(0xFFF59E0B), Color(0xFFEF6461), Color(0xFF06B6D4), Color(0xFFDB2777), Color(0xFF84CC16))
    var showCategories by remember { mutableIntStateOf(0) }
    val visibleSlices = if (showCategories == 1) categorySlices else slices
    var selectedIndex by remember(visibleSlices) { mutableIntStateOf(0) }
    if (visibleSlices.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Dağılım verisi bekleniyor", color = Color(0xFF9AA9C2), fontSize = 12.sp)
        }
        return
    }
    val selected = visibleSlices[selectedIndex.coerceIn(0, visibleSlices.lastIndex)]
    Column(Modifier.fillMaxSize().padding(horizontal = 9.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            listOf("VARLIK" to 0, "KATEGORİ" to 1).forEach { (label, value) ->
                Text(label, Modifier.clip(RoundedCornerShape(14.dp))
                    .background(if (showCategories == value) Color(0x2234D399) else Color.Transparent)
                    .clickable { showCategories = value }.padding(horizontal = 13.dp, vertical = 5.dp),
                    color = if (showCategories == value) Color(0xFF10B981) else Color(0xFF9AA9C2),
                    fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Canvas(Modifier.weight(1f).fillMaxWidth().pointerInput(visibleSlices) {
            detectTapGestures { tap ->
                val hit = buildTiles(visibleSlices, size.width.toFloat(), size.height.toFloat(), palette)
                    .indexOfFirst { it.bounds.contains(tap.x, tap.y) }
                if (hit >= 0) selectedIndex = buildTiles(visibleSlices, size.width.toFloat(), size.height.toFloat(), palette)[hit].index
            }
        }) {
            val gap = 3.dp.toPx()
            buildTiles(visibleSlices, size.width, size.height, palette).forEachIndexed { index, tile ->
                val b = tile.bounds
                val l = b.left + gap / 2; val t = b.top + gap / 2
                val w = max(0f, b.width() - gap); val h = max(0f, b.height() - gap)
                drawRoundRect(tile.color.copy(alpha = if (tile.index == selectedIndex) 1f else 0.82f),
                    topLeft = androidx.compose.ui.geometry.Offset(l, t),
                    size = androidx.compose.ui.geometry.Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()))
                if (w > 34.dp.toPx() && h > 25.dp.toPx()) drawIntoCanvas { canvas ->
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = if (w < 76.dp.toPx()) 9.sp.toPx() else 11.sp.toPx()
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    }
                    val sub = Paint(paint).apply { textSize = if (w < 76.dp.toPx()) 8.sp.toPx() else 10.sp.toPx(); alpha = 220 }
                    val label = TextUtils.ellipsize(tile.slice.label, TextPaint(paint), w - 10.dp.toPx(), TextUtils.TruncateAt.END).toString()
                    val cx = l + w / 2f; val cy = t + h / 2f
                    canvas.nativeCanvas.drawText(label, cx - paint.measureText(label) / 2f,
                        cy - if (h > 48.dp.toPx()) 2.dp.toPx() else -4.dp.toPx(), paint)
                    if (h > 48.dp.toPx()) {
                        val pct = String.format(java.util.Locale("tr", "TR"), "%.1f%%", tile.slice.percentage)
                        canvas.nativeCanvas.drawText(pct, cx - sub.measureText(pct) / 2f, cy + 13.dp.toPx(), sub)
                    }
                }
                if (tile.index == selectedIndex) drawRoundRect(Color.White.copy(alpha = 0.9f),
                    topLeft = androidx.compose.ui.geometry.Offset(l, t),
                    size = androidx.compose.ui.geometry.Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                    style = Stroke(2.dp.toPx()))
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(selected.label + " • " + String.format(java.util.Locale("tr", "TR"), "%.1f%%", selected.percentage),
                color = Color(0xFFE5EAF3), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(currency(selected.value, currencyCode), color = Color(0xFF9AA9C2), fontSize = 10.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PORTFÖY TOPLAMI  ", color = Color(0xFF9AA9C2), fontSize = 9.sp)
                Text(totalLabel, color = Color(0xFFE5EAF3), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun buildTiles(slices: List<AllocationSlice>, width: Float, height: Float, palette: List<Color>): List<Tile> {
    if (slices.isEmpty() || width <= 0f || height <= 0f) return emptyList()
    val sorted = slices.withIndex().sortedByDescending { it.value.value.coerceAtLeast(0.0) }
    val result = mutableListOf<Tile>()
    fun split(items: List<IndexedValue<AllocationSlice>>, x: Float, y: Float, w: Float, h: Float) {
        if (items.isEmpty() || w <= 0f || h <= 0f) return
        if (items.size == 1) {
            val item = items.first()
            result += Tile(item.index, item.value, palette[item.index % palette.size], RectF(x, y, x + w, y + h))
            return
        }
        val sum = items.sumOf { it.value.value.coerceAtLeast(0.0) }
        if (sum <= 0.0) return
        var acc = 0.0; var count = 1
        for (i in 0 until items.lastIndex) { acc += items[i].value.value.coerceAtLeast(0.0); count = i + 1; if (acc >= sum / 2.0) break }
        val first = items.take(count); val second = items.drop(count)
        val ratio = (first.sumOf { it.value.value.coerceAtLeast(0.0) } / sum).toFloat().coerceIn(0.02f, 0.98f)
        if (w >= h) { val fw = w * ratio; split(first, x, y, fw, h); split(second, x + fw, y, w - fw, h) }
        else { val fh = h * ratio; split(first, x, y, w, fh); split(second, x, y + fh, w, h - fh) }
    }
    split(sorted, 0f, 0f, width, height)
    return result
}

private fun currency(value: Double, code: String): String {
    val formatted = String.format(java.util.Locale("tr", "TR"), "%,.2f", value)
    return if (code.equals("TRY", true)) "₺" + formatted else "$" + formatted
}
