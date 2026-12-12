package com.portfolio.app.ui.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class AllocationSlice(
    val label: String,
    val value: Double,
    val percentage: Double
)

@Composable
fun PortfolioAllocationChart(
    slices: List<AllocationSlice>,
    totalLabel: String,
    currencyCode: String
) {
    val palette = listOf(
        Color(0xFF10B981), Color(0xFF60A5FA), Color(0xFFA78BFA),
        Color(0xFFF59E0B), Color(0xFFF87171), Color(0xFF22D3EE)
    )
    if (slices.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Dağılım verisi bekleniyor", color = Color(0xFF9AA9C2), fontSize = 12.sp)
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(142.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(7.dp)) {
                val stroke = 19.dp.toPx()
                val diameter = size.minDimension - stroke
                val origin = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                var start = -90f
                slices.forEachIndexed { index, item ->
                    val sweep = (item.percentage / 100.0 * 360.0).toFloat()
                    drawArc(
                        color = palette[index % palette.size],
                        startAngle = start,
                        sweepAngle = (sweep - 1.8f).coerceAtLeast(0.5f),
                        useCenter = false,
                        topLeft = origin,
                        size = Size(diameter, diameter),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("TOPLAM", color = Color(0xFF9AA9C2), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(totalLabel, color = Color(0xFFE5EAF3), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(currencyCode, color = Color(0xFF9AA9C2), fontSize = 9.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            slices.forEachIndexed { index, item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape)
                            .background(palette[index % palette.size])
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        item.label,
                        modifier = Modifier.weight(1f),
                        color = Color(0xFFDCE5F2),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        String.format(java.util.Locale("tr", "TR"), "%.1f%%", item.percentage),
                        color = Color(0xFF9AA9C2),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
