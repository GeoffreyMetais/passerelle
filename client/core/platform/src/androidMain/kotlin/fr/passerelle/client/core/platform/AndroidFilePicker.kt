package fr.passerelle.client.core.platform

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberFilePickerLauncher(
    onFilePicked: (PickedFile) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            try {
                val picked = withContext(Dispatchers.IO) {
                    val contentResolver: ContentResolver = context.contentResolver
                    var name = "unknown_file"
                    var mimeType: String? = contentResolver.getType(uri)

                    contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (cursor.moveToFirst() && nameIndex != -1) {
                            cursor.getString(nameIndex)?.let { name = it }
                        }
                    }

                    val bytes = contentResolver.openInputStream(uri)?.use { inputStream ->
                        inputStream.readBytes()
                    } ?: throw IllegalStateException("Unable to open input stream for $uri")

                    PickedFile(name = name, mimeType = mimeType, bytes = bytes)
                }
                onFilePicked(picked)
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "Failed to pick file")
            }
        }
    }

    return remember(launcher) {
        {
            launcher.launch(arrayOf("*/*"))
        }
    }
}

@Composable
actual fun rememberMultiFilePickerLauncher(
    onFilesPicked: (List<PickedFile>) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            try {
                val picked = withContext(Dispatchers.IO) {
                    val contentResolver: ContentResolver = context.contentResolver
                    uris.map { uri -> readPickedFile(contentResolver, uri) }
                }
                onFilesPicked(picked)
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "Failed to pick files")
            }
        }
    }

    return remember(launcher) {
        {
            launcher.launch(arrayOf("*/*"))
        }
    }
}

@Composable
actual fun rememberPlatformFileDropListener(
    enabled: Boolean,
    onDragStateChanged: (Boolean) -> Unit,
    onFilesDropped: (List<PickedFile>) -> Unit,
    onError: (String) -> Unit,
) {
    // Drag-and-drop file import is only active on the Web target.
}

private fun readPickedFile(contentResolver: ContentResolver, uri: Uri): PickedFile {
    var name = "unknown_file"
    val mimeType: String? = contentResolver.getType(uri)

    contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex != -1) {
            cursor.getString(nameIndex)?.let { name = it }
        }
    }

    val bytes = contentResolver.openInputStream(uri)?.use { inputStream ->
        inputStream.readBytes()
    } ?: throw IllegalStateException("Unable to open input stream for $uri")

    return PickedFile(name = name, mimeType = mimeType, bytes = bytes)
}
