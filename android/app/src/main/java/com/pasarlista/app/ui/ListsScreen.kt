package com.pasarlista.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pasarlista.app.store.SavedList
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListsScreen(vm: AppViewModel, onPickExcel: () -> Unit) {
    var chooser by remember { mutableStateOf(false) }
    var linkDialog by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<SavedList?>(null) }
    var toSend by remember { mutableStateOf<SavedList?>(null) }
    val context = LocalContext.current
    var toReselect by remember { mutableStateOf<SavedList?>(null) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            val today = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es-ES")))
            Text(today.replaceFirstChar { it.uppercase() }, color = C.Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Mantén pulsada una lista para borrarla", color = C.Muted, fontSize = 14.sp)
        }
        item { AccountRow(vm) }
        if (vm.cards.isEmpty()) item { Text("Aún no tienes listas. Pulsa «Añadir lista».", color = C.Muted) }
        items(vm.cards, key = { it.list.id }) { c ->
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier.fillMaxWidth().clip(shape).background(C.Card)
                    .border(if (c.today != null) 2.dp else 1.dp, if (c.today != null) C.Accent else C.Line, shape)
                    .combinedClickable(
                        onClick = {
                            when {
                                c.badFile && c.list.type == SavedList.Type.EXCEL -> toReselect = c.list
                                c.error -> vm.retryLists()
                                c.today != null -> vm.open(c.list)
                                else -> vm.openDays(c.list)
                            }
                        },
                        onLongClick = { toDelete = c.list },
                        onLongClickLabel = "Borrar lista",
                    )
                    .padding(16.dp, 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.list.name, color = C.Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text(if (c.list.type == SavedList.Type.GOOGLE) "Hoja de Google" else "Excel del móvil", color = C.Muted, fontSize = 12.sp)
                        if (c.today != null) {
                            Text(c.status, color = Color(0xFF001A24), fontWeight = FontWeight.ExtraBold, fontSize = 12.sp,
                                modifier = Modifier.padding(top = 5.dp).clip(RoundedCornerShape(999.dp)).background(C.Accent).padding(10.dp, 3.dp))
                        } else Text(c.status, color = C.Muted, fontSize = 13.5.sp)
                    }
                    Text("›", color = C.Muted, fontSize = 26.sp)
                }
            }
            if (!c.badFile) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { vm.openPeople(c.list) }) {
                    Text("niños", color = C.Accent, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = { if (c.list.type == SavedList.Type.GOOGLE) vm.openSharing(c.list) else toSend = c.list }, enabled = !vm.busy) {
                    Text("compartir", color = C.Accent, fontWeight = FontWeight.Bold)
                }
                if (c.today != null) TextButton(onClick = { vm.openDays(c.list) }) {
                    Text("otro día", color = C.Accent, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Button(
                onClick = { chooser = true }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = Color(0xFF001A24)),
            ) { Text(if (vm.busy) "Comprobando la hoja…" else "＋ Añadir lista", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        }
    }

    if (chooser) AlertDialog(
        onDismissRequest = { chooser = false },
        title = { Text("Añadir lista") },
        text = {
            Column {
                val wide = Modifier.fillMaxWidth()
                TextButton(onClick = { chooser = false; vm.startCreate() }, modifier = wide) { Text("Crear desde cero", fontSize = 17.sp) }
                TextButton(onClick = { chooser = false; linkDialog = true }, modifier = wide) { Text("Enlace de Google Sheets", fontSize = 17.sp) }
                TextButton(onClick = { chooser = false; vm.reselectId = null; onPickExcel() }, modifier = wide) { Text("Excel del móvil", fontSize = 17.sp) }
            }
        },
        confirmButton = { TextButton(onClick = { chooser = false }) { Text("Cancelar", color = C.Muted) } },
    )

    if (linkDialog) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { linkDialog = false },
            title = { Text("Enlace de la hoja") },
            text = {
                OutlinedTextField(url, { url = it }, singleLine = true, placeholder = { Text("https://docs.google.com/spreadsheets/d/…") })
            },
            confirmButton = { TextButton(onClick = { linkDialog = false; vm.addGoogle(url) }, enabled = url.isNotBlank()) { Text("Añadir") } },
            dismissButton = { TextButton(onClick = { linkDialog = false }) { Text("Cancelar") } },
        )
    }

    toDelete?.let { l ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar «${l.name}»?") },
            text = { Text("Solo se quita de la app. La hoja o el Excel no se tocan.") },
            confirmButton = { TextButton(onClick = { toDelete = null; vm.remove(l) }) { Text("Borrar", color = C.No) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } },
        )
    }

    toSend?.let { l ->
        AlertDialog(
            onDismissRequest = { toSend = null },
            title = { Text("Enviar una copia de «${l.name}»") },
            text = { Text("Se envía el Excel con los nombres y la asistencia de los niños. Es una copia: lo que marque la otra persona no te llegará a ti. Para pasar lista entre varios, usa una hoja de Google.") },
            confirmButton = { TextButton(onClick = { toSend = null; vm.copyToSend(l) { uri -> sendExcelFile(context, vm, uri) } }) { Text("Elegir a quién") } },
            dismissButton = { TextButton(onClick = { toSend = null }) { Text("Cancelar") } },
        )
    }

    toReselect?.let { l ->
        AlertDialog(
            onDismissRequest = { toReselect = null },
            title = { Text("No encuentro el Excel") },
            text = { Text("¿Quieres volver a elegir el archivo de «${l.name}»?") },
            confirmButton = { TextButton(onClick = { toReselect = null; vm.reselectId = l.id; onPickExcel() }) { Text("Elegir archivo") } },
            dismissButton = { TextButton(onClick = { toReselect = null }) { Text("Cancelar") } },
        )
    }
}
