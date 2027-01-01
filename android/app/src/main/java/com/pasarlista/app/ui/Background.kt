package com.pasarlista.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.pasarlista.app.logic.KeyedLocks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Lo que tiene que seguir vivo aunque se cierre la pantalla (salir con «atrás»):
 * los guardados pendientes terminan igual, y un candado por lista hace que nunca
 * se lea o escriba una lista mientras otra marca de esa lista se está guardando.
 */
object Background {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val listLocks = KeyedLocks()

    /** Marcas y fotos aún sin guardar (de cualquier pantalla). */
    var pending by mutableIntStateOf(0)
}
