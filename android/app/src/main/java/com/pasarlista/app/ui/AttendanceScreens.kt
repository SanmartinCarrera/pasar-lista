package com.pasarlista.app.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
fun DaysScreen(vm: AppViewModel, s: Screen.Days) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("¿Qué día? (${s.month.trim().lowercase()})", color = C.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (s.days.isEmpty()) Text("Esta pestaña no tiene columnas de días.", color = C.Muted)
        LazyVerticalGrid(GridCells.Adaptive(76.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(s.days) { d ->
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(C.Card).border(1.dp, C.Line, RoundedCornerShape(14.dp))
                        .clickable { vm.open(s.list, d.col) }.padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(d.label, color = C.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun RoundButton(label: String, symbol: String, bg: Color, ink: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(bg).clickable(onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = label; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Text(symbol, color = ink, fontSize = 44.sp, fontWeight = FontWeight.Bold) }
        Text(label, color = C.Ink, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun AskScreen(vm: AppViewModel, onTakePhoto: (String) -> Unit) {
    val r = vm.run ?: return
    val idx = r.queue.getOrNull(r.pos) ?: return
    val s = r.students[idx]
    // Con el aviso de fotos visible queda poco alto: la foto se encoge para que no se corten los botones.
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val avatarSize = (maxHeight - 320.dp).coerceIn(150.dp, 260.dp)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (r.round == 1) "Pasando lista" else "Repaso ${r.round - 1} · los que faltaban", color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("${r.pos + 1} de ${r.queue.size}", color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(
            progress = { r.pos.toFloat() / r.queue.size },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).clip(RoundedCornerShape(5.dp)),
            color = C.Accent, trackColor = C.Hole,
        )
        Spacer(Modifier.weight(1f))
        Avatar(vm, s, avatarSize, large = true) { onTakePhoto(s.key) }
        Text(s.first, color = C.Ink, fontSize = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
        Text(s.last, color = C.Muted, fontSize = 17.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(56.dp)) {
            RoundButton("No está", "✕", C.No, Color.White) { vm.answer(false) }
            RoundButton("Está", "✓", C.Yes, C.YesInk) { vm.answer(true) }
        }
        TextButton(onClick = vm::undo, enabled = r.history.isNotEmpty()) { Text("↶ Deshacer el anterior", color = C.Accent, fontWeight = FontWeight.Bold) }
    }
    }
}

@Composable
fun DoneScreen(vm: AppViewModel) {
    val n = vm.toAsk().size
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("¿Has acabado?", color = C.Ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(
            if (n > 0) "Faltan $n. Si dices que no, vuelvo a preguntar solo por ellos." else "Están todos ✔",
            color = C.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(56.dp)) {
            RoundButton("No", "✕", C.No, Color.White) { vm.anotherRound() }
            RoundButton("Sí", "✓", C.Yes, C.YesInk) { vm.showSummary() }
        }
        TextButton(onClick = vm::undo) { Text("↶ Deshacer el anterior", color = C.Accent, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun SummaryScreen(vm: AppViewModel, onTakePhoto: (String) -> Unit) {
    val r = vm.run ?: return
    val st = r.students
    val sched = st.indices.filter { st[it].scheduled }
    val absent = sched.filter { !st[it].present }
    val others = st.indices.filter { !st[it].scheduled }
    val extra = others.count { st[it].present }
    val present = sched.size - absent.size + extra

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("$present / ${sched.size}", color = C.Ink, fontSize = 48.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text(
                (if (absent.isNotEmpty()) "Faltan ${absent.size}" else "Han venido todos 🎉") + (if (extra > 0) " · +$extra de otro día" else ""),
                color = C.Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
        items(absent, key = { "a$it" }) { i -> StudentRow(vm, i, "Ha llegado", false, onTakePhoto) }
        if (absent.isNotEmpty()) item {
            Button(
                onClick = vm::anotherRound, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = C.Blue),
            ) { Text("Repasar los que faltan", fontWeight = FontWeight.Bold) }
        }
        if (others.isNotEmpty()) {
            item { Text("No les toca hoy (${others.size}) · por si viene alguno a recuperar", color = C.Muted, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
            items(others, key = { "o$it" }) { i -> StudentRow(vm, i, "Ha venido", true, onTakePhoto) }
        }
        item {
            TextButton(onClick = vm::finish, modifier = Modifier.fillMaxWidth()) { Text("Terminar", color = C.Accent, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun StudentRow(vm: AppViewModel, i: Int, label: String, toggle: Boolean, onTakePhoto: (String) -> Unit) {
    val s = vm.run?.students?.getOrNull(i) ?: return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Card).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(vm, s, 52.dp, large = false) { onTakePhoto(s.key) }
        Column(Modifier.weight(1f)) {
            Text(s.first, color = C.Ink, fontWeight = FontWeight.Bold)
            Text(s.last, color = C.Muted, fontSize = 13.sp)
        }
        val on = toggle && s.present
        Text(
            if (on) "✓ Está" else label,
            color = if (on) C.Ink else C.YesInk, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (on) C.Ring else C.Yes)
                .clickable(role = Role.Button) { vm.mark(i, if (toggle) !s.present else true) }
                .semantics { contentDescription = (if (on) "Está" else label) + " " + s.first }
                .padding(14.dp, 8.dp),
        )
    }
}
