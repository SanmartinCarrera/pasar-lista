package com.pasarlista.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pasarlista.app.logic.ChildRecord
import com.pasarlista.app.logic.EditableSource
import com.pasarlista.app.logic.Field
import com.pasarlista.app.logic.FieldType
import com.pasarlista.app.logic.RecordBook
import com.pasarlista.app.logic.RecordService
import com.pasarlista.app.logic.SheetDate
import com.pasarlista.app.logic.Student
import com.pasarlista.app.logic.normalize
import com.pasarlista.app.logic.phoneNumbers
import com.pasarlista.app.store.SavedList
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.coroutines.cancellation.CancellationException

/** Los niños de una lista y la ficha abierta. */
class ListPeople(
    private val vm: AppViewModel,
    private val source: (SavedList) -> EditableSource,
    private val onRenamed: suspend (String, String) -> Unit,
) {
    var book by mutableStateOf<RecordBook?>(null)
        private set
    var search by mutableStateOf("")
    var record by mutableStateOf<ChildRecord?>(null)
        private set
    /** Cambios sin guardar: id de la columna → texto nuevo. */
    val edits = mutableStateMapOf<String, String>()
    var askDiscard by mutableStateOf(false)

    suspend fun load(list: SavedList) {
        book = null; search = ""; close()
        book = RecordService(source(list), list.course).load()
    }

    fun open(list: SavedList, r: ChildRecord) { edits.clear(); record = r; vm.error = null; vm.screen = Screen.Record(list) }
    fun close() { record = null; edits.clear(); askDiscard = false }

    fun text(f: Field) = edits[f.id] ?: f.value

    fun set(f: Field, text: String) {
        if (text == f.value) edits.remove(f.id) else edits[f.id] = text
        // Cinturón nuevo: se apunta la fecha de hoy (se puede corregir)
        if (f.type == FieldType.BELT) record?.fields?.find { it.type == FieldType.BELT_DATE && it.editable }?.let { d ->
            if (f.id in edits) set(d, SheetDate.of(LocalDate.now()).toString()) else edits.remove(d.id)
        }
    }

    fun save(list: SavedList) {
        val r = record ?: return
        if (vm.busy) return
        val changes = edits.toMap()
        vm.busy = true
        vm.error = null
        Background.pending++
        Background.scope.launch {
            try {
                Background.listLocks.of(list.id).withLock {
                    val service = RecordService(source(list), list.course)
                    val key = service.save(r, changes)
                    edits.clear()
                    try {
                        val b = service.load()
                        book = b
                        // Si mientras tanto salió de la ficha, no volver a abrirla
                        if (record === r) record = b.records.find { it.key == key }
                        if (key != r.key) onRenamed(r.key, key)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        vm.error = "Guardado, pero no se pudo actualizar la pantalla. Vuelve a abrir la lista."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.error = friendlyMessage(e)
            } finally {
                vm.busy = false
                Background.pending--
            }
        }
    }
}

private val Dark = Color(0xFF001A24)

@Composable
fun PeopleScreen(vm: AppViewModel, list: SavedList) {
    val p = vm.people
    val book = p.book ?: return
    val wanted = normalize(p.search)
    val shown = book.records.filter { r -> wanted.split(' ').all { it in normalize(r.first + " " + r.last) } }
    Column(Modifier.fillMaxSize().imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(p.search, { p.search = it }, label = { Text("Buscar") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (shown.isEmpty()) item { Text("No hay ningún niño con ese nombre.", color = C.Muted) }
            items(shown) { r ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Card)
                        .clickable(onClickLabel = "Abrir ficha", role = Role.Button) { p.open(list, r) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val belt = r.fields.find { it.type == FieldType.BELT }?.value.orEmpty()
                    Avatar(vm, Student(0, r.first, r.last, r.key, present = false, scheduled = true, beltName = ""), 44.dp, large = false,
                        belt = book.belts[normalize(belt)], label = "Abrir ficha") { p.open(list, r) }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(r.first, color = C.Ink, fontWeight = FontWeight.Bold)
                        Text(r.last + if (r.active) "" else " · de baja", color = C.Muted, fontSize = 13.sp)
                    }
                    Text("›", color = C.Muted, fontSize = 24.sp)
                }
            }
        }
        if (list.course != null && !book.readOnly) OutlinedButton(onClick = { vm.openEditor(list) }, modifier = Modifier.fillMaxWidth()) {
            Text("Añadir o dar de baja", color = C.Accent, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun RecordScreen(vm: AppViewModel, list: SavedList) {
    val p = vm.people
    val r = p.record ?: return
    val book = p.book ?: return
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(listOf(r.first, r.last).filter { it.isNotEmpty() }.joinToString(" "), color = C.Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                if (!r.active) Text("De baja", color = C.Muted)
                if (book.readOnly) Text("No quedan meses de este curso: solo se puede consultar.", color = C.Muted, fontSize = 14.sp)
            }
            items(r.fields, key = { it.id }) { f -> FieldRow(vm, f, book.beltNames) }
            if (r.weights.size > 1) item {
                Text("Peso: " + r.weights.joinToString(" · ") { (m, w) -> "$m $w" }, color = C.Muted, fontSize = 14.sp)
            }
        }
        if (!book.readOnly) Button(
            onClick = { confirm = true }, enabled = !vm.busy && p.edits.isNotEmpty(), modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = Dark),
        ) { Text(if (vm.busy) "Guardando…" else "Guardar", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("¿Guardar los cambios?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val changed = r.fields.filter { it.id in p.edits }
                changed.forEach { f -> Text("${f.label}: ${f.value.ifBlank { "(vacío)" }} → ${p.text(f).ifBlank { "(vacío)" }}") }
                val month = book.month.lowercase()
                val belt = changed.any { it.type == FieldType.BELT || it.type == FieldType.BELT_DATE }
                val rest = changed.any { it.type != FieldType.BELT && it.type != FieldType.BELT_DATE }
                Text(listOfNotNull("El cinturón se apunta en $month.".takeIf { belt }, "Lo demás cambia en $month y los meses siguientes.".takeIf { belt && rest },
                    "Cambia en $month y los meses siguientes.".takeIf { !belt }).joinToString(" "), color = C.Muted, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { confirm = false; p.save(list) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
    )
    if (p.askDiscard) AlertDialog(
        onDismissRequest = { p.askDiscard = false },
        title = { Text("¿Salir sin guardar?") },
        text = { Text("Se pierden los cambios de esta ficha.") },
        confirmButton = { TextButton(onClick = { vm.closeRecord() }) { Text("Salir", color = C.No) } },
        dismissButton = { TextButton(onClick = { p.askDiscard = false }) { Text("Seguir editando") } },
    )
}

@Composable
private fun FieldRow(vm: AppViewModel, f: Field, beltNames: List<String>) {
    val p = vm.people
    val text = p.text(f)
    val enabled = f.editable && !vm.busy
    Column {
        when {
            !f.editable -> ReadOnly(f.label, text)
            f.type == FieldType.BELT -> Picker(f.label, text, enabled) { close ->
                AlertDialog(
                    onDismissRequest = close, title = { Text("Cinturón") },
                    text = {
                        LazyColumn {
                            items(listOf("") + beltNames) { b ->
                                Text(b.ifEmpty { "Sin apuntar" }.replaceFirstChar { it.uppercase() }, color = if (b == text) C.Accent else C.Ink, fontSize = 17.sp,
                                    modifier = Modifier.fillMaxWidth().clickable { p.set(f, b); close() }.padding(vertical = 10.dp))
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = close) { Text("Cerrar") } },
                )
            }
            f.type == FieldType.DATE || f.type == FieldType.BELT_DATE -> Picker(f.label, text, enabled) { close -> DateDialog(text, { p.set(f, it) }, close) }
            else -> OutlinedTextField(
                text, { p.set(f, it) }, label = { Text(f.label) }, singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = when (f.type) { FieldType.PHONE -> KeyboardType.Phone; FieldType.WEIGHT -> KeyboardType.Decimal; else -> KeyboardType.Text },
                    capitalization = if (f.type == FieldType.TEXT) KeyboardCapitalization.Words else KeyboardCapitalization.None,
                ),
            )
        }
        if (f.from != null && f.id !in p.edits) Text("Apuntado en ${f.from}", color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
        if (f.type == FieldType.WEIGHT && '/' in text) Text("La hoja lo guardó como una fecha. Escribe el peso para arreglarlo.", color = Color(0xFFFF8FB3), fontSize = 13.sp)
        if (f.type == FieldType.PHONE) CallButtons(vm, text)
    }
}

@Composable
private fun CallButtons(vm: AppViewModel, text: String) {
    val context = LocalContext.current
    val numbers = phoneNumbers(text)
    if (numbers.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        numbers.take(2).forEach { n ->
            TextButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)))
                } catch (e: ActivityNotFoundException) {
                    vm.error = "Este móvil no puede llamar."
                }
            }) { Text("Llamar al $n", color = C.Accent, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun ReadOnly(label: String, text: String) = Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
    Text(label, color = C.Muted, fontSize = 12.sp)
    Text(text.ifBlank { "—" }, color = C.Ink, fontSize = 16.sp)
}

/** Un dato que se elige en una ventana (cinturón o fecha). */
@Composable
private fun Picker(label: String, text: String, enabled: Boolean, dialog: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).border(1.dp, C.Muted, shape).clickable(enabled, role = Role.DropdownList) { open = true }.padding(16.dp, 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = C.Muted, fontSize = 12.sp)
            Text(text.ifBlank { "Elegir" }.replaceFirstChar { it.uppercase() }, color = if (text.isBlank()) C.Muted else C.Ink, fontSize = 16.sp)
        }
        Text("▾", color = C.Accent, fontSize = 18.sp)
    }
    if (open) dialog { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(text: String, onPick: (String) -> Unit, close: () -> Unit) {
    val start = SheetDate.parse(text)?.date
    val state = rememberDatePickerState(
        initialSelectedDateMillis = start?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        yearRange = 1950..LocalDate.now().year + 1,
    )
    DatePickerDialog(
        onDismissRequest = close,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(SheetDate.of(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()).toString()) }
                close()
            }) { Text("Aceptar") }
        },
        dismissButton = {
            TextButton(onClick = { onPick(""); close() }) { Text("Quitar", color = C.No) }
            TextButton(onClick = close) { Text("Cancelar") }
        },
    ) { DatePicker(state) }
}
