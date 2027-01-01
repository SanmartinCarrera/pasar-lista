package com.pasarlista.app.ui

import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pasarlista.app.excel.ExcelSource
import com.pasarlista.app.excel.MissingFileException
import com.pasarlista.app.excel.XlsxFormatException
import com.pasarlista.app.excel.newXlsx
import com.pasarlista.app.google.AccountState
import com.pasarlista.app.google.AccountStore
import com.pasarlista.app.google.AuthException
import com.pasarlista.app.google.AuthRequiredException
import com.pasarlista.app.google.GoogleAuth
import com.pasarlista.app.google.DrivePhotos
import com.pasarlista.app.google.GoogleHttp
import com.pasarlista.app.google.SheetSharing
import com.pasarlista.app.google.SheetsJson
import com.pasarlista.app.google.SheetsSource
import com.pasarlista.app.google.TokenProvider
import com.pasarlista.app.google.accountState
import com.pasarlista.app.google.createSpreadsheet
import com.pasarlista.app.google.excelFileName
import com.pasarlista.app.logic.AttendanceService
import com.pasarlista.app.logic.Belt
import com.pasarlista.app.logic.Day
import com.pasarlista.app.logic.Draft
import com.pasarlista.app.logic.EditableSource
import com.pasarlista.app.logic.NoActivityException
import com.pasarlista.app.logic.SheetChangedException
import com.pasarlista.app.logic.Student
import com.pasarlista.app.logic.BELTS_SHEET
import com.pasarlista.app.logic.buildTabs
import com.pasarlista.app.logic.normalize
import com.pasarlista.app.logic.readCourse
import com.pasarlista.app.photos.PhotoStore
import com.pasarlista.app.photos.squareJpeg
import com.pasarlista.app.store.DraftStore
import com.pasarlista.app.store.MyLists
import com.pasarlista.app.store.SavedList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

sealed interface Screen {
    data object Lists : Screen
    /** Primera vez: conectar con Google o «Ahora no». */
    data object Welcome : Screen
    data object Loading : Screen
    data class Days(val list: SavedList, val month: String, val days: List<Day>) : Screen
    data object Ask : Screen
    data object Done : Screen
    data object Summary : Screen
    /** Crear una lista desde cero (los 3 pasos están en ListEditor.draft). */
    data object Create : Screen
    data class Edit(val list: SavedList) : Screen
    /** Los niños de una lista, para ver o cambiar sus datos. */
    data class People(val list: SavedList) : Screen
    data class Record(val list: SavedList) : Screen
    /** Quién tiene acceso a una hoja de Google. */
    data class Share(val list: SavedList) : Screen
}

data class Card(
    val list: SavedList, val status: String, val today: Day?, val error: Boolean,
    /** El Excel no está o no se puede abrir: se ofrece volver a elegirlo. */
    val badFile: Boolean = false,
)

data class Step(val idx: Int, val prev: Boolean, val pos: Int, val queue: List<Int>, val round: Int)

