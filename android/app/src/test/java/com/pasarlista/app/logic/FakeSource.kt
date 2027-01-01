package com.pasarlista.app.logic

class FakeSource(
    private val sheets: LinkedHashMap<String, MutableList<MutableList<Any?>>>,
    private val name: String = "Prueba",
) : ListSource {
    val writes = mutableListOf<String>()

    override suspend fun title() = name
    override suspend fun sheetNames() = sheets.keys.toList()
    override suspend fun values(sheet: String): List<List<Any?>> = sheets.getValue(sheet).map { it.toList() }
    override suspend fun write(sheet: String, row: Int, col: Int, value: Boolean) {
        val r = sheets.getValue(sheet)[row - 1]
        while (r.size < col) r.add(null)
        r[col - 1] = value
        writes += "$sheet!$row,$col=$value"
    }

    companion object {
        fun of(vararg sheets: Pair<String, List<List<Any?>>>) = FakeSource(
            LinkedHashMap(sheets.associate { (n, rows) -> n to rows.map { it.toMutableList() }.toMutableList() }))
    }
}
