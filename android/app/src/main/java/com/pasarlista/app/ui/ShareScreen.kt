package com.pasarlista.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pasarlista.app.google.Access
import com.pasarlista.app.google.Person
import com.pasarlista.app.google.SheetAccess
import com.pasarlista.app.google.SheetSharing
import com.pasarlista.app.google.SheetsJson
import com.pasarlista.app.google.isEmail
import com.pasarlista.app.store.SavedList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** Estado de la pantalla «Compartir» de una hoja de Google. */
class ListSharing(private val vm: AppViewModel, private val scope: CoroutineScope, private val sharing: SheetSharing) {
    var access by mutableStateOf<SheetAccess?>(null)
        private set
    var email by mutableStateOf("")
    var canEdit by mutableStateOf(true)
    /** Correo al que se acaba de dar acceso: se ofrece mandarle el enlace. */
    var invited by mutableStateOf<String?>(null)

    private fun id(list: SavedList) = SheetsJson.spreadsheetId(list.ref)!!

    suspend fun load(list: SavedList) {
        access = null; email = ""; canEdit = true; invited = null
        access = sharing.load(id(list))
    }

    /** ¿Ya tiene acceso la persona del formulario? (entonces se cambia tocándola en la lista) */
    val already get() = access?.people?.any { it.email.equals(email.trim(), ignoreCase = true) } == true

    fun invite(list: SavedList) {
        val to = email.trim()
        change(list, { sharing.invite(id(list), to, if (canEdit) Access.EDIT else Access.VIEW) }) { email = ""; invited = to }
    }

    fun setAccess(list: SavedList, p: Person, access: Access) = change(list, { sharing.change(id(list), p, access) })
    fun remove(list: SavedList, p: Person) = change(list, { sharing.remove(id(list), p) })

    private fun change(list: SavedList, action: suspend () -> Unit, done: () -> Unit = {}) {
        if (vm.busy) return
        vm.busy = true
        vm.error = null
        scope.launch {
            try {
                action()
                done()
                try {
                    access = sharing.load(id(list))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    vm.error = "Hecho, pero no se pudo actualizar la pantalla. Vuelve a abrirla."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.error = friendlyMessage(e)
            } finally {
                vm.busy = false
            }
        }
    }
}

private fun accessText(a: Access) = when (a) {
    Access.OWNER -> "Dueño de la hoja"
    Access.EDIT -> "Puede pasar lista"
    Access.VIEW -> "Solo ver"
}

@Composable
fun ShareScreen(vm: AppViewModel, list: SavedList) {
    val sh = vm.sharing
    val access = sh.access ?: return
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Person?>(null) }
    val sendLink = { sendText(context, vm, "Te comparto la lista «${list.name}». Ábrela en la app Pasar lista, en Añadir lista → Enlace de Google Sheets:\n${list.ref}") }

