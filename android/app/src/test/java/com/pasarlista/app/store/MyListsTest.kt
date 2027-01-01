package com.pasarlista.app.store

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MyListsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun lists() = MyLists(File(tmp.root, "listas.json"))
    private val a = SavedList("1", "Grupo A", SavedList.Type.GOOGLE, "https://docs.google.com/spreadsheets/d/abc/edit")
    private val b = SavedList("2", "Grupo C", SavedList.Type.EXCEL, "content://x/y")

    @Test fun vacioAlEmpezar() = assertEquals(emptyList<SavedList>(), lists().all())

    @Test fun añadirYLeerDespues() {
        lists().add(a); lists().add(b)
        assertEquals(listOf(a, b), lists().all())
    }

    @Test fun noDuplicaElMismoArchivo() {
        lists().add(a)
        val again = lists().add(a.copy(id = "99", name = "Otro nombre"))
        assertEquals(a, again)
        assertEquals(listOf(a), lists().all())
    }

    @Test fun borrar() {
        lists().add(a); lists().add(b)
        lists().remove("1")
        assertEquals(listOf(b), lists().all())
    }

    @Test fun cambiarArchivo() {
        lists().add(b)
        lists().replaceRef("2", "content://x/z")
        assertEquals("content://x/z", lists().all().single().ref)
    }

    @Test fun archivoCorruptoNoRompe() {
        File(tmp.root, "listas.json").writeText("{no es json")
        assertEquals(emptyList<SavedList>(), lists().all())
    }
}
