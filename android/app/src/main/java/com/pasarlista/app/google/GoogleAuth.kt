package com.pasarlista.app.google

import android.accounts.Account
import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

fun interface TokenProvider {
    /** `interactive = false`: nunca muestra la pantalla de Google; si hace falta, lanza AuthRequiredException. */
    suspend fun token(interactive: Boolean): String

    /** Google ha rechazado este token: que el siguiente sea nuevo. */
    suspend fun invalidate(token: String) {}
}

open class AuthException(message: String) : Exception(message)

/** Hace falta la pantalla de permiso de Google, pero se pidió sin pantalla (fotos): se deja para más tarde. */
class AuthRequiredException : AuthException("Falta dar permiso a Google para las fotos.")

/**
 * Pide (o reutiliza) permiso para Sheets y Drive con la cuenta de Google del móvil.
 * Crear en Activity.onCreate: registra un lanzador de resultados.
 * La pantalla de Google solo sale si el usuario ha tocado algo de Google (allowPrompt o connect); nunca sola al abrir
 * la app. Si dice que no, no se vuelve a preguntar hasta que vuelva a tocar algo.
 */
class GoogleAuth(private val activity: ComponentActivity, private val store: AccountStore) : TokenProvider {
    private var pending: CompletableDeferred<AuthorizationResult?>? = null
    private val mutex = Mutex()
    private var mayPrompt = false

    private fun request(chooseAccount: Boolean): AuthorizationRequest {
        val b = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE_SHEETS), Scope(SCOPE_DRIVE)))
        val email = store.load().email
        if (chooseAccount) b.setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
        else if (email != null) b.setAccount(Account(email, "com.google"))
        return b.build()
    }

    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val d = pending ?: return@registerForActivityResult
        pending = null
        d.complete(
            if (res.resultCode == Activity.RESULT_OK) {
                try {
                    Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(res.data)
                } catch (e: Exception) {
                    null
                }
            } else null
        )
    }

    init {
        // Si la actividad se destruye a mitad del permiso (girar el móvil), no dejar al que espera colgado.
        activity.lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_DESTROY) {
                pending?.complete(null)
                pending = null
            }
        })
    }

    /** El usuario ha tocado algo de Google (añadir o abrir una hoja): se puede volver a preguntar. */
    fun allowPrompt() { mayPrompt = true }

    override suspend fun token(interactive: Boolean): String {
        val prompt = interactive && mayPrompt
        val signedOut = store.load().signedOut
        if (signedOut && !prompt) throw if (interactive) AuthException(LOGIN_NEEDED) else AuthRequiredException()
        val token = authorize(interactive, prompt, chooseAccount = signedOut)
        // Conectó al abrir o añadir una hoja: recordar con qué cuenta
        if (signedOut || store.load().email == null) remember(token, connecting = signedOut)
        return token
    }

    /** Botón «Conectar»: muestra la pantalla de Google si hace falta y recuerda la cuenta. */
    suspend fun connect(chooseAccount: Boolean) =
        remember(authorize(interactive = true, prompt = true, chooseAccount), connecting = true)

    /** Solo en este móvil: el permiso no se retira, porque dejaría sin acceso a los demás móviles de esa cuenta. */
    fun disconnect() {
        mayPrompt = false
        store.save(SavedAccount(welcomed = true, signedOut = true))
    }

    /** ¿Funciona la conexión? Pregunta a Google sin mostrar nada; lanza el motivo si no. */
    suspend fun check() {
        withFreshToken(this, interactive = false) { remember(it, mustReach = true) }
    }

    /** Guarda el correo de la cuenta de ese token. Sin internet se queda sin saber, y se averigua la próxima vez. */
    private suspend fun remember(token: String, connecting: Boolean = false, mustReach: Boolean = false) {
        val email = try {
            DriveJson.email(String(httpRequest(token, "GET", "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)")))
        } catch (e: IOException) {
            if (mustReach) throw e else null
        } catch (e: HttpException) {
            if (mustReach) throw e else null
        }
        // Si tocó «Desconectar» mientras se comprobaba, se queda desconectado
        if (!connecting && store.load().signedOut) return
        store.save(SavedAccount(email, welcomed = true))
    }

    override suspend fun invalidate(token: String) {
        try {
            Identity.getAuthorizationClient(activity).clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {}
    }

    private suspend fun ask(chooseAccount: Boolean): AuthorizationResult =
        Identity.getAuthorizationClient(activity).authorize(request(chooseAccount)).await()

    private fun isNetwork(e: ApiException) = e.statusCode in
        listOf(CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT, CommonStatusCodes.RECONNECTION_TIMED_OUT)

    private suspend fun authorize(interactive: Boolean, prompt: Boolean, chooseAccount: Boolean): String = withContext(Dispatchers.Main) {
        mutex.withLock {
            var result = try {
                ask(chooseAccount)
            } catch (e: ApiException) {
                // No es la red: la cuenta guardada ya no vale en este móvil (p. ej. se quitó del teléfono)
                if (isNetwork(e) || chooseAccount) throw AuthException(NO_CONNECTION)
                if (!interactive) throw AuthRequiredException()
                if (!prompt) throw AuthException(LOGIN_NEEDED)
                try { ask(chooseAccount = true) } catch (e: ApiException) { throw AuthException(NO_CONNECTION) }
            }
            if (result.hasResolution()) {
                if (!interactive) throw AuthRequiredException()
                if (!prompt) throw AuthException(LOGIN_NEEDED)
                val d = CompletableDeferred<AuthorizationResult?>()
                pending = d
                launcher.launch(IntentSenderRequest.Builder(result.pendingIntent!!.intentSender).build())
                result = d.await() ?: run {
                    mayPrompt = false
                    throw AuthException(LOGIN_NEEDED)
                }
                // En la pantalla de Google se puede desmarcar cada permiso por separado
                if (result.grantedScopes.isNotEmpty() && !result.grantedScopes.containsAll(listOf(SCOPE_SHEETS, SCOPE_DRIVE))) {
                    throw AuthException("Faltan permisos. Conecta otra vez y deja marcadas las casillas de hojas de cálculo y de Drive.")
                }
            }
            result.accessToken ?: throw AuthException("Google no ha dado permiso. Vuelve a intentarlo.")
        }
    }

    companion object {
        const val SCOPE_SHEETS = "https://www.googleapis.com/auth/spreadsheets"
        const val SCOPE_DRIVE = "https://www.googleapis.com/auth/drive"
        const val NO_CONNECTION = "No se pudo conectar con Google. Comprueba internet y vuelve a intentarlo."
        const val LOGIN_NEEDED = "Hace falta iniciar sesión con Google para usar hojas y fotos."
    }
}