    if (!access.canShare) {
        Text("Esta hoja no te deja compartirla. Pídeselo a su dueño.", color = C.Ink, fontSize = 17.sp)
        return
    }
    LazyColumn(Modifier.fillMaxSize().imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(sh.email, { sh.email = it }, label = { Text("Correo de Google de la persona") }, singleLine = true, enabled = !vm.busy,
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Option("Puede pasar lista", sh.canEdit, Modifier.weight(1f)) { sh.canEdit = true }
                    Option("Solo ver", !sh.canEdit, Modifier.weight(1f)) { sh.canEdit = false }
                }
                if (sh.already) Text("Ya tiene acceso. Tócalo abajo para cambiarlo.", color = Color(0xFFFF8FB3), fontSize = 14.sp)
                Button(
                    onClick = { confirm = true }, enabled = !vm.busy && isEmail(sh.email) && !sh.already, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = Color(0xFF001A24)),
                ) { Text(if (vm.busy) "Un momento…" else "Dar acceso", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
                OutlinedButton(onClick = sendLink, modifier = Modifier.fillMaxWidth()) { Text("Enviar el enlace", color = C.Accent, fontWeight = FontWeight.Bold) }
                Text((if (access.people.any { it.anyone }) "⚠ Ahora cualquiera con el enlace puede abrir la hoja (míralo abajo)."
                    else "El enlace solo lo puede abrir quien tenga acceso.") + " Las fotos no se comparten.", color = C.Muted, fontSize = 13.sp)
                Text("Tienen acceso", color = C.Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        items(access.people, key = { it.id }) { p ->
            val fixed = p.access == Access.OWNER
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (p.anyone) Color(0x14FF2D75) else C.Card)
                    .clickable(enabled = !fixed && !vm.busy, onClickLabel = "Cambiar acceso", role = Role.Button) { selected = p }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text((if (p.anyone) "⚠ " else "") + p.name, color = C.Ink, fontWeight = FontWeight.Bold)
                    if (p.email != null && p.email != p.name) Text(p.email, color = C.Muted, fontSize = 13.sp)
                    Text(accessText(p.access), color = C.Muted, fontSize = 13.sp)
                }
                if (!fixed) Text("›", color = C.Muted, fontSize = 24.sp)
            }
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("¿Dar acceso a ${sh.email.trim()}?") },
        text = {
            Text("Podrá ver los nombres y la asistencia de los niños de «${list.name}»" +
                (if (sh.canEdit) ", y cambiarlos." else ".") + " Comprueba que el correo está bien. Google le avisará por correo.")
        },
        confirmButton = { TextButton(onClick = { confirm = false; sh.invite(list) }) { Text("Dar acceso") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
    )
    selected?.let { p ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(p.name) },
            text = {
                Column {
                    val wide = Modifier.fillMaxWidth()
                    if (p.anyone) Text("Cualquiera que tenga el enlace puede abrir esta hoja, con los datos de los niños. Lo más seguro es quitarlo y dar acceso solo a personas concretas.")
                    else {
                        val other = if (p.access == Access.EDIT) Access.VIEW else Access.EDIT
                        Text("Ahora: ${accessText(p.access).lowercase()}.")
                        TextButton(onClick = { selected = null; sh.setAccess(list, p, other) }, modifier = wide) { Text("Cambiar a «${accessText(other)}»", fontSize = 16.sp) }
                    }
                    TextButton(onClick = { selected = null; sh.remove(list, p) }, modifier = wide) { Text("Quitar el acceso", color = C.No, fontSize = 16.sp) }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Cancelar", color = C.Muted) } },
        )
    }
    sh.invited?.let { email ->
        AlertDialog(
            onDismissRequest = { sh.invited = null },
            title = { Text("Ya tiene acceso") },
            text = { Text("¿Le mandas el enlace a $email para que lo añada en su app?") },
            confirmButton = { TextButton(onClick = { sh.invited = null; sendLink() }) { Text("Enviar enlace") } },
            dismissButton = { TextButton(onClick = { sh.invited = null }) { Text("Ahora no") } },
        )
    }
}

@Composable
private fun Option(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Text((if (selected) "✓ " else "") + text, color = C.Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = modifier.clip(shape).background(C.Card).border(if (selected) 2.dp else 1.dp, if (selected) C.Accent else C.Line, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(12.dp))
}

// ───────── Menú de compartir de Android ─────────

private fun send(context: Context, vm: AppViewModel, intent: Intent) = try {
    context.startActivity(Intent.createChooser(intent, null))
} catch (e: ActivityNotFoundException) {
    vm.error = "No hay ninguna app para enviarlo."
}

private fun sendText(context: Context, vm: AppViewModel, text: String) =
    send(context, vm, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))

fun sendExcelFile(context: Context, vm: AppViewModel, uri: Uri) = send(context, vm, Intent(Intent.ACTION_SEND).apply {
    type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newRawUri(null, uri)   // para que la app elegida pueda leerlo
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
})
