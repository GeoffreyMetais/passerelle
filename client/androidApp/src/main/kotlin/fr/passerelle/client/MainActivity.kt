package fr.passerelle.client

import android.content.ContentResolver
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import fr.passerelle.client.core.platform.PickedFile
import fr.passerelle.client.feature.shares.presentation.IncomingSharePayload
import fr.passerelle.client.ui.PasserelleAppRoot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val incomingShareFlow = MutableStateFlow<IncomingSharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        disableNavigationBarContrastScrim()
        handleIntent(intent)
        setContent {
            val incomingShare by incomingShareFlow.collectAsStateWithLifecycle()
            PasserelleAppRoot(
                incomingShare = incomingShare,
                onIncomingShareConsumed = {
                    incomingShareFlow.value = null
                },
                onDarkThemeChanged = ::applySystemBarStyle,
            )
        }
    }

    private fun applySystemBarStyle(darkTheme: Boolean) {
        val barStyle = if (darkTheme) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle,
        )
        disableNavigationBarContrastScrim()
    }

    private fun disableNavigationBarContrastScrim() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val type = intent.type
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (type == "text/plain" && !text.isNullOrEmpty()) {
                    val title = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                    incomingShareFlow.value = IncomingSharePayload.Text(content = text, title = title)
                } else {
                    val uri = @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    if (uri != null) {
                        lifecycleScope.launch {
                            try {
                                val pickedFile = withContext(Dispatchers.IO) {
                                    readUriToPickedFile(contentResolver, uri)
                                }
                                incomingShareFlow.value = IncomingSharePayload.File(pickedFile)
                            } catch (_: Exception) {
                                // Ignore unreadable incoming stream
                            }
                        }
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                if (uris.isNotEmpty()) {
                    lifecycleScope.launch {
                        val pickedFiles = withContext(Dispatchers.IO) {
                            uris.mapNotNull { uri ->
                                runCatching { readUriToPickedFile(contentResolver, uri) }.getOrNull()
                            }
                        }
                        if (pickedFiles.isNotEmpty()) {
                            incomingShareFlow.value = IncomingSharePayload.MultipleFiles(pickedFiles)
                        }
                    }
                }
            }
        }
    }

    private fun readUriToPickedFile(contentResolver: ContentResolver, uri: Uri): PickedFile {
        var name = "shared_file"
        val mimeType: String? = contentResolver.getType(uri)

        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIndex != -1) {
                cursor.getString(nameIndex)?.let { name = it }
            }
        }

        val bytes = contentResolver.openInputStream(uri)?.use { inputStream ->
            inputStream.readBytes()
        } ?: throw IllegalStateException("Unable to read stream from $uri")

        return PickedFile(name = name, mimeType = mimeType, bytes = bytes)
    }
}

