package com.example.gamespace.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.drawable.toBitmap
import com.example.gamespace.boost.KNOWN_GAMES
import com.example.gamespace.state.OverlayState

/** قائمة بكل التطبيقات القابلة للتشغيل؛ الضغط على أي تطبيق يضيفه أو يزيله من قائمة الألعاب. */
@Composable
fun GamePickerDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val custom by OverlayState.customGames.collectAsState()
    var query by remember { mutableStateOf("") }

    val apps = remember {
        val pm = ctx.packageManager
        val known = KNOWN_GAMES.map { it.pkg }.toSet()
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != ctx.packageName && it.first !in known }
            .sortedBy { it.second.lowercase() }
    }
    val shown = apps.filter { query.isBlank() || it.second.contains(query, ignoreCase = true) }

    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(shape).background(CardBg)
                .border(1.dp, NeonCyan.copy(alpha = 0.5f), shape).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("إضافة لعبة", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("اضغط على أي تطبيق لإضافته إلى قائمة الألعاب أو إزالته منها.", color = TextDim, fontSize = 12.sp)
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("ابحث عن تطبيق...", color = TextDim) },
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(shown, key = { it.first }) { (pkg, label) ->
                    val icon = remember(pkg) {
                        runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(72, 72).asImageBitmap() }.getOrNull()
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { OverlayState.toggleCustom(pkg) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (icon != null) Image(icon, null, Modifier.size(36.dp)) else Box(Modifier.size(36.dp))
                        Column(Modifier.weight(1f)) {
                            Text(label, color = Color.White, fontSize = 14.sp)
                            Text(pkg, color = TextDim, fontSize = 10.sp)
                        }
                        if (pkg in custom) Text("✓", color = NeonGreen, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Button(
                onClick = onDismiss, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonRed, contentColor = Color.White)
            ) { Text("تم") }
        }
    }
}
