package com.example.gamespace.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gamespace.root.RootAccess
import com.example.gamespace.root.RootState
import com.example.gamespace.state.OverlayState
import com.example.gamespace.state.ResLevel
import com.example.gamespace.tweaks.Tweaks

/** شريط التأكيد بعد تغيير الدقة: تثبيت أو تراجع (يتراجع تلقائيًا عند انتهاء العد). */
@Composable
fun RevertBanner() {
    val left by OverlayState.pendingRevert.collectAsState()
    val ctx = LocalContext.current.applicationContext
    val s = left ?: return
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Color(0xFF2A2210)).border(2.dp, NeonAmber, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("هل الشاشة واضحة؟ سيتم التراجع تلقائيًا خلال $s ث", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { Tweaks.confirmResolution() }, modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = NeonGreen, contentColor = Color.Black)) { Text("تثبيت") }
            OutlinedButton(onClick = { Tweaks.revertResolution() }, modifier = Modifier.weight(1f),
                border = BorderStroke(1.5.dp, NeonRed),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonRed)) { Text("تراجع") }
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = TextDim, fontSize = 10.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** خيارات العرض والأداء: معدل التحديث، الدقة، MSAA، اللمس، وحالة الروت. تُستخدم في الشاشة الرئيسية واللوحة العائمة. */
@Composable
fun DisplayControls() {
    val ctx = LocalContext.current.applicationContext
    val root by RootAccess.state.collectAsState()
    val refresh by OverlayState.refreshTarget.collectAsState()
    val res by OverlayState.resLevel.collectAsState()
    val msaa by OverlayState.msaaOn.collectAsState()
    val touch by OverlayState.touchOn.collectAsState()
    val msg by OverlayState.tweakMsg.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (root) {
                    RootState.GRANTED -> "الروت: مفعّل ✓"
                    RootState.DENIED -> "الروت: لم يُمنح"
                    RootState.UNKNOWN -> "الروت: غير مفعّل (اختياري)"
                },
                color = if (root == RootState.GRANTED) NeonGreen else TextDim, fontSize = 12.sp
            )
            if (root != RootState.GRANTED) {
                OutlinedButton(
                    onClick = { Tweaks.requestRoot() },
                    border = BorderStroke(1.dp, NeonCyan),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonCyan)
                ) { Text("طلب الروت", fontSize = 11.sp) }
            }
        }

        Text("معدل التحديث", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "تلقائي", 60 to "60Hz", 90 to "90Hz", 120 to "120Hz").forEach { (hz, label) ->
                ModeChip(Modifier.weight(1f), label, "", refresh == hz, NeonCyan) { Tweaks.setRefresh(ctx, hz) }
            }
        }

        Text("دقة العرض (تتطلب روت)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ResLevel.values().forEach { lv ->
                ModeChip(Modifier.weight(1f), lv.label, "", res == lv, NeonAmber) { Tweaks.setResolution(ctx, lv) }
            }
        }

        SwitchRow("Force MSAA 4x", "أعلى مستوى في أندرويد (لا يوجد 12x) • روت", msaa) { Tweaks.setMsaa(it) }
        SwitchRow("استجابة اللمس القصوى", "سرعة المؤشر + إعدادات اللمس المتاحة", touch) { Tweaks.setTouch(ctx, it) }

        msg?.let { Text(it, color = NeonCyan, fontSize = 11.sp) }
    }
}
