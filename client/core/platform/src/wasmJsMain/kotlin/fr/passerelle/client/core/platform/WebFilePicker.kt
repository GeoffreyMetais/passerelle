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
