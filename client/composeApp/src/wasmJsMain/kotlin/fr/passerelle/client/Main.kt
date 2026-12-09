@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package fr.passerelle.client

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import fr.passerelle.client.core.platform.PickedFile
import fr.passerelle.client.di.initKoin
import fr.passerelle.client.feature.shares.presentation.IncomingSharePayload
import fr.passerelle.client.ui.PasserelleAppRoot
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.io.encoding.Base64

@JsFun("() => { if (window.__hidePasserelleSplash) window.__hidePasserelleSplash(); }")
private external fun hideSplashScreen()

@JsFun("""
    function initDragAndDrop(onFileDropped) {
        window.addEventListener('dragover', function(e) {
            e.preventDefault();
        });
        window.addEventListener('drop', async function(e) {
            e.preventDefault();
            const files = e.dataTransfer && e.dataTransfer.files;
            if (files && files.length > 0) {
                const file = files[0];
                try {
                    const buffer = await file.arrayBuffer();
                    const u8arr = new Uint8Array(buffer);
                    let binary = '';
                    let len = u8arr.byteLength;
                    for (let i = 0; i < len; i++) {
                        binary += String.fromCharCode(u8arr[i]);
                    }
                    let base64 = btoa(binary);
                    let base64Url = base64.replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
                    onFileDropped(file.name, file.type || '', base64Url);
                } catch (err) {
                    console.error('Failed to read dropped file', err);
                }
            }
        });
    }
""")
private external fun initDragAndDrop(onFileDropped: (String, String, String) -> Unit)

val incomingShareFlow = MutableStateFlow<IncomingSharePayload?>(null)

@OptIn(ExperimentalComposeUiApi::class, DelicateCoroutinesApi::class)
fun main() {
    initKoin()
    val body = document.body ?: return

    val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    initDragAndDrop { name, mimeType, b64Str ->
        val scope = CoroutineScope(Dispatchers.Default)
        scope.launch {
            try {
                val bytes = b64.decode(b64Str)
                val picked = PickedFile(
                    name = name,
                    mimeType = mimeType.takeIf { it.isNotEmpty() },
                    bytes = bytes,
                )
                incomingShareFlow.value = IncomingSharePayload.File(picked)
            } catch (e: Throwable) {
                // Ignore decoding error
            }
        }
    }

    ComposeViewport(body) {
        LaunchedEffect(Unit) {
            hideSplashScreen()
        }
        val incomingShare by incomingShareFlow.collectAsState()
        PasserelleAppRoot(
            incomingShare = incomingShare,
            onIncomingShareConsumed = {
                incomingShareFlow.value = null
            },
        )
    }
}
