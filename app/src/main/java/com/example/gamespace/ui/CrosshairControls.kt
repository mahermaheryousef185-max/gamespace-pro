package com.example.gamespace.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gamespace.state.OverlayState
import kotlin.math.roundToInt

private val SWATCHES = listOf(0xFFFF1744L, 0xFF00E5FFL, 0xFF39FF14L, 0xFFFFEA00L, 0xFFFFFFFFL, 0xFFFF40FFL)
    .map { it.toInt() }

/** شكل نقطة التصويب (يُستخدم في النافذة العائمة وفي المعاينة). */
@Composable
fun CrosshairView(color: Color, sizeDp: Int) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val c = center
        val half = size.minDimension / 2f
        val gap = half * 0.22f
        val stroke = (size.minDimension / 14f).coerceAtLeast(2f)
        val lines = listOf(
            Offset(-half, 0f) to Offset(-gap, 0f), Offset(gap, 0f) to Offset(half, 0f),
            Offset(0f, -half) to Offset(0f, -gap), Offset(0f, gap) to Offset(0f, half)
        )
        val shadow = Color.Black.copy(alpha = 0.7f)
        lines.forEach { (a, b) -> drawLine(shadow, c + a, c + b, stroke + 2f, StrokeCap.Round) }
        lines.forEach { (a, b) -> drawLine(color, c + a, c + b, stroke, StrokeCap.Round) }
        drawCircle(shadow, stroke * 1.3f, c)
        drawCircle(color, stroke * 0.9f, c)
    }
}

/** اختيار اللون والحجم. يُستخدم في الشاشة الرئيسية وفي اللوحة العائمة. */
@Composable
fun CrosshairControls(modifier: Modifier = Modifier) {
    val color by OverlayState.crosshairColor.collectAsState()
    val size by OverlayState.crosshairSize.collectAsState()

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SWATCHES.forEach { c ->
                val picked = c == color
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(Color(c))
                        .border(if (picked) 3.dp else 1.dp, if (picked) Color.White else Color(0x55FFFFFF), CircleShape)
                        .clickable { OverlayState.setCrosshairColor(c) }
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الحجم $size", color = TextDim, fontSize = 11.sp, modifier = Modifier.width(62.dp))
            Slider(
                value = size.toFloat(),
                onValueChange = { OverlayState.setCrosshairSize(it.roundToInt()) },
                valueRange = 12f..64f,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
