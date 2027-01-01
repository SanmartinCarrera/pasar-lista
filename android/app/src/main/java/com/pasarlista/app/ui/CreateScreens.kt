package com.pasarlista.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pasarlista.app.logic.BELTS
import com.pasarlista.app.logic.Belt
import com.pasarlista.app.logic.COURSE_MONTHS
import com.pasarlista.app.logic.MONTHS
import com.pasarlista.app.logic.Student
import com.pasarlista.app.logic.WEEK
import com.pasarlista.app.logic.normalize
import com.pasarlista.app.logic.titleCase
import com.pasarlista.app.logic.yearOf
import com.pasarlista.app.store.SavedList

private val Dark = Color(0xFF001A24)

fun courseName(course: Int) = "Curso $course-${"%02d".format((course + 1) % 100)}"
private fun monthName(m: Int) = MONTHS[m - 1].lowercase()

@Composable
fun CreateScreen(vm: AppViewModel, onTakePhoto: (String) -> Unit, onCreateExcel: (String) -> Unit) {
    when (vm.editor.draft.step) {
        1 -> DaysStep(vm)
        2 -> MonthsStep(vm)
        else -> StudentsStep(vm, onTakePhoto, onCreateExcel)
    }
}

// ───────── Paso 1: nombre, días y dónde se guarda ─────────

@Composable
private fun DaysStep(vm: AppViewModel) {
    val ed = vm.editor
    val d = ed.draft
    var askReset by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            d.name, { ed.update(d.copy(name = it.take(80))) }, label = { Text("Nombre de la lista") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        )
        Label("¿Qué días hay clase?")
        DayChips(WEEK.toList(), d.days, ed::toggleDay)
        Label("¿Dónde la guardo?")
        Place("Hoja de Google", "En tu Drive. Se puede compartir.", d.google) { ed.update(d.copy(google = true)) }
        Place("Excel en el móvil", "Sin internet ni cuenta de Google.", !d.google) { ed.update(d.copy(google = false)) }
        MainButton("Siguiente", enabled = d.readyDays) { ed.update(d.copy(step = 2)) }
        if (d.name.isNotEmpty() || d.students.isNotEmpty()) {
            TextButton(onClick = { askReset = true }, modifier = Modifier.fillMaxWidth()) { Text("Vaciar y empezar de nuevo", color = C.Muted) }
        }
    }
    if (askReset) AlertDialog(
        onDismissRequest = { askReset = false },
        title = { Text("¿Empezar de nuevo?") },
        text = { Text("Se borra lo que llevas escrito de esta lista" + if (d.students.isEmpty()) "." else ", con sus niños (${d.students.size}).") },
        confirmButton = { TextButton(onClick = { askReset = false; ed.startOver() }) { Text("Vaciar", color = C.No) } },
        dismissButton = { TextButton(onClick = { askReset = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun Place(title: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(C.Card)
            .border(if (selected) 2.dp else 1.dp, if (selected) C.Accent else C.Line, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(14.dp),
    ) {
        Text((if (selected) "✓ " else "") + title, color = C.Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(sub, color = C.Muted, fontSize = 13.sp)
    }
}

// ───────── Paso 2: curso y meses ─────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthsStep(vm: AppViewModel) {
    val ed = vm.editor
    val d = ed.draft
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { ed.update(d.copy(course = d.course - 1)) }, modifier = Modifier.semantics { contentDescription = "Curso anterior" }) { Text("‹", fontSize = 28.sp) }
            Text(courseName(d.course), color = C.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { ed.update(d.copy(course = d.course + 1)) }, modifier = Modifier.semantics { contentDescription = "Curso siguiente" }) { Text("›", fontSize = 28.sp) }
        }
        Label("¿Qué meses hay actividad?")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            COURSE_MONTHS.forEach { m ->
                Chip(monthName(m).replaceFirstChar { it.uppercase() }, m in d.months, monthName(m)) { ed.toggleMonth(m) }
            }
        }
        val months = COURSE_MONTHS.filter { it in d.months }
        if (months.isNotEmpty()) {
            fun full(m: Int) = "${monthName(m)} de ${yearOf(d.course, m)}"
            Text(if (months.size == 1) "Solo ${full(months[0])}." else "${months.size} meses, de ${full(months.first())} a ${full(months.last())}.",
                color = C.Muted, fontSize = 14.sp)
        }
        MainButton("Siguiente", enabled = d.readyMonths) { ed.update(d.copy(step = 3)) }
    }
}