/** Una sesión de pasar lista abierta. */
class Run(
    val list: SavedList,
    val service: AttendanceService,
    val sheet: String,
    val day: Day,
    val belts: Map<String, Belt>,
    students: List<Student>,
) {
    val students = mutableStateListOf<Student>().apply { addAll(students) }
    var queue by mutableStateOf(listOf<Int>())
    var pos by mutableIntStateOf(0)
    var round by mutableIntStateOf(1)
    val history = mutableStateListOf<Step>()
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val resolver = app.contentResolver
    private val myLists = MyLists(File(app.filesDir, "listas.json"))
    private val backups = File(app.filesDir, "copias")

    /** Lo pone MainActivity (necesita la Activity para mostrar la pantalla de Google). */
    var auth: GoogleAuth? = null
        set(value) {
            field = value
            if (value != null && !started) { started = true; start() }
        }
    private var started = false
    private var loadJob: Job? = null
    private val tokens = object : TokenProvider {
        override suspend fun token(interactive: Boolean) = (auth ?: throw AuthException("Vuelve a abrir la app")).token(interactive)
        override suspend fun invalidate(token: String) { auth?.invalidate(token) }
    }
    val accounts = AccountStore(File(app.filesDir, "cuenta.json"))
    /** Hojas: puede mostrar la pantalla de permiso de Google. */
    private val http = GoogleHttp(tokens)
    private val drive = DrivePhotos(GoogleHttp(tokens, interactive = false))
    /** Fotos: nunca muestra pantallas; sin permiso, las fotos se quedan en el móvil. */
    private val photos = PhotoStore(File(app.filesDir, "fotos"), drive)

    var screen by mutableStateOf<Screen>(Screen.Lists)
    var cards by mutableStateOf(listOf<Card>())
    var error by mutableStateOf<String?>(null)
    /** Guardados pendientes de toda la app (siguen aunque esta pantalla se cierre). */
    val pending: Int get() = Background.pending
    /** Se intentó salir con guardados pendientes: aviso "Guardando… espera un momento". */
    var waitToLeave by mutableStateOf(false)
    var run by mutableStateOf<Run?>(null)
    var busy by mutableStateOf(false)
    var reselectId: String? = null
    val images = mutableStateMapOf<String, ImageBitmap>()

    // ───────── Cuenta de Google ─────────

    var account by mutableStateOf<AccountState>(AccountState.Checking)
        private set
    var connecting by mutableStateOf(false)
        private set
    private var accountJob: Job? = null

    /** Al abrir la app. La bienvenida solo sale si nunca se ha conectado ni se ha dicho «Ahora no». */
    private fun start() {
        if (accounts.load().welcomed) { refreshLists(); return }
        screen = Screen.Loading
        viewModelScope.launch {
            // Quien ya había dado permiso (versiones anteriores) entra directo. Sin red, no esperar más de 5 s.
            withTimeoutOrNull(5_000) { checkAccount() }
            if (screen != Screen.Loading) return@launch
            screen = if (accounts.load().welcomed) Screen.Lists else Screen.Welcome
            refreshLists()
        }
    }

    private suspend fun checkAccount() {
        val failure = try {
            (auth ?: return).check(); null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        account = accountState(accounts.load(), failure)
    }

    /** `chooseAccount`: enseñar el selector de cuentas aunque ya haya una. */
    fun connect(chooseAccount: Boolean) {
        val a = auth ?: return
        if (connecting) return
        connecting = true
        error = null
        viewModelScope.launch {
            try {
                a.connect(chooseAccount)
                drive.forgetFolder()
                screen = Screen.Lists
                refreshLists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = friendlyMessage(e)
            } finally {
                connecting = false
            }
        }
    }

    fun skipWelcome() {
        try { accounts.save(accounts.load().copy(welcomed = true)) } catch (_: IOException) {}
        error = null
        goHome()
    }

    fun disconnect() {
        auth?.disconnect()
        drive.forgetFolder()
        refreshLists()
    }

    // ───────── Mis listas ─────────

    val editor = ListEditor(this, viewModelScope, DraftStore(File(app.filesDir, "borrador.json")), ::source, ::create)

    private fun source(l: SavedList): EditableSource = when (l.type) {
        SavedList.Type.GOOGLE -> SheetsSource(SheetsJson.spreadsheetId(l.ref)!!, http)
        SavedList.Type.EXCEL -> ExcelSource(resolver, Uri.parse(l.ref), l.name, backups)
    }

    fun refreshLists() {
        val all = myLists.all()
        cards = all.map { Card(it, "Cargando…", null, false) }
        all.forEach { l ->
            viewModelScope.launch {
                Background.listLocks.awaitIdle(l.id)
                val o = AttendanceService(source(l), l.course).overview()
                val status = when {
                    o.error is NoActivityException -> friendlyMessage(o.error)
                    o.error != null -> "⚠ " + friendlyMessage(o.error)
                    o.today != null -> "HOY · " + o.today.label
                    else -> "Hoy no hay clase · elegir día"
                }
                cards = cards.map { if (it.list.id == l.id) Card(l, status, o.today, o.error != null && o.error !is NoActivityException,
                    badFile = o.error is MissingFileException || o.error is XlsxFormatException) else it }
            }
        }
        accountJob?.cancel()
        accountJob = viewModelScope.launch { checkAccount() }
        viewModelScope.launch {
            try { photos.syncPending() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
    }

    /** Tocar la tarjeta con error: reintentar (y, si era por el permiso de Google, volver a preguntarlo). */
    fun retryLists() {
        auth?.allowPrompt()
        refreshLists()
    }

    fun addGoogle(url: String) {
        val id = SheetsJson.spreadsheetId(url.trim())
        if (id == null) { error = "Ese enlace no es de una hoja de Google."; return }
        auth?.allowPrompt()
        add { newSaved(SheetsSource(id, http), SavedList.Type.GOOGLE, url.trim()) }
    }

    /** Comprueba el formato y mira si es una lista creada con la app (entonces se podrán editar los niños). */
    private suspend fun newSaved(source: EditableSource, type: SavedList.Type, ref: String): SavedList {
        val title = AttendanceService(source).validate()
        val course = source.sheetNames().firstOrNull { normalize(it) == BELTS_SHEET }?.let { readCourse(source.values(it)) }
        return SavedList(UUID.randomUUID().toString(), title, type, ref, course)
    }

    // ───────── Crear una lista desde cero ─────────

    fun startCreate() {
        error = null
        editor.resume()
        screen = Screen.Create
        loadPhotos(editor.draft.students.map { it.key }) { screen == Screen.Create }
    }

    fun createInGoogle() {
        auth?.allowPrompt()
        editor.finish(null)
    }

    /** Ya se eligió dónde guardar el Excel nuevo. Si Android cerró la app mientras tanto, se retoma el borrador. */
    fun onNewExcelChosen(uri: Uri) {
        if (screen != Screen.Create) startCreate()
        val d = editor.draft
        if (busy || !(d.readyDays && d.readyMonths && d.readyStudents)) {
            // Segundo toque en "Crear lista": la lista ya está creada o creándose. Sobra este archivo vacío.
            viewModelScope.launch { if (ExcelSource(resolver, uri, "", backups).isBlank()) deleteFile(uri) }
            if (!busy) goHome()
            return
        }
        editor.finish(uri)
    }

    private suspend fun create(d: Draft, uri: Uri?) {
        val name = d.name.trim()
        val saved = if (uri == null) {
            SavedList(UUID.randomUUID().toString(), name, SavedList.Type.GOOGLE, createSpreadsheet(http, name, buildTabs(d)), d.course)
        } else {
            val file = ExcelSource(resolver, uri, name, backups)
            val blank = file.isBlank()
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                file.create(newXlsx(buildTabs(d)))
            } catch (e: Exception) {
                // No dejar un Excel vacío. Si era un archivo que ya existía, nunca se borra.
                if (blank) withContext(NonCancellable) { deleteFile(uri) }
                throw e
            }
            SavedList(UUID.randomUUID().toString(), name, SavedList.Type.EXCEL, uri.toString(), d.course)
        }
        myLists.put(saved)
    }

    private suspend fun deleteFile(uri: Uri) = withContext(Dispatchers.IO) {
        try { DocumentsContract.deleteDocument(resolver, uri) } catch (_: Exception) {}
    }

    fun onExcelPicked(uri: Uri) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
            error = "Android no deja guardar ese archivo. Prueba a elegirlo desde «Descargas» o «Archivos»."
            return
        }
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (e: Exception) {
            null // sin nombre no pasa nada
        } ?: "Excel"
        val replacing = reselectId
        reselectId = null
        add {
            val saved = newSaved(ExcelSource(resolver, uri, name, backups), SavedList.Type.EXCEL, uri.toString())
            if (replacing != null) {
                myLists.replaceRef(replacing, uri.toString(), saved.course); null
            } else saved
        }
    }

    private fun add(make: suspend () -> SavedList?) {
        busy = true
        viewModelScope.launch {
            try {
                make()?.let { myLists.add(it) }
                error = null
                refreshLists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "No se pudo añadir la lista: ${friendlyMessage(e)}"
            } finally {
                busy = false
            }
        }
    }

    fun remove(list: SavedList) {
        myLists.remove(list.id)
        if (list.type == SavedList.Type.EXCEL) {
            try {
                resolver.releasePersistableUriPermission(Uri.parse(list.ref),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (_: SecurityException) {}
        }
        refreshLists()
    }

    fun goHome() {
        loadJob?.cancel(); loadJob = null
        images.clear()
        run = null
        screen = Screen.Lists
        refreshLists()
    }

    /** Botón o gesto de volver: dentro de "crear lista" va al paso anterior. */
    fun back() {
        val step = editor.draft.step
        when {
            busy && (screen == Screen.Create || screen is Screen.Edit || screen is Screen.Share || screen is Screen.Record) -> {}   // guardando: esperar
            screen == Screen.Welcome -> skipWelcome()
            screen is Screen.Record -> if (people.edits.isEmpty()) closeRecord() else people.askDiscard = true
            screen == Screen.Create && step > 1 -> editor.update(editor.draft.copy(step = step - 1))
            else -> goHome()
        }
    }

    /** "Terminar" del resumen: si quedan marcas por guardar, se avisa y se espera. */
    fun finish() {
        if (pending > 0) waitToLeave = true else goHome()
    }

    // ───────── Abrir un grupo ─────────

    fun openDays(list: SavedList) = load(list) {
        val d = AttendanceService(source(list), list.course).days()
        screen = Screen.Days(list, d.sheet, d.days)
    }

    fun openEditor(list: SavedList) = load(list) {
        editor.load(list)
        screen = Screen.Edit(list)
        loadPhotos(editor.roster!!.students.map { it.key }) { screen is Screen.Edit }
    }

    val people = ListPeople(this, ::source) { old, new -> movePhoto(old, new) }

    fun openPeople(list: SavedList) = load(list) {
        people.load(list)
        screen = Screen.People(list)
        loadPhotos(people.book!!.records.map { it.key }) { screen is Screen.People || screen is Screen.Record }
    }

    fun closeRecord() {
        val s = screen as? Screen.Record ?: return
        people.close()
        error = null
        screen = Screen.People(s.list)
    }

    /** Ha cambiado el nombre de un niño: su foto va ligada al nombre. */
    private suspend fun movePhoto(old: String, new: String) {
        val bytes = withContext(Dispatchers.IO) { photos.file(old)?.readBytes() } ?: return
        images[old]?.let { images[new] = it }
        photos.save(new, bytes)
    }

    val sharing = ListSharing(this, viewModelScope, SheetSharing(http))

    fun openSharing(list: SavedList) = load(list) {
        sharing.load(list)
        screen = Screen.Share(list)
    }

    /** Prepara una copia del Excel para enviarla con otra app. */
    fun copyToSend(list: SavedList, ready: (Uri) -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                Background.listLocks.awaitIdle(list.id)
                val bytes = ExcelSource(resolver, Uri.parse(list.ref), list.name, backups).bytes()
                val app = getApplication<Application>()
                val file = withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "enviar")
                    dir.deleteRecursively()   // no acumular copias con datos de niños
                    dir.mkdirs()
                    File(dir, excelFileName(list.name)).apply { writeBytes(bytes) }
                }
                ready(FileProvider.getUriForFile(app, "${app.packageName}.fotos", file))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = friendlyMessage(e)
                if (e is MissingFileException) refreshLists()
            } finally {
                busy = false
            }
        }
    }

    fun open(list: SavedList, col: Int? = null) = load(list) {
        val service = AttendanceService(source(list), list.course)
        val s = service.session(col)
        val day = s.day
        if (day == null) {
            screen = Screen.Days(list, s.sheet, s.days)
        } else {
            val r = Run(list, service, s.sheet, day, s.belts, s.students)
            run = r
            loadPhotos(r.students.map { it.key }) { run === r }
            r.queue = toAsk()
            screen = if (r.queue.isEmpty()) Screen.Summary else Screen.Ask
        }
    }

    /** Abre algo de una lista: espera a sus guardados pendientes y, si falla, vuelve a «Mis listas» con el aviso. */
    private fun load(list: SavedList, block: suspend () -> Unit) {
        if (list.type == SavedList.Type.GOOGLE) auth?.allowPrompt()
        error = null
        screen = Screen.Loading
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                Background.listLocks.awaitIdle(list.id)
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = friendlyMessage(e); screen = Screen.Lists
                // Excel movido o borrado: la tarjeta pasa a ofrecer volver a elegirlo.
                if (e is MissingFileException) refreshLists()
            }
        }
    }

    // ───────── Pasar lista (mismo flujo que Index.html) ─────────

    /** Índices de niños a los que toca preguntar: les toca hoy y no están marcados. */
    fun toAsk(): List<Int> {
        val r = run ?: return emptyList()
        return r.students.indices.filter { r.students[it].scheduled && !r.students[it].present }
    }

    fun answer(present: Boolean) {
        val r = run ?: return
        val idx = r.queue.getOrNull(r.pos) ?: return
        r.history.add(Step(idx, r.students[idx].present, r.pos, r.queue, r.round))
        save(r, idx, present)
        r.pos++
        if (r.pos >= r.queue.size) screen = Screen.Done
    }

    fun undo() {
        val r = run ?: return
        val h = r.history.removeLastOrNull() ?: return
        r.queue = h.queue; r.pos = h.pos; r.round = h.round
        save(r, h.idx, h.prev)
        screen = Screen.Ask
    }

    fun anotherRound() {
        val r = run ?: return
        val q = toAsk()
        if (q.isEmpty()) { screen = Screen.Summary; return }
        r.round++; r.pos = 0; r.queue = q
        screen = Screen.Ask
    }

    fun showSummary() { screen = Screen.Summary }

    fun mark(idx: Int, present: Boolean) { run?.let { save(it, idx, present) } }

    /**
     * Guarda sin bloquear la pantalla; reintenta una vez; si falla, avisa y deja la casilla como estaba.
     * Va en Background.scope (no se corta al salir de la app) y con el candado de la lista
     * (las marcas de una misma lista se guardan de una en una, aunque se reabra la lista).
     */
    private fun save(r: Run, idx: Int, present: Boolean) {
        val s = r.students[idx]
        val prev = s.present
        r.students[idx] = s.copy(present = present)
        Background.pending++
        Background.scope.launch {
            val write = suspend { r.service.setAttendance(r.sheet, s.row, r.day.col, present, s.key, r.day.label) }
            try {
                Background.listLocks.of(r.list.id).withLock {
                    try {
                        write()
                    } catch (e: SheetChangedException) {
                        throw e
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        write()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (run === r && r.students[idx].present == present) r.students[idx] = r.students[idx].copy(present = prev)
                error = "No se guardó a ${s.first}: ${friendlyMessage(e)}"
            } finally {
                Background.pending--
            }
        }
    }

    // ───────── Fotos ─────────

    /** `showing`: ¿sigue en pantalla lo que pidió las fotos? (si no, no se avisa de los fallos) */
    private fun loadPhotos(keys: List<String>, showing: () -> Boolean) {
        if (keys.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                keys.forEach { k -> photos.file(k)?.let { f -> decode(f)?.let { images[k] = it } } }
            }
            try {
                photos.refresh(keys) { k -> photos.file(k)?.let { f -> decode(f)?.let { images[k] = it } } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthRequiredException) {
                // Sin permiso de Google para las fotos: se pasa lista igual, sin aviso.
            } catch (e: Exception) {
                if (showing()) error = "No se pudieron cargar las fotos (puedes seguir igual): ${friendlyMessage(e)}"
            }
        }
    }

    fun onPhotoTaken(key: String, uri: Uri) {
        Background.pending++
        Background.scope.launch {
            try {
                val jpeg = withContext(Dispatchers.IO) { squareJpeg(resolver, uri) }
                BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.let { images[key] = it.asImageBitmap() }
                if (!photos.save(key, jpeg)) error = "Foto guardada en el móvil; se subirá a Drive cuando haya conexión."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "No se pudo guardar la foto. Vuelve a hacerla."
            } finally {
                Background.pending--
            }
        }
    }

    private fun decode(f: File): ImageBitmap? = BitmapFactory.decodeFile(f.path)?.asImageBitmap()
}
