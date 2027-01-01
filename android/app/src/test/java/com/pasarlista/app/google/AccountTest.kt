package com.pasarlista.app.google

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class AccountTest {
    @get:Rule val tmp = TemporaryFolder()
    private val known = SavedAccount(email = "a@b.c", welcomed = true)

    @Test fun estadoSegunLaComprobacion() {
        assertEquals(AccountState.Connected("a@b.c"), accountState(known, null))
        assertEquals(AccountState.Expired("a@b.c"), accountState(known, AuthRequiredException()))
        assertEquals(AccountState.Offline("a@b.c"), accountState(known, IOException()))
        assertEquals(AccountState.Offline("a@b.c"), accountState(known, AuthException("x")))
        val none = SavedAccount()
        assertEquals(AccountState.Disconnected, accountState(none, AuthRequiredException()))
        assertEquals(AccountState.Disconnected, accountState(none, IOException()))
        // Desconectado a propósito: da igual que el permiso siga valiendo
        assertEquals(AccountState.Disconnected, accountState(known.copy(signedOut = true), null))
    }

    @Test fun seGuardaYUnArchivoRotoNoRompe() {
        val f = File(tmp.root, "cuenta.json")
        AccountStore(f).save(known)
        assertEquals(known, AccountStore(f).load())
        f.writeText("{no")
        assertFalse(AccountStore(f).load().welcomed)
    }

    @Test fun correoDeDrive() =
        assertEquals("a@b.c", DriveJson.email("""{"user":{"emailAddress":"a@b.c"}}"""))

    @Test fun un401BorraElTokenYReintentaUnaVez() = runBlocking {
        val used = mutableListOf<String>(); val dropped = mutableListOf<String>(); var n = 0
        val tokens = object : TokenProvider {
            override suspend fun token(interactive: Boolean) = "t${++n}"
            override suspend fun invalidate(token: String) { dropped += token }
        }
        assertEquals("ok", withFreshToken(tokens, true) { used += it; if (it == "t1") throw HttpException(401, ""); "ok" })
        assertEquals(listOf("t1", "t2"), used)
        assertEquals(listOf("t1"), dropped)
        assertThrows(HttpException::class.java) { runBlocking { withFreshToken(tokens, true) { throw HttpException(401, "") } } }
        assertEquals(2, dropped.size)
        assertThrows(HttpException::class.java) { runBlocking { withFreshToken(tokens, true) { throw HttpException(500, "") } } }
        assertEquals(2, dropped.size)
    }
}
