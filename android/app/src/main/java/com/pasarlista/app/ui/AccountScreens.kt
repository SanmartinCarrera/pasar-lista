package com.pasarlista.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pasarlista.app.R
import com.pasarlista.app.google.AccountState

/** Primera vez que se abre la app. */
@Composable
fun WelcomeScreen(vm: AppViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(110.dp, 96.dp).clip(RoundedCornerShape(20.dp)))
        Text("Conecta tu cuenta de Google", color = C.Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Así puedes usar tus hojas de Google y guardar las fotos en tu Drive.", color = C.Muted, fontSize = 16.sp, textAlign = TextAlign.Center)
        Button(
            onClick = { vm.connect(chooseAccount = true) }, enabled = !vm.connecting, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = C.Accent, contentColor = Color(0xFF001A24)),
        ) { Text(if (vm.connecting) "Conectando…" else "Conectar con Google", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        TextButton(onClick = vm::skipWelcome, enabled = !vm.connecting) { Text("Ahora no", color = C.Muted) }
        Text("Google avisará de que la app no está verificada: pulsa «Continuar» y deja marcados los permisos.",
            color = C.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

/** En «Mis listas»: con qué cuenta estás, o un toque para conectar. */
@Composable
fun AccountRow(vm: AppViewModel) {
    var menu by remember { mutableStateOf(false) }
    val s = vm.account
    val (title, detail) = when (s) {
        AccountState.Checking -> "Comprobando la conexión…" to null
        is AccountState.Connected -> "✓ Conectado con Google" to s.email
        is AccountState.Expired -> "⚠ La conexión con Google ha caducado" to "Toca para volver a conectar ${s.email}"
        is AccountState.Offline -> "No se puede comprobar Google ahora" to "Sin internet · ${s.email}"
        AccountState.Disconnected -> "Sin conectar con Google" to "Toca para conectar"
    }
    val urgent = s is AccountState.Expired
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(if (urgent) Color(0x14FF2D75) else C.Card)
            .border(1.dp, if (urgent) C.No else C.Line, shape)
            .clickable(enabled = !vm.connecting && s != AccountState.Checking, role = Role.Button) {
                when (s) {
                    is AccountState.Expired -> vm.connect(chooseAccount = false)
                    AccountState.Disconnected -> vm.connect(chooseAccount = true)
                    else -> menu = true
                }
            }.padding(14.dp, 10.dp),
    ) {
        Text(if (vm.connecting) "Conectando…" else title, color = if (s is AccountState.Connected) C.Yes else C.Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        if (detail != null) Text(detail, color = C.Muted, fontSize = 13.sp)
    }
    if (menu) AlertDialog(
        onDismissRequest = { menu = false },
        title = { Text("Cuenta de Google") },
        text = {
            Column {
                Text("Si desconectas, las hojas de Google no se abrirán en este móvil hasta que vuelvas a conectar. No se borra nada.")
                TextButton(onClick = { menu = false; vm.connect(chooseAccount = true) }, modifier = Modifier.fillMaxWidth()) { Text("Cambiar de cuenta", fontSize = 17.sp) }
                TextButton(onClick = { menu = false; vm.disconnect() }, modifier = Modifier.fillMaxWidth()) { Text("Desconectar", color = C.No, fontSize = 17.sp) }
            }
        },
        confirmButton = { TextButton(onClick = { menu = false }) { Text("Cerrar", color = C.Muted) } },
    )
}
