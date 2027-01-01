package com.pasarlista.app

import androidx.activity.SystemBarStyle
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.FileProvider
import com.pasarlista.app.google.GoogleAuth
import com.pasarlista.app.ui.App
import com.pasarlista.app.ui.AppViewModel
import com.pasarlista.app.ui.PasarListaTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private var photoKey: String? = null
    private lateinit var cameraUri: Uri
    private lateinit var auth: GoogleAuth

    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val key = photoKey
        photoKey = null
        if (ok && key != null) vm.onPhotoTaken(key, cameraUri)
    }

    private val pickExcel = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.onExcelPicked(uri) else vm.reselectId = null
    }

    private val createExcel = registerForActivityResult(ActivityResultContracts.CreateDocument(XLSX_MIME)) { uri ->
        if (uri != null) vm.onNewExcelChosen(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        photoKey = savedInstanceState?.getString(KEY_PHOTO)
        auth = GoogleAuth(this, vm.accounts)
        vm.auth = auth
        cameraUri = FileProvider.getUriForFile(this, "$packageName.fotos", File(cacheDir, "camara.jpg"))
        setContent {
            PasarListaTheme {
                App(
                    vm,
                    onTakePhoto = { key ->
                        photoKey = key
                        try {
                            takePicture.launch(cameraUri)
                        } catch (e: ActivityNotFoundException) {
                            photoKey = null
                            vm.error = "No hay app de cámara en el móvil."
                        }
                    },
                    onPickExcel = { pickExcel.launch(arrayOf(XLSX_MIME)) },
                    onCreateExcel = { name -> createExcel.launch("$name.xlsx") },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PHOTO, photoKey)
    }

    override fun onDestroy() {
        if (vm.auth === auth) vm.auth = null
        super.onDestroy()
    }

    private companion object {
        const val KEY_PHOTO = "photoKey"
        const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    }
}
