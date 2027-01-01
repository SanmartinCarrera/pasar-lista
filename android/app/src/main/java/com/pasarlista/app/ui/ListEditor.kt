package com.pasarlista.app.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pasarlista.app.logic.Draft
import com.pasarlista.app.logic.EditableSource
import com.pasarlista.app.logic.NewStudent
import com.pasarlista.app.logic.Roster
import com.pasarlista.app.logic.RosterService
import com.pasarlista.app.logic.defaultCourse
import com.pasarlista.app.logic.studentError
import com.pasarlista.app.store.DraftStore
import com.pasarlista.app.store.SavedList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException

/** Lo escrito en el formulario de un niño (al crear una lista y al editarla). */
class StudentForm {
    var first by mutableStateOf("")
    var last by mutableStateOf("")
    var belt by mutableStateOf("")
    var days by mutableStateOf(listOf<Char>())
    /** Niño del borrador que se está corrigiendo, o null si es nuevo. */
    var editing by mutableStateOf<String?>(null)
    var problem by mutableStateOf<String?>(null)

    val isBlank get() = first.isBlank() && last.isBlank()
    fun student() = NewStudent(first.trim(), last.trim(), belt, days)

    fun fill(s: NewStudent) { first = s.first; last = s.last; belt = s.belt; days = s.days; editing = s.key; problem = null }
    fun clear() { first = ""; last = ""; belt = ""; days = emptyList(); editing = null; problem = null }
}

/** Crear una lista desde cero (borrador en 3 pasos) y editar los niños de una lista creada con la app. */
class ListEditor(
    private val vm: AppViewModel,
    private val scope: CoroutineScope,
    private val store: DraftStore,
    private val source: (SavedList) -> EditableSource,
    /** Crea la lista en Google (uri null) o en el Excel elegido y la añade a «Mis listas». */
    private val create: suspend (Draft, Uri?) -> Unit,
) {
    val form = StudentForm()
    var draft by mutableStateOf(emptyDraft())
        private set
    var roster by mutableStateOf<Roster?>(null)
        private set

    private fun emptyDraft() = Draft(course = defaultCourse(LocalDate.now()), months = (9..12) + (1..6))

    // ───────── Crear ─────────

    fun resume() { draft = store.load() ?: emptyDraft(); form.clear() }

    fun update(d: Draft) {
        draft = d
        try { store.save(d) } catch (e: IOException) { vm.error = "No se pudo guardar el borrador. ¿Queda espacio en el móvil?" }
    }

    fun startOver() { store.clear(); draft = emptyDraft(); form.clear() }

    fun toggleDay(day: Char) {
        val days = toggle(draft.days, day)
        // Un niño no puede venir un día en que ya no hay clase
        update(draft.copy(days = days, students = draft.students.map { s -> s.copy(days = s.days.filter { it in days }) }))
        form.days = form.days.filter { it in days }
    }

    fun toggleMonth(month: Int) = update(draft.copy(months = toggle(draft.months, month)))

    /** Añade (o corrige) al niño del formulario. false si falta algo: el motivo queda en form.problem. */
    fun submitToDraft(): Boolean {
        val s = form.student()
        val others = draft.students.filter { it.key != form.editing }
        form.problem = studentError(s, others)
        if (form.problem != null) return false
        val at = draft.students.indexOfFirst { it.key == form.editing }
        update(draft.copy(students = if (at < 0) draft.students + s else draft.students.toMutableList().also { it[at] = s }))
        form.clear()
        return true
    }

    fun removeFromDraft(s: NewStudent) {
        if (form.editing == s.key) form.clear()
        update(draft.copy(students = draft.students - s))
    }

    /** Lo escrito y no añadido también cuenta: así no se pierde el último niño. */
    fun readyToCreate(): Boolean = (form.isBlank || submitToDraft()) && draft.readyStudents

    fun finish(uri: Uri?) {
        if (vm.busy) return
        vm.busy = true
        vm.error = null
        scope.launch {
            try {
                create(draft, uri)
                startOver()
                vm.goHome()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.error = "No se pudo crear la lista: ${friendlyMessage(e)}"
            } finally {
                vm.busy = false
            }
        }
    }

    // ───────── Editar niños ─────────

    private var service: RosterService? = null

    suspend fun load(list: SavedList) {
        form.clear()
        roster = null
        val s = RosterService(source(list), list.course!!)
        roster = s.load()
        service = s
    }

    fun add(list: SavedList) {
        val s = form.student()
        form.problem = studentError(s, emptyList())
        if (form.problem == null) change(list, { add(s) }) { form.clear() }
    }

    fun setActive(list: SavedList, key: String, active: Boolean) = change(list, { setActive(key, active) }) {}

    /** Guarda con el candado de la lista (nunca a la vez que una marca) y sin cortarse al salir. */
    private fun change(list: SavedList, action: suspend RosterService.() -> Unit, done: () -> Unit) {
        if (vm.busy) return
        vm.busy = true
        vm.error = null
        Background.pending++
        Background.scope.launch {
            try {
                Background.listLocks.of(list.id).withLock {
                    val s = service ?: RosterService(source(list), list.course!!)
                    s.action()
                    done()
                    try {
                        roster = s.load()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Ya está guardado: que no parezca que ha fallado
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

    private fun <T> toggle(l: List<T>, x: T) = if (x in l) l - x else l + x
}
