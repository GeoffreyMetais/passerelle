@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package fr.passerelle.client.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLInputElement
import org.w3c.files.File
import kotlin.io.encoding.Base64
import kotlin.js.Promise

@JsFun("""
async (file) => {
    const buffer = await file.arrayBuffer();
    const u8arr = new Uint8Array(buffer);
    let binary = '';
    const len = u8arr.byteLength;
    for (let i = 0; i < len; i++) {
        binary += String.fromCharCode(u8arr[i]);
    }
    const base64 = btoa(binary);
    return base64.replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
""")
private external fun jsReadFileAsBase64Url(file: File): Promise<JsString>

@Composable
actual fun rememberFilePickerLauncher(
    onFilePicked: (PickedFile) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val scope = remember { CoroutineScope(Dispatchers.Default) }
    val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    return remember {
        {
            val input = (document.createElement("input") as HTMLInputElement).apply {
                type = "file"
                multiple = false
                style.display = "none"
            }
            document.body?.appendChild(input)

            input.onchange = { _ ->
                val files = input.files
                if (files != null && files.length > 0) {
                    val file = files.item(0)
                    if (file != null) {
                        scope.launch {
                            try {
                                val b64Str = jsReadFileAsBase64Url(file).await<JsString>().toString()
                                val bytes = b64.decode(b64Str)
                                val picked = PickedFile(
                                    name = file.name,
                                    mimeType = file.type.takeIf { it.isNotEmpty() },
                                    bytes = bytes,
                                )
                                onFilePicked(picked)
                            } catch (e: Exception) {
                                onError(e.message ?: "Failed to read web file")
                            } finally {
                                input.remove()
                            }
                        }
                    } else {
                        input.remove()
                    }
                } else {
                    input.remove()
                }
            }

            input.click()
        }
    }
}

@JsFun("""
(dragEvent) => {
    const dt = dragEvent && dragEvent.dataTransfer;
    if (!dt || !dt.types) return false;
    for (let i = 0; i < dt.types.length; i++) {
        if (dt.types[i] === 'Files') return true;
    }
    return false;
}
""")
private external fun jsHasFiles(event: org.w3c.dom.events.Event): Boolean

@JsFun("""
(dragEvent) => {
    const dt = dragEvent && dragEvent.dataTransfer;
    return (dt && dt.files) ? dt.files.length : 0;
}
""")
private external fun jsDroppedFileCount(event: org.w3c.dom.events.Event): Int

@JsFun("""
(dragEvent, index) => {
    const dt = dragEvent && dragEvent.dataTransfer;
    return (dt && dt.files) ? dt.files.item(index) : null;
}
""")
private external fun jsDroppedFileAt(event: org.w3c.dom.events.Event, index: Int): File?

@Composable
actual fun rememberMultiFilePickerLauncher(
    onFilesPicked: (List<PickedFile>) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val scope = remember { CoroutineScope(Dispatchers.Default) }
    val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    return remember {
        {
            val input = (document.createElement("input") as HTMLInputElement).apply {
                type = "file"
                multiple = true
                style.display = "none"
            }
            document.body?.appendChild(input)

            input.onchange = { _ ->
                val files = input.files
                if (files != null && files.length > 0) {
                    val fileList = buildList {
                        for (i in 0 until files.length) {
                            files.item(i)?.let(::add)
                        }
                    }
                    scope.launch {
                        try {
                            val picked = fileList.map { file ->
                                val b64Str = jsReadFileAsBase64Url(file).await<JsString>().toString()
                                PickedFile(
                                    name = file.name,
                                    mimeType = file.type.takeIf { it.isNotEmpty() },
                                    bytes = b64.decode(b64Str),
                                )
                            }
                            if (picked.isNotEmpty()) {
                                onFilesPicked(picked)
                            }
                        } catch (e: Exception) {
                            onError(e.message ?: "Failed to read web files")
                        } finally {
                            input.remove()
                        }
                    }
                } else {
                    input.remove()
                }
            }

            input.click()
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
    val currentOnDragStateChanged = androidx.compose.runtime.rememberUpdatedState(onDragStateChanged)
    val currentOnFilesDropped = androidx.compose.runtime.rememberUpdatedState(onFilesDropped)
    val currentOnError = androidx.compose.runtime.rememberUpdatedState(onError)
    val scope = remember { CoroutineScope(Dispatchers.Default) }
    val b64 = remember { Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT) }

    androidx.compose.runtime.DisposableEffect(enabled) {
        if (!enabled) {
            currentOnDragStateChanged.value(false)
            return@DisposableEffect onDispose {}
        }

        val win = kotlinx.browser.window
        var dragDepth = 0

        val onDragEnter: (org.w3c.dom.events.Event) -> Unit = { event ->
            if (jsHasFiles(event)) {
                event.preventDefault()
                dragDepth += 1
                if (dragDepth == 1) {
                    currentOnDragStateChanged.value(true)
                }
            }
        }
        val onDragOver: (org.w3c.dom.events.Event) -> Unit = { event ->
            if (jsHasFiles(event)) {
                event.preventDefault()
            }
        }
        val onDragLeave: (org.w3c.dom.events.Event) -> Unit = { event ->
            if (jsHasFiles(event)) {
                dragDepth = (dragDepth - 1).coerceAtLeast(0)
                if (dragDepth == 0) {
                    currentOnDragStateChanged.value(false)
                }
            }
        }
        val onDrop: (org.w3c.dom.events.Event) -> Unit = { event ->
            if (jsHasFiles(event)) {
                event.preventDefault()
                dragDepth = 0
                currentOnDragStateChanged.value(false)
                val count = jsDroppedFileCount(event)
                val fileList = buildList {
                    for (i in 0 until count) {
                        jsDroppedFileAt(event, i)?.let(::add)
                    }
                }
                if (fileList.isNotEmpty()) {
                    scope.launch {
                        try {
                            val picked = fileList.map { file ->
                                val b64Str = jsReadFileAsBase64Url(file).await<JsString>().toString()
                                PickedFile(
                                    name = file.name,
                                    mimeType = file.type.takeIf { it.isNotEmpty() },
                                    bytes = b64.decode(b64Str),
                                )
                            }
                            if (picked.isNotEmpty()) {
                                currentOnFilesDropped.value(picked)
                            }
                        } catch (e: Exception) {
                            currentOnError.value(e.message ?: "Failed to read dropped files")
                        }
                    }
                }
            }
        }

        win.addEventListener("dragenter", onDragEnter)
        win.addEventListener("dragover", onDragOver)
        win.addEventListener("dragleave", onDragLeave)
        win.addEventListener("drop", onDrop)

        onDispose {
            win.removeEventListener("dragenter", onDragEnter)
            win.removeEventListener("dragover", onDragOver)
            win.removeEventListener("dragleave", onDragLeave)
            win.removeEventListener("drop", onDrop)
            currentOnDragStateChanged.value(false)
        }
    }
}
