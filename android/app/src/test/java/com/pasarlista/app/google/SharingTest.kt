package com.pasarlista.app.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharingTest {
    @Test fun quienTieneAcceso() {
        val (people, next) = SharingJson.people("""{"nextPageToken":"p2","permissions":[
            {"id":"3","type":"user","role":"reader","emailAddress":"ver@example.com"},
            {"id":"2","type":"user","role":"writer","emailAddress":"edita@example.com","displayName":"Edi Prueba"},
            {"id":"1","type":"user","role":"owner","emailAddress":"yo@example.com","displayName":"Yo"},
            {"id":"9","type":"user","role":"reader","deleted":true},
            {"id":"anyoneWithLink","type":"anyone","role":"reader"},
            {"id":"5","type":"user","role":"commenter","emailAddress":"comenta@example.com"}]}""")
        assertEquals("p2", next)
        assertEquals(listOf("3", "2", "1", "anyoneWithLink", "5"), people.map { it.id })
        assertEquals(listOf(Access.VIEW, Access.EDIT, Access.OWNER, Access.VIEW, Access.VIEW), people.map { it.access })
        assertEquals("Edi Prueba", people[1].name)
        assertEquals("ver@example.com", people[0].name)
        assertTrue(people[3].anyone)
        assertEquals(listOf("1", "anyoneWithLink", "5", "2", "3"), people.sortedForDisplay().map { it.id })
    }

    @Test fun sinPersonas() = assertEquals(emptyList<Person>() to null, SharingJson.people("{}"))

    @Test fun cuerposParaGoogle() {
        assertEquals("""{"type":"user","role":"writer","emailAddress":"a@b.com"}""", SharingJson.invite("a@b.com", Access.EDIT))
        assertEquals("""{"role":"reader"}""", SharingJson.role(Access.VIEW))
    }

    @Test fun sePuedeCompartir() {
        assertTrue(SharingJson.canShare("""{"capabilities":{"canShare":true}}"""))
        assertFalse(SharingJson.canShare("""{"capabilities":{"canShare":false}}"""))
        assertFalse(SharingJson.canShare("{}"))
    }

    @Test fun correos() {
        for (ok in listOf("a@b.com", "ana.p+judo@gmail.com", " a@b.com ")) assertTrue(ok, isEmail(ok))
        for (bad in listOf("", "ana", "ana@", "@b.com", "a b@c.com", "a@b", "a@b.com, c@d.com")) assertFalse(bad, isEmail(bad))
    }

    @Test fun nombreDeArchivoSeguro() {
        assertEquals("Grupo A.xlsx", excelFileName("Grupo A"))
        assertEquals("a_b_c.xlsx", excelFileName("a/b\\c"))
        assertEquals("lista.xlsx", excelFileName(" .. "))
    }
}
