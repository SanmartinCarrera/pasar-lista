package com.pasarlista.app.google

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SavedAccount(
    val email: String? = null,
    /** Ya se le ofreció conectar (o ya estaba conectado): no volver a mostrar la bienvenida. */
    val welcomed: Boolean = false,
    /** El usuario tocó «Desconectar»: no usar Google hasta que vuelva a conectar. */
    val signedOut: Boolean = false,
)

/** Qué se ve en «Mis listas» sobre la cuenta de Google. */
sealed interface AccountState {
    data object Checking : AccountState
    data class Connected(val email: String?) : AccountState
    /** Google ha caducado el permiso (cada ~7 días en modo prueba) o se retiró. */
    data class Expired(val email: String) : AccountState
    /** No se ha podido comprobar (sin internet). */
    data class Offline(val email: String) : AccountState
    data object Disconnected : AccountState
}

/** `failure` = lo que pasó al comprobar el permiso sin mostrar pantallas (null = todo bien). */
fun accountState(saved: SavedAccount, failure: Throwable?): AccountState = when {
    saved.signedOut -> AccountState.Disconnected
    failure == null -> AccountState.Connected(saved.email)
    saved.email == null -> AccountState.Disconnected
    failure is AuthRequiredException -> AccountState.Expired(saved.email)
    else -> AccountState.Offline(saved.email)
}

class AccountStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): SavedAccount = try {
        if (file.exists()) json.decodeFromString(file.readText()) else SavedAccount()
    } catch (e: Exception) {
        SavedAccount()
    }

    fun save(a: SavedAccount) = file.writeText(json.encodeToString(a))
}