// ───────── Paso 3: niños ─────────

@Composable
private fun StudentsStep(vm: AppViewModel, onTakePhoto: (String) -> Unit, onCreateExcel: (String) -> Unit) {
    val ed = vm.editor
    val d = ed.draft
    Column(Modifier.fillMaxSize().imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                StudentFields(ed.form, d.days, BELTS, if (ed.form.editing != null) "Guardar cambios" else "Añadir niño", !vm.busy) { ed.submitToDraft() }
            }
            if (d.students.isNotEmpty()) item { Label("Añadidos (${d.students.size}) · toca el círculo para hacer la foto") }
            items(d.students.asReversed(), key = { it.key }) { s ->
                PersonRow(vm, titleCase(s.first), titleCase(s.last), s.key, BELTS[s.belt], s.days, onTakePhoto) {
                    TextButton(onClick = { ed.form.fill(s) }, enabled = !vm.busy,
                        modifier = Modifier.semantics { contentDescription = "Corregir a ${s.first}" }) { Text("Editar", color = C.Accent) }
                    TextButton(onClick = { ed.removeFromDraft(s) }, enabled = !vm.busy,
                        modifier = Modifier.semantics { contentDescription = "Quitar a ${s.first}" }) { Text("✕", color = C.No) }
                }
            }
        }
        MainButton(if (vm.busy) "Creando la lista…" else "Crear lista", enabled = !vm.busy && (d.students.isNotEmpty() || !ed.form.isBlank)) {
            if (ed.readyToCreate()) if (d.google) vm.createInGoogle() else onCreateExcel(d.name.trim())
        }
    }
}

// ───────── Editar niños de una lista creada con la app ─────────

@Composable
fun EditScreen(vm: AppViewModel, list: SavedList, onTakePhoto: (String) -> Unit) {
    val ed = vm.editor
    val roster = ed.roster ?: return
    var toLeave by remember { mutableStateOf<Pair<String, String>?>(null) }   // clave y nombre
    val belts = roster.belts.mapKeys { it.key.lowercase() }
    LazyColumn(Modifier.fillMaxSize().imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { StudentFields(ed.form, roster.days, belts, if (vm.busy) "Guardando…" else "Añadir niño", !vm.busy) { ed.add(list) } }
        item { Text("Los cambios valen desde este mes. Los meses pasados no se tocan.", color = C.Muted, fontSize = 13.sp) }
        item { Label("Niños (${roster.students.count { it.active }})") }
        // Sin `key`: en una hoja editada a mano puede haber nombres repetidos
        items(roster.students.filter { it.active }) { s ->
            PersonRow(vm, s.first, s.last, s.key, roster.belts[normalize(s.belt)], s.days, onTakePhoto) {
                TextButton(onClick = { toLeave = s.key to s.first }, enabled = !vm.busy,
                    modifier = Modifier.semantics { contentDescription = "Dar de baja a ${s.first}" }) { Text("Baja", color = C.No) }
            }
        }
        val gone = roster.students.filterNot { it.active }
        if (gone.isNotEmpty()) item { Label("De baja (${gone.size})") }
        items(gone) { s ->
            PersonRow(vm, s.first, s.last, s.key, roster.belts[normalize(s.belt)], s.days, onTakePhoto) {
                TextButton(onClick = { ed.setActive(list, s.key, true) }, enabled = !vm.busy,
                    modifier = Modifier.semantics { contentDescription = "Volver a dar de alta a ${s.first}" }) { Text("Dar de alta", color = C.Accent) }
            }
        }
    }
    toLeave?.let { (key, name) ->
        AlertDialog(
            onDismissRequest = { toLeave = null },
            title = { Text("¿Dar de baja a $name?") },
            text = { Text("Dejará de salir al pasar lista desde este mes. Su asistencia se conserva y puedes volver a darle de alta.") },
            confirmButton = { TextButton(onClick = { toLeave = null; ed.setActive(list, key, false) }) { Text("Dar de baja", color = C.No) } },
            dismissButton = { TextButton(onClick = { toLeave = null }) { Text("Cancelar") } },
        )
    }
}

