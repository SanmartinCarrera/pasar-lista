package com.pasarlista.app.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pasarlista.app.R
import java.time.LocalDate

private val DAY_NAMES = mapOf('L' to "Lunes", 'M' to "Martes", 'X' to "Miércoles", 'J' to "Jueves", 'V' to "Viernes", 'S' to "Sábado", 'D' to "Domingo")

/** "V 20" → "Viernes 20" */
fun dayName(label: String): String {
    val m = Regex("^([LMXJVSD])\\s*(\\d+)").find(label) ?: return label
    return DAY_NAMES.getValue(m.groupValues[1][0]) + " " + m.groupValues[2]
}

@Composable
fun App(vm: AppViewModel, onTakePhoto: (String) -> Unit, onPickExcel: () -> Unit, onCreateExcel: (String) -> Unit) {
    BackHandler(enabled = vm.screen != Screen.Lists) { vm.back() }
    // Salir de la app con marcas sin guardar: avisar en vez de cerrar.
    BackHandler(enabled = vm.screen == Screen.Lists && vm.pending > 0) { vm.waitToLeave = true }
    LaunchedEffect(vm.pending) { if (vm.pending == 0) vm.waitToLeave = false }
    if (vm.waitToLeave) {
        AlertDialog(
            onDismissRequest = { vm.waitToLeave = false },
            text = { Text("Guardando… espera un momento") },
            confirmButton = { TextButton(onClick = { vm.waitToLeave = false }) { Text("Vale") } },
        )
    }
    Column(Modifier.fillMaxSize().background(C.Bg).navigationBarsPadding()) {
        Header(vm)
        vm.error?.let { msg ->
            Text(
                "⚠ $msg",
                color = Color(0xFFFF8FB3),
                modifier = Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 0.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color(0x14FF2D75))
                    .border(1.dp, C.No, RoundedCornerShape(12.dp))
                    .clickable { vm.error = null }.padding(12.dp),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) {
            when (val s = vm.screen) {
                Screen.Lists -> ListsScreen(vm, onPickExcel)
                Screen.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = C.Accent) }
                is Screen.Days -> DaysScreen(vm, s)
                Screen.Ask -> AskScreen(vm, onTakePhoto)
                Screen.Done -> DoneScreen(vm)
                Screen.Summary -> SummaryScreen(vm, onTakePhoto)
                Screen.Welcome -> WelcomeScreen(vm)
                Screen.Create -> CreateScreen(vm, onTakePhoto, onCreateExcel)
                is Screen.People -> PeopleScreen(vm, s.list)
                is Screen.Record -> RecordScreen(vm, s.list)
                is Screen.Share -> ShareScreen(vm, s.list)
                is Screen.Edit -> EditScreen(vm, s.list, onTakePhoto)
            }
        }
    }
}

@Composable
private fun Header(vm: AppViewModel) {
    val r = vm.run
    val (title, sub) = when (val s = vm.screen) {
        Screen.Lists, Screen.Loading, Screen.Welcome -> if (r == null) "Pasar lista" to "" else r.list.name to ""
        is Screen.Days -> s.list.name to "¿Qué día?"
        Screen.Create -> "Lista nueva" to "Paso ${vm.editor.draft.step} de 3 · " + listOf("días", "meses", "niños")[vm.editor.draft.step - 1]
        is Screen.Edit -> s.list.name to "Editar niños"
        is Screen.Share -> s.list.name to "Compartir"
        is Screen.People -> s.list.name to "Niños"
        is Screen.Record -> s.list.name to "Ficha"
        else -> (r?.list?.name ?: "") to (r?.let { dayName(it.day.label) + if (it.day.day == LocalDate.now().dayOfMonth) " · hoy" else "" } ?: "")
    }
    Row(
        Modifier.fillMaxWidth().background(C.Header).statusBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (vm.screen != Screen.Lists && vm.screen != Screen.Welcome) {
            TextButton(onClick = vm::back, modifier = Modifier.semantics { contentDescription = "Volver" }) { Text("‹", color = Color.White, fontSize = 30.sp) }
        }
        Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(40.dp, 35.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = Color.White.copy(alpha = .88f), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        val sync = if (vm.pending > 0) "Guardando…" else if (r != null && vm.screen != Screen.Lists) "✓ Guardado" else ""
        Text(sync, color = Color.White.copy(alpha = .9f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
