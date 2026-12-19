package fr.passerelle.client.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

data class PickedFile(
    val name: String,
    val mimeType: String?,
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PickedFile) return false
        if (name != other.name) return false
        if (mimeType != other.mimeType) return false
        if (!bytes.contentEquals(other.bytes)) return false
        return true
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + (mimeType?.hashCode() ?: 0)
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

@Composable
expect fun rememberFilePickerLauncher(
    onFilePicked: (PickedFile) -> Unit,
    onError: (String) -> Unit = {},
): () -> Unit

@Composable
expect fun rememberMultiFilePickerLauncher(
    onFilesPicked: (List<PickedFile>) -> Unit,
    onError: (String) -> Unit = {},
): () -> Unit

@Composable
expect fun rememberPlatformFileDropListener(
    enabled: Boolean,
    onDragStateChanged: (Boolean) -> Unit,
    onFilesDropped: (List<PickedFile>) -> Unit,
    onError: (String) -> Unit = {},
)

@Composable
fun Modifier.platformFileDropTarget(
    enabled: Boolean,
    onDragStateChanged: (Boolean) -> Unit,
    onFilesDropped: (List<PickedFile>) -> Unit,
    onError: (String) -> Unit = {},
): Modifier {
    rememberPlatformFileDropListener(
        enabled = enabled,
        onDragStateChanged = onDragStateChanged,
        onFilesDropped = onFilesDropped,
        onError = onError,
    )
    return this
}
