package com.portfolio.app.ui.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.atan2
import kotlin.math.hypot

data class AllocationSlice(
    val label: String,
    val value: Double,
    val percentage: Double
)

@Composable
fun PortfolioAllocationChart(
    slices: List<AllocationSlice>,
    categorySlices: List<AllocationSlice>,
    totalLabel: String,
    currencyCode: String
) {
    val palette = listOf(
        Color(0xFF10B981), Color(0xFF60A5FA), Color(0xFFA78BFA),
        Color(0xFFF59E0B), Color(0xFFF87171), Color(0xFF22D3EE),
        Color(0xFFEC4899), Color(0xFF84CC16)
    )
    var showCategories by remember { mutableIntStateOf(0) }
    val visibleSlices = if (showCategories == 1) categorySlices else slices
    var selectedIndex by remember(visibleSlices) { mutableIntStateOf(0) }
    if (visibleSlices.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Dağılım verisi bekleniyor", color = Color(0xFF9AA9C2), fontSize = 12.sp)
        }
        return
    }
    val selected = visibleSlices.getOrNull(selectedIndex.coerceIn(0, visibleSlices.lastIndex))
        ?: visibleSlices.first()
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "VARLIK",
                modifier = Modifier.clip(CircleShape).clickable { showCategories = 0 }.padding(horizontal = 13.dp, vertical = 5.dp),
                color = if (showCategories == 0) Color(0xFF10B981) else Color(0xFF9AA9C2),
                fontSize = 10.sp, fontWeight = FontWeight.Bold
            )
            Text(
                "KATEGORİ",
                modifier = Modifier.clip(CircleShape).clickable { showCategories = 1 }.padding(horizontal = 13.dp, vertical = 5.dp),
                color = if (showCategories == 1) Color(0xFF10B981) else Color(0xFF9AA9C2),
                fontSize = 10.sp, fontWeight = FontWeight.Bold
            )
        }
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(148.dp), contentAlignment = Alignment.Center) {
                Canvas(
                    Modifier.fillMaxSize().padding(5.dp).pointerInput(visibleSlices) {
                        detectTapGestures { tap ->
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val dx = tap.x - center.x
                            val dy = tap.y - center.y
                            val distance = hypot(dx, dy)
                            val radius = size.minDimension / 2f
                            if (distance in (radius * 0.48f)..(radius * 1.05f)) {
                                var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                                if (angle < 0f) angle += 360f
                                var cursor = 0f
                                visibleSlices.forEachIndexed { index, slice ->
                                    cursor += (slice.percentage / 100.0 * 360.0).toFloat()
                                    if (angle <= cursor) {
                                        selectedIndex = index
                                        return@detectTapGestures
                                    }
                                }
                                selectedIndex = visibleSlices.lastIndex
                            }
                        }
                    }
                ) {
                    val stroke = 20.dp.toPx()
                    val diameter = size.minDimension - stroke
                    val origin = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    var start = -90f
                    visibleSlices.forEachIndexed { index, item ->
                        val sweep = (item.percentage / 100.0 * 360.0).toFloat()
                        drawArc(
                            color = palette[index % palette.size],
                            startAngle = start,
                            sweepAngle = (sweep - 1.5f).coerceAtLeast(0.5f),
                            useCenter = false,
                            topLeft = origin,
                            size = Size(diameter, diameter),
                            style = Stroke(
                                width = if (index == selectedIndex) stroke + 5.dp.toPx() else stroke,
                                cap = StrokeCap.Round
                            )
                        )
                        start += sweep
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Text(selected.label, color = Color(0xFFE5EAF3), fontSize = 10.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(String.format(java.util.Locale("tr", "TR"), "%.1f%%", selected.percentage),
                        color = Color(0xFF10B981), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(currency(selected.value, currencyCode), color = Color(0xFF9AA9C2),
                        fontSize = 9.sp, maxLines = 1)
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                visibleSlices.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(CircleShape)
                            .clickable { selectedIndex = index }
                            .background(if (index == selectedIndex) Color(0x1A60A5FA) else Color.Transparent)
                            .padding(horizontal = 5.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(palette[index % palette.size]))
                        Spacer(Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.label, color = Color(0xFFDCE5F2), fontSize = 10.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(currency(item.value, currencyCode), color = Color(0xFF8292AA),
                                fontSize = 9.sp, maxLines = 1)
                        }
                        Text(String.format(java.util.Locale("tr", "TR"), "%.1f%%", item.percentage),
                            color = if (index == selectedIndex) Color(0xFF10B981) else Color(0xFF9AA9C2),
                            fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("PORTFÖY TOPLAMI  ", color = Color(0xFF9AA9C2), fontSize = 9.sp)
            Text(totalLabel, color = Color(0xFFE5EAF3), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun currency(value: Double, code: String): String {
    val formatted = String.format(java.util.Locale("tr", "TR"), "%,.2f", value)
    return if (code.equals("TRY", true)) "₺$formatted" else "$$formatted"
}
