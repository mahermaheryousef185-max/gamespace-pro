package com.example.gamespace.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ModeChip(modifier: Modifier, title: String, sub: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(shape)
            .background(if (selected) accent.copy(alpha = 0.18f) else CardBg)
            .border(if (selected) 2.dp else 1.dp, if (selected) accent else CardBorder, shape)
            .clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = if (selected) accent else Color.White, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(sub, color = TextDim, fontSize = 10.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun MiniStat(modifier: Modifier, label: String, value: String, color: Color) {
    val shape = RoundedCornerShape(10.dp)
    Column(modifier.clip(shape).background(Color(0xFF1A1A22)).border(1.dp, CardBorder, shape).padding(8.dp)) {
        Text(label, color = TextDim, fontSize = 10.sp)
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

fun tempColor(t: Float, warn: Float, hot: Float) = when {
    t >= hot -> NeonRed
    t >= warn -> NeonAmber
    else -> NeonCyan
}
