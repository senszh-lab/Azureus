package com.example.ui.screens.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.model.EqBandPoint
import com.example.ui.theme.SapphireBlue
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHairline
import com.example.ui.theme.TabularTimestampStyle
import com.example.ui.theme.TextTertiary
import kotlin.math.log10

/**
 * Minimalist AMOLED frequency response graph plotting log-frequency (20 Hz – 20 kHz)
 * vs gain in dB (±15 dB). Renders live EQ curves and Import Preview responses cleanly.
 */
@Composable
fun EqFrequencyGraph(
    curvePoints: List<EqBandPoint>,
    modifier: Modifier = Modifier,
    height: Dp = 132.dp,
    dbRange: Float = 15f,
    accentActive: Boolean = true,
) {
    val lineColor = if (accentActive) SapphireBlue else TextTertiary
    val fillBrushColor = if (accentActive) SapphireBlue.copy(alpha = 0.20f) else TextTertiary.copy(alpha = 0.08f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceElevated)
            .border(0.5.dp, SurfaceBorderStrong.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "+${dbRange.toInt()} dB",
                style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                color = TextTertiary,
            )
            Text(
                text = "0 dB",
                style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                color = TextTertiary,
            )
            Text(
                text = "-${dbRange.toInt()} dB",
                style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                color = TextTertiary,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val logMin = log10(20.0)
            val logMax = log10(20_000.0)
            val logSpan = logMax - logMin

            // Vertical logarithmic gridlines
            val freqTicks = listOf(31.25, 62.5, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
            freqTicks.forEach { freq ->
                val x = (((log10(freq) - logMin) / logSpan) * w).toFloat()
                drawLine(
                    color = SurfaceHairline.copy(alpha = 0.9f),
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1f,
                )
            }

            // Horizontal dB gridlines
            val midY = h / 2f
            drawLine(
                color = SurfaceHairline,
                start = Offset(0f, h * 0.25f),
                end = Offset(w, h * 0.25f),
                strokeWidth = 1f,
            )
            drawLine(
                color = SurfaceBorderStrong,
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 1.5f,
            )
            drawLine(
                color = SurfaceHairline,
                start = Offset(0f, h * 0.75f),
                end = Offset(w, h * 0.75f),
                strokeWidth = 1f,
            )

            if (curvePoints.size >= 2) {
                val sorted = curvePoints.sortedBy { it.frequencyHz }
                val linePath = Path()
                val fillPath = Path()

                sorted.forEachIndexed { idx, pt ->
                    val clampedFreq = pt.frequencyHz.toDouble().coerceIn(20.0, 20_000.0)
                    val x = (((log10(clampedFreq) - logMin) / logSpan) * w).toFloat()
                    val normY = (pt.gainDb / dbRange).coerceIn(-1f, 1f)
                    val y = midY - (normY * (midY - 6f))
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, midY)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                    if (idx == sorted.lastIndex) {
                        fillPath.lineTo(x, midY)
                        fillPath.close()
                    }
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(fillBrushColor, fillBrushColor.copy(alpha = 0.02f)),
                        startY = 0f,
                        endY = h,
                    ),
                )
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("32", "125", "500", "2k", "8k", "16k").forEach { label ->
                Text(
                    text = label,
                    style = TabularTimestampStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                    color = TextTertiary,
                )
            }
        }
    }
}