// ───────── Piezas comunes ─────────

@Composable
private fun StudentFields(f: StudentForm, classDays: List<Char>, belts: Map<String, Belt>, button: String, enabled: Boolean, onSubmit: () -> Unit) {
    var pickBelt by remember { mutableStateOf(false) }
    val firstField = remember { FocusRequester() }
    val lastField = remember { FocusRequester() }
    val submit = { onSubmit(); if (f.problem == null) firstField.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(f.first, { f.first = it; f.problem = null }, label = { Text("Nombre *") }, singleLine = true, enabled = enabled,
            modifier = Modifier.fillMaxWidth().focusRequester(firstField),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { lastField.requestFocus() }))
        OutlinedTextField(f.last, { f.last = it; f.problem = null }, label = { Text("Apellidos *") }, singleLine = true, enabled = enabled,
            modifier = Modifier.fillMaxWidth().focusRequester(lastField),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Cinturón (opcional)", color = C.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { pickBelt = true }, enabled = enabled) { Text(f.belt.ifEmpty { "Elegir" }, color = C.Accent) }
        }
        if (classDays.size > 1) {
            Text("Días que viene (opcional; sin marcar, todos)", color = C.Muted, fontSize = 13.sp)
            DayChips(classDays, f.days) { d -> if (enabled) f.days = if (d in f.days) f.days - d else f.days + d }
        }
        f.problem?.let { Text(it, color = Color(0xFFFF8FB3), fontSize = 14.sp) }
        OutlinedButton(onClick = submit, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(button, color = C.Accent, fontWeight = FontWeight.Bold) }
    }
    if (pickBelt) AlertDialog(
        onDismissRequest = { pickBelt = false },
        title = { Text("Cinturón") },
        text = {
            LazyColumn {
                items(listOf("") + belts.keys) { b ->
                    Text(b.ifEmpty { "Sin cinturón" }.replaceFirstChar { it.uppercase() }, color = if (b == f.belt) C.Accent else C.Ink, fontSize = 17.sp,
                        modifier = Modifier.fillMaxWidth().clickable { f.belt = b; pickBelt = false }.padding(vertical = 10.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { pickBelt = false }) { Text("Cerrar") } },
    )
}

@Composable
private fun PersonRow(
    vm: AppViewModel, first: String, last: String, key: String, belt: Belt?, days: List<Char>,
    onTakePhoto: (String) -> Unit, actions: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Card).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(vm, Student(0, first, last, key, present = false, scheduled = true, beltName = ""), 48.dp, large = false, belt = belt) { onTakePhoto(key) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(first, color = C.Ink, fontWeight = FontWeight.Bold)
            Text(last + if (days.isEmpty()) "" else " · " + days.joinToString("-"), color = C.Muted, fontSize = 13.sp)
        }
        actions()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayChips(days: List<Char>, selected: List<Char>, onToggle: (Char) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEach { d -> Chip(d.toString(), d in selected, dayName("$d 1").substringBefore(' ')) { onToggle(d) } }
    }

@Composable
private fun Chip(text: String, on: Boolean, description: String, onClick: () -> Unit) = Text(
    text, color = if (on) Dark else C.Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp,
    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) C.Accent else C.Card)
        .border(1.dp, if (on) C.Accent else C.Line, RoundedCornerShape(12.dp))
        .toggleable(on, role = Role.Checkbox) { onClick() }
        .semantics { contentDescription = description }.padding(horizontal = 15.dp, vertical = 12.dp),
)

@Composable
private fun Label(text: String) = Text(text, color = C.Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)

@Composable
private fun MainButton(text: String, enabled: Boolean, onClick: () -> Unit) = Button(
    onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(),
    colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = Dark),
) { Text(text, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
