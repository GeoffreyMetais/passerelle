package fr.passerelle.client.feature.files.ui.markdown

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import fr.passerelle.client.core.designsystem.theme.Spacing

private class MermaidBridge(
    private val onRendered: (Int) -> Unit,
    private val onFailed: () -> Unit,
) {
    @JavascriptInterface
    fun reportHeight(heightDp: Int) {
        onRendered(heightDp)
    }

    @JavascriptInterface
    fun reportError() {
        onFailed()
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun MermaidDiagramView(
    source: String,
    isDarkTheme: Boolean,
    modifier: Modifier,
    fallback: @Composable () -> Unit,
) {
    var failed by remember(source, isDarkTheme) { mutableStateOf(false) }
    var renderedHeightDp by remember(source, isDarkTheme) { mutableIntStateOf(0) }

    if (failed) {
        fallback()
        return
    }

    val html = remember(source, isDarkTheme) { buildMermaidHtml(source, isDarkTheme) }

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
            val targetHeight = if (renderedHeightDp > 0) renderedHeightDp.coerceIn(80, 2400).dp else 120.dp
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.domStorageEnabled = false
                        isVerticalScrollBarEnabled = false
                        webViewClient = object : WebViewClient() {
                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                post { failed = true }
                            }
                        }
                        addJavascriptInterface(
                            MermaidBridge(
                                onRendered = { h -> post { renderedHeightDp = h } },
                                onFailed = { post { failed = true } },
                            ),
                            "PasserelleMermaid",
                        )
                        loadDataWithBaseURL(
                            "https://cdn.jsdelivr.net/",
                            html,
                            "text/html",
                            "UTF-8",
                            null,
                        )
                    }
                },
                update = { webView ->
                    if (webView.tag != html) {
                        webView.tag = html
                        webView.loadDataWithBaseURL(
                            "https://cdn.jsdelivr.net/",
                            html,
                            "text/html",
                            "UTF-8",
                            null,
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(targetHeight),
            )
            if (renderedHeightDp == 0) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}

private fun escapeForJsString(raw: String): String = buildString(raw.length + 16) {
    for (c in raw) {
        when (c) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '<' -> append("\\u003C")
            '>' -> append("\\u003E")
            '&' -> append("\\u0026")
            else -> append(c)
        }
    }
}

private fun buildMermaidHtml(source: String, isDarkTheme: Boolean): String {
    val jsSource = escapeForJsString(source)
    val theme = if (isDarkTheme) "dark" else "default"
    return """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1">
          <style>
            html,body{margin:0;padding:0;background:transparent;overflow-x:auto;overflow-y:hidden;}
            #out{display:flex;justify-content:center;padding:4px;}
            #out svg{max-width:100%;height:auto;}
          </style>
        </head>
        <body>
          <div id="out"></div>
          <script>
            (function(){
              var src = "$jsSource";
              var s = document.createElement('script');
              s.src = 'https://cdn.jsdelivr.net/npm/mermaid@11/dist/mermaid.min.js';
              s.async = true;
              s.onload = function(){
                if (!window.mermaid) { PasserelleMermaid.reportError(); return; }
                try {
                  window.mermaid.initialize({ startOnLoad: false, securityLevel: 'strict', theme: '$theme' });
                  window.mermaid.render('mmd-android', src).then(function(res){
                    var out = document.getElementById('out');
                    out.innerHTML = res.svg;
                    requestAnimationFrame(function(){
                      var h = Math.ceil(out.getBoundingClientRect().height) + 12;
                      PasserelleMermaid.reportHeight(h > 0 ? h : 160);
                    });
                  }).catch(function(){ PasserelleMermaid.reportError(); });
                } catch (_) {
                  PasserelleMermaid.reportError();
                }
              };
              s.onerror = function(){ PasserelleMermaid.reportError(); };
              document.head.appendChild(s);
            })();
          </script>
        </body>
        </html>
    """.trimIndent()
}
