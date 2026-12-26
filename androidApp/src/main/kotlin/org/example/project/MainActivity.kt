package org.example.project

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import org.example.project.platform.AndroidContextHolder

class MainActivity : ComponentActivity() {

    private val openTextFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val callback = AndroidContextHolder.onTextFilePicked
        AndroidContextHolder.onTextFilePicked = null
        if (uri == null) {
            callback?.invoke(null)
        } else {
            val text = runCatching {
                contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
            callback?.invoke(text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_RasadStock)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AndroidContextHolder.appContext = applicationContext
        AndroidContextHolder.textFilePicker = {
            openTextFile.launch(
                arrayOf(
                    "text/*",
                    "text/csv",
                    "text/tab-separated-values",
                    "application/csv",
                    "application/vnd.ms-excel",
                ),
            )
        }

        setContent {
            App()
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
