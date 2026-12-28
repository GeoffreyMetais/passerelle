@file:OptIn(
    kotlin.io.encoding.ExperimentalEncodingApi::class,
    kotlin.js.ExperimentalWasmJsInterop::class,
)

package fr.passerelle.client.feature.files.ui.markdown

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.theme.Spacing
import kotlinx.coroutines.await
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.io.encoding.Base64
import kotlin.js.Promise

@JsFun(
    """
    async (source, isDark) => {
        if (!window.mermaid) {
            if (!window.__passerelleMermaidPromise) {
                window.__passerelleMermaidPromise = new Promise((resolve, reject) => {
                    const s = document.createElement('script');
                    s.src = 'https://cdn.jsdelivr.net/npm/mermaid@11/dist/mermaid.min.js';
                    s.async = true;
                    s.onload = () => window.mermaid ? resolve(window.mermaid) : reject(new Error('mermaid missing'));
                    s.onerror = () => reject(new Error('mermaid load failed'));
                    document.head.appendChild(s);
                });
            }
            await window.__passerelleMermaidPromise;
        }
        window.__passerelleMmdSeq = (window.__passerelleMmdSeq || 0) + 1;
        window.mermaid.initialize({
            startOnLoad: false,
            securityLevel: 'strict',
            theme: isDark ? 'dark' : 'default'
        });
        const rendered = await window.mermaid.render('passerelle-wasm-mmd-' + window.__passerelleMmdSeq, source);
        const parser = new DOMParser();
        const doc = parser.parseFromString(rendered.svg, 'image/svg+xml');
        const svgEl = doc.documentElement;
        let w = 640;
        let h = 360;
        const vb = svgEl.getAttribute('viewBox');
        if (vb) {
            const parts = vb.trim().split(/[\s,]+/).map(Number);
            if (parts.length === 4 && parts[2] > 0 && parts[3] > 0) {
                w = Math.ceil(parts[2]);
                h = Math.ceil(parts[3]);
            }
        } else {
            const attrW = parseFloat(svgEl.getAttribute('width') || '');
            const attrH = parseFloat(svgEl.getAttribute('height') || '');
            if (attrW > 0 && attrH > 0) {
                w = Math.ceil(attrW);
                h = Math.ceil(attrH);
            }
        }
        svgEl.setAttribute('width', String(w));
        svgEl.setAttribute('height', String(h));
        const serialized = new XMLSerializer().serializeToString(svgEl);
        const svgUrl = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(serialized);

        return await new Promise((resolve, reject) => {
            const img = new Image();
            img.onload = () => {
                try {
                    const scale = Math.min(window.devicePixelRatio || 2, 2);
                    const canvas = document.createElement('canvas');
                    canvas.width = Math.max(1, Math.min(Math.ceil(w * scale), 3200));
                    canvas.height = Math.max(1, Math.min(Math.ceil(h * scale), 3200));
                    const ctx = canvas.getContext('2d');
                    if (!ctx) {
                        reject(new Error('canvas 2d context unavailable'));
                        return;
                    }
                    ctx.scale(canvas.width / w, canvas.height / h);
                    ctx.drawImage(img, 0, 0, w, h);
                    const dataUrl = canvas.toDataURL('image/png');
                    const prefix = 'data:image/png;base64,';
                    if (!dataUrl.startsWith(prefix)) {
                        reject(new Error('unexpected canvas output'));
                        return;
                    }
                    resolve(dataUrl.slice(prefix.length));
                } catch (err) {
                    reject(err);
                }
            };
            img.onerror = () => reject(new Error('svg rasterization failed'));
            img.src = svgUrl;
        });
    }
    """
)
private external fun jsRenderMermaidPngBase64(source: String, isDark: Boolean): Promise<JsString>

@Composable
internal actual fun MermaidDiagramView(
    source: String,
    isDarkTheme: Boolean,
    modifier: Modifier,
    fallback: @Composable () -> Unit,
) {
    var bitmap by remember(source, isDarkTheme) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(source, isDarkTheme) { mutableStateOf(false) }

    LaunchedEffect(source, isDarkTheme) {
        bitmap = null
        failed = false
        val decoded = runCatching {
            val base64Png = jsRenderMermaidPngBase64(source, isDarkTheme).await<JsString>().toString()
            Base64.decode(base64Png).decodeToImageBitmap()
        }.getOrNull()
        if (decoded != null) {
            bitmap = decoded
        } else {
            failed = true
        }
    }

    if (failed) {
        fallback()
        return
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.small,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.sm),
            contentAlignment = Alignment.Center,
        ) {
            val rendered = bitmap
            if (rendered != null) {
                val ratio = (rendered.width.toFloat() / rendered.height.toFloat().coerceAtLeast(1f))
                    .coerceIn(0.4f, 4f)
                Image(
                    bitmap = rendered,
                    contentDescription = "Mermaid diagram",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .aspectRatio(ratio, matchHeightConstraintsFirst = false),
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(Spacing.md)
                        .size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}
