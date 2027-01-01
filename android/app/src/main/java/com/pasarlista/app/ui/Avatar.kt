package com.pasarlista.app.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pasarlista.app.logic.Belt
import com.pasarlista.app.logic.Student
import com.pasarlista.app.logic.normalize

fun parseColor(hex: String, fallback: Color): Color = try {
    Color(android.graphics.Color.parseColor(hex.trim()))
} catch (e: IllegalArgumentException) {
    fallback
}

/** Foto (o iniciales) en un círculo con aro: mitad derecha color FONDO, izquierda TEXTO. Tocar → cámara. */
@Composable
fun Avatar(
    vm: AppViewModel, s: Student, size: Dp, large: Boolean,
    belt: Belt? = vm.run?.belts?.get(normalize(s.beltName)), label: String = "Hacer foto", onClick: () -> Unit,
) {
    val img = vm.images[s.key]
    Box(
        Modifier.size(size).clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .drawBehind {
                if (belt != null) {
                    drawArc(parseColor(belt.a, C.Ring), -90f, 180f, useCenter = true)
                    drawArc(parseColor(belt.b, C.Ring), 90f, 180f, useCenter = true)
                } else drawCircle(C.Ring)
            }
            .padding(if (large) 9.dp else 5.dp)
    ) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(C.Bg).padding(3.dp).clip(CircleShape).background(C.Hole),
            contentAlignment = Alignment.Center,
        ) {
            if (img != null) {
                Image(img, contentDescription = "Foto de ${s.first}", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val ini = ((s.first.firstOrNull()?.toString() ?: "") + (s.last.firstOrNull()?.toString() ?: "")).uppercase()
                    Text(ini, color = Color(0xFFB9C8FF), fontWeight = FontWeight.Bold, fontSize = (size.value * 0.26f).sp)
                    if (large && size >= 220.dp) Text("Toca para hacer foto", color = C.Muted, fontSize = 13.sp)
                }
            }
        }
    }
}
