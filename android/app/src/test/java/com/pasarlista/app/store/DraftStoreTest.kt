package com.pasarlista.app.store

import com.pasarlista.app.logic.Draft
import com.pasarlista.app.logic.NewStudent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DraftStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file get() = File(tmp.root, "borrador.json")

    @Test fun guardarRetomarYBorrar() {
        val d = Draft(name = "A", days = listOf('L'), course = 2026, months = listOf(9),
            students = listOf(NewStudent("Ana", "Prueba", days = listOf('L'))), step = 3)
        DraftStore(file).save(d)
        assertEquals(d, DraftStore(file).load())
        DraftStore(file).clear()
        assertNull(DraftStore(file).load())
    }

    @Test fun borradorRotoSeIgnora() {
        file.writeText("{no")
        assertNull(DraftStore(file).load())
    }

    @Test fun listasAntiguasSinCursoSeSiguenLeyendo() {
        val f = File(tmp.root, "listas.json")
        f.writeText("""[{"id":"1","name":"Grupo","type":"GOOGLE","ref":"x"}]""")
        assertNull(MyLists(f).all().single().course)
    }

    @Test fun crearSobreUnArchivoYaAñadidoSustituyeLaEntrada() {
        val l = MyLists(File(tmp.root, "listas.json"))
        l.add(SavedList("1", "Vieja", SavedList.Type.EXCEL, "x"))
        l.put(SavedList("2", "Nueva", SavedList.Type.EXCEL, "x", 2026))
        assertEquals(listOf("Nueva"), l.all().map { it.name })
        l.replaceRef("2", "y", null)   // se eligió un Excel que no creó la app
        assertNull(l.all().single().course)
    }
}
