package com.pasarlista.app.excel

import com.pasarlista.app.excel.XlsxFixture.t
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class SafeWriteTest {
    @get:Rule val tmp = TemporaryFolder()

    private val original = XlsxFixture.build(
        listOf("OCTUBRE" to """<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="inlineStr"><is><t>L 2</t></is></c></row>
            <row r="2"><c r="A2" t="inlineStr"><is><t>ANA</t></is></c><c r="B2" t="b"><v>0</v></c></row>"""),
        listOf(t("NOMBRE")),
    )
    private val updated = Xlsx(original).withBoolean("OCTUBRE", 2, 2, true)

    /** "Archivo" en memoria con escritura configurable. */
    private class FakeFile(var bytes: ByteArray) {
        var writes = 0
        var onWrite: (ByteArray) -> ByteArray = { it }
        fun write(b: ByteArray) { writes++; bytes = onWrite(b) }
    }

    private fun run(file: FakeFile) = safeOverwrite(
        original = original, updated = updated, backup = tmp.root.resolve("copias/x.xlsx"),
        write = file::write, read = { file.bytes },
        isSaved = { cellIs(it, "OCTUBRE", 2, 2, true) },
    )

    @Test fun guardaYDejaCopia() {
        val file = FakeFile(original)
        run(file)
        assertArrayEquals(updated, file.bytes)
        assertArrayEquals(original, tmp.root.resolve("copias/x.xlsx").readBytes())
        assertTrue(cellIs(file.bytes, "OCTUBRE", 2, 2, true))
    }

    @Test fun siFallaLaEscrituraRestauraElOriginal() {
        val file = FakeFile(original)
        file.onWrite = { b -> if (file.writes == 1) { file.bytes = b.copyOf(10); throw IOException("disco lleno") } else b }
        assertThrows(SaveFailedException::class.java) { run(file) }
        assertArrayEquals(original, file.bytes)
    }

    @Test fun siQuedaBasuraRestauraElOriginal() {
        val file = FakeFile(original)
        file.onWrite = { b -> if (file.writes == 1) b.copyOf(b.size / 2) else b }
        assertThrows(SaveFailedException::class.java) { run(file) }
        assertArrayEquals(original, file.bytes)
    }

    @Test fun siLaCasillaNoQuedaBienRestauraElOriginal() {
        val file = FakeFile(original)
        file.onWrite = { b -> if (file.writes == 1) original else b }
        assertThrows(SaveFailedException::class.java) { run(file) }
        assertArrayEquals(original, file.bytes)
        assertTrue(file.writes == 2)
    }

    @Test fun siNoSePuedeHacerLaCopiaNoTocaElArchivo() {
        val file = FakeFile(original)
        tmp.root.resolve("copias").writeText("no soy una carpeta")
        assertThrows(SaveFailedException::class.java) { run(file) }
        assertTrue(file.writes == 0)
    }

    @Test fun cellIsConBasuraEsFalse() = assertFalse(cellIs(byteArrayOf(1, 2, 3), "OCTUBRE", 2, 2, true))
}
