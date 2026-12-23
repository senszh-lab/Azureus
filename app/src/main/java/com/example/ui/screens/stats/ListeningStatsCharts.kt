package com.example.ui.screens.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.GenreStat
import com.example.domain.model.HourlyStat
import com.example.domain.model.ListeningStatsCalculator
import com.example.domain.model.TimeBucketStat
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SapphireBlueDim
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlin.math.max

/**
 * Clean AMOLED Canvas bar chart with rounded Sapphire Blue bars and subtle guide lines.
 * Used for Daily, Weekly, Monthly, and Yearly listening activity visualizations.
 */
@Composable
fun ActivityBarChart(
    buckets: List<TimeBucketStat>,
    modifier: Modifier = Modifier,
) {
    val maxMs = max(buckets.maxOfOrNull { it.listenedMs } ?: 0L, 1L)
    val peakBucket = buckets.maxByOrNull { it.listenedMs }?.takeIf { it.listenedMs > 0L }

    Column(modifier = modifier.fillMaxWidth()) {
        if (peakBucket != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Peak: ${ListeningStatsCalculator.formatShortDuration(peakBucket.listenedMs)}",
                    style = TabularTimestampStyle,
                    color = SapphireBlue,
                )
                Text(
                    text = "${peakBucket.playCount} ${if (peakBucket.playCount == 1) "play" else "plays"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        val trackBg = SurfaceElevated
        val hairline = SurfaceHairline
        val primary = SapphireBlue
        val deep = SapphireBlueDim

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
        ) {
            if (buckets.isEmpty()) return@Canvas
            val count = buckets.size
            val gap = if (count > 16) 4.dp.toPx() else 10.dp.toPx()
            val totalGap = gap * (count - 1)
            val barWidth = ((size.width - totalGap) / count).coerceAtLeast(3.dp.toPx())
            val chartHeight = size.height
            val corner = CornerRadius((barWidth / 2f).coerceAtMost(8.dp.toPx()), (barWidth / 2f).coerceAtMost(8.dp.toPx()))

            // Subtle horizontal reference gridlines
            listOf(0.25f, 0.5f, 0.75f, 1.0f).forEach { frac ->
                val y = chartHeight * (1f - frac)
                drawLine(
                    color = hairline.copy(alpha = 0.55f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f,
                )
            }

            buckets.forEachIndexed { idx, bucket ->
                val x = idx * (barWidth + gap)
                // Inactive capsule slot
                drawRoundRect(
                    color = trackBg.copy(alpha = 0.5f),
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, chartHeight),
                    cornerRadius = corner,
                )
                if (bucket.listenedMs > 0L) {
                    val ratio = (bucket.listenedMs.toFloat() / maxMs.toFloat()).coerceIn(0.06f, 1f)
                    val barHeight = chartHeight * ratio
                    val topY = chartHeight - barHeight
                    val brush = Brush.verticalGradient(
                        colors = listOf(primary, deep),
                        startY = topY,
                        endY = chartHeight,
                    )
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(x, topY),
                        size = Size(barWidth, barHeight),
                        cornerRadius = corner,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            buckets.forEach { bucket ->
                Text(
                    text = bucket.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 24-hour listening distribution histogram showing peak listening hours.
 */
@Composable
fun HourlyActivityChart(
    hourly: List<HourlyStat>,
    modifier: Modifier = Modifier,
) {
    val maxMs = max(hourly.maxOfOrNull { it.listenedMs } ?: 0L, 1L)
    val peakHour = hourly.maxByOrNull { it.listenedMs }?.takeIf { it.listenedMs > 0L }

    Column(modifier = modifier.fillMaxWidth()) {
        if (peakHour != null) {
            Text(
                text = "Most active around ${formatHourLabel(peakHour.hour)} • ${ListeningStatsCalculator.formatShortDuration(peakHour.listenedMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        val primary = SapphireBlue
        val inactive = SurfaceElevated
        val border = SurfaceBorderStrong

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
        ) {
            val count = 24
            val gap = 3.dp.toPx()
            val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2.dp.toPx())
            val h = size.height
            val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

            drawLine(
                color = border.copy(alpha = 0.5f),
                start = Offset(0f, h),
                end = Offset(size.width, h),
                strokeWidth = 1f,
            )

            hourly.forEach { stat ->
                val idx = stat.hour.coerceIn(0, 23)
                val x = idx * (barWidth + gap)
                if (stat.listenedMs > 0L) {
                    val ratio = (stat.listenedMs.toFloat() / maxMs.toFloat()).coerceIn(0.08f, 1f)
                    val bh = h * ratio
                    val alpha = if (stat.hour == peakHour?.hour) 1f else 0.72f
                    drawRoundRect(
                        color = primary.copy(alpha = alpha),
                        topLeft = Offset(x, h - bh),
                        size = Size(barWidth, bh),
                        cornerRadius = radius,
                    )
                } else {
                    drawRoundRect(
                        color = inactive.copy(alpha = 0.5f),
                        topLeft = Offset(x, h - 4.dp.toPx()),
                        size = Size(barWidth, 4.dp.toPx()),
                        cornerRadius = radius,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("12a", "6a", "12p", "6p", "11p").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
            }
        }
    }
}

@Composable
fun GenreDistributionList(
    genres: List<GenreStat>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        genres.forEach { item ->
            val pct = (item.fraction * 100f).toInt().coerceIn(0, 100)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.genre,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    Text(
                        text = "$pct% • ${ListeningStatsCalculator.formatShortDuration(item.totalListenedMs)}",
                        style = TabularTimestampStyle,
                        color = TextSecondary,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(SurfaceElevated),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.fraction.coerceIn(0.03f, 1f))
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(SapphireBlue),
                    )
                }
            }
        }
    }
}

private fun formatHourLabel(hour: Int): String {
    val h = hour.coerceIn(0, 23)
    return when (h) {
        0 -> "12 AM"
        in 1..11 -> "$h AM"
        12 -> "12 PM"
        else -> "${h - 12} PM"
    }
}
