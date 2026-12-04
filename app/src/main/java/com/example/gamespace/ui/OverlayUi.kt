package com.example.gamespace.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gamespace.monitor.SystemStats
import com.example.gamespace.monitor.thermalLabel
import com.example.gamespace.root.RootAccess
import com.example.gamespace.state.OverlayState
import com.example.gamespace.state.PowerMode

private val PanelBg = Color(0xF2101418)

/** الزر العائم: يُسحب بالإصبع ويفتح اللوحة عند الضغط. */
@Composable
fun FloatingBubble(s: SystemStats, onTap: () -> Unit, onDrag: (Float, Float) -> Unit) {
    Box(
        Modifier.size(54.dp).clip(CircleShape).background(PanelBg).border(2.dp, NeonRed, CircleShape)
            .pointerInput(Unit) { detectTapGestures { onTap() } }
            .pointerInput(Unit) { detectDragGestures { change, d -> change.consume(); onDrag(d.x, d.y) } },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val fps = s.fps?.takeIf { it > 0 }
            Text(if (fps != null) "$fps" else "GS", color = NeonRed, fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text("${"%.0f".format(s.batteryTemp)}°", color = tempColor(s.batteryTemp, 40f, 45f), fontSize = 10.sp)
        }
    }
}

/** لوحة التحكم الجانبية بأسلوب RedMagic. */
@Composable
fun SidePanel(onClose: () -> Unit, onClean: () -> Unit) {
    val s by OverlayState.stats.collectAsState()
    val mode by OverlayState.mode.collectAsState()
    val crossOn by OverlayState.crosshairOn.collectAsState()
    val cleaning by OverlayState.cleaning.collectAsState()
    val msg by OverlayState.cleanMsg.collectAsState()
    val root by RootAccess.state.collectAsState()
    val fpsTxt = s.fps?.takeIf { it > 0 }?.toString() ?: "—"

    Row(Modifier.fillMaxSize().background(PanelBg)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("GAME SPACE", color = NeonRed, fontSize = 16.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text("✕", color = Color.White, fontSize = 18.sp, modifier = Modifier.clickable(onClick = onClose).padding(6.dp))
            }

            RevertBanner()

            // مؤشرات حية
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat(Modifier.weight(1f), "FPS", fpsTxt, NeonGreen)
                MiniStat(Modifier.weight(1f), "معدل الشاشة", "${s.refreshHz} Hz", NeonCyan)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat(Modifier.weight(1f), "حرارة البطارية", "${"%.1f".format(s.batteryTemp)}°C", tempColor(s.batteryTemp, 40f, 45f))
                MiniStat(Modifier.weight(1f), "الحالة الحرارية", thermalLabel(s.thermalStatus),
                    if (s.thermalStatus >= 3) NeonRed else if (s.thermalStatus >= 1) NeonAmber else NeonGreen)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat(Modifier.weight(1f), "حرارة CPU", s.cpuTemp?.let { "${"%.0f".format(it)}°C" } ?: "—", NeonCyan)
                MiniStat(Modifier.weight(1f), "الرام الحرة", "${s.ramTotalMb - s.ramUsedMb} MB", NeonCyan)
            }

            // مبدل الأوضاع
            Text("وضع الأداء", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip(Modifier.weight(1f), "متوازن", "", mode == PowerMode.BALANCED, NeonCyan) { OverlayState.setMode(PowerMode.BALANCED) }
                ModeChip(Modifier.weight(1f), "أداء عالٍ", "", mode == PowerMode.PERFORMANCE, NeonAmber) { OverlayState.setMode(PowerMode.PERFORMANCE) }
                ModeChip(Modifier.weight(1f), "Diablo", "", mode == PowerMode.DIABLO, NeonRed) { OverlayState.setMode(PowerMode.DIABLO) }
            }

            // تنظيف الرام
            Button(
                onClick = onClean, enabled = !cleaning, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black,
                    disabledContainerColor = Color(0xFF3A3A44), disabledContentColor = TextDim)
            ) { Text(if (cleaning) "جارٍ التنظيف..." else "تنظيف الرام", fontWeight = FontWeight.Bold) }
            msg?.let { Text(it, color = NeonCyan, fontSize = 11.sp) }

            // نقطة التصويب
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("نقطة التصويب", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Switch(checked = crossOn, onCheckedChange = { OverlayState.crosshairOn.value = it })
            }
            CrosshairControls()

            // العرض والأداء
            Text("العرض والأداء", color = NeonRed, fontSize = 13.sp, fontWeight = FontWeight.Black)
            DisplayControls()

            if (!RootAccess.isGranted() || s.fps == null) {
                Text("الـ FPS الحقيقي للعبة يتطلب روت (يظهر عند تشغيل اللعبة).", color = TextDim, fontSize = 10.sp)
            }
        }
        Box(Modifier.width(3.dp).fillMaxHeight().background(NeonRed))
    }
}
