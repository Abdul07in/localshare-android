package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassIconButton
import com.example.ui.theme.MonoTextStyle

private class WebViewSessionHolder {
    var container: FrameLayout? = null
    var webView: WebView? = null
    var customView: View? = null
    var customViewCallback: WebChromeClient.CustomViewCallback? = null
    var isDestroyed: Boolean = false

    fun exitCustomView() {
        val currentCustom = customView
        val currentCallback = customViewCallback
        customView = null
        customViewCallback = null
        if (currentCustom != null) {
            container?.removeView(currentCustom)
        }
        runCatching { currentCallback?.onCustomViewHidden() }
        if (!isDestroyed) {
            webView?.visibility = View.VISIBLE
        }
    }

    fun destroySafely(skipBlankLoad: Boolean) {
        if (isDestroyed) return
        isDestroyed = true
        exitCustomView()
        val wv = webView ?: return
        webView = null
        runCatching { wv.stopLoading() }
        runCatching { wv.onPause() }
        if (!skipBlankLoad) {
            // Release active sockets/media streams gracefully before tearing down WebView.
            runCatching { wv.loadUrl("about:blank") }
        }
        runCatching { wv.webChromeClient = null }
        runCatching { wv.webViewClient = WebViewClient() }
        runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
        runCatching { wv.removeAllViews() }
        runCatching { wv.destroy() }
        container = null
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPreviewScreen(
    url: String,
    port: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var reloadKey by remember { mutableIntStateOf(0) }
    var renderCrashed by remember { mutableStateOf(false) }
    var wasSystemKill by remember { mutableStateOf(false) }
    var hasCustomView by remember { mutableStateOf(false) }
    val holder = remember(reloadKey) { WebViewSessionHolder() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val surfaceBackgroundArgb = MaterialTheme.colorScheme.surface.toArgb()

    BackHandler(onBack = onBack)
    BackHandler(enabled = hasCustomView) {
        holder.exitCustomView()
        hasCustomView = false
    }

    DisposableEffect(lifecycleOwner, holder) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = holder.webView ?: return@LifecycleEventObserver
            if (holder.isDestroyed) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching { wv.onResume() }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                -> runCatching { wv.onPause() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            hasCustomView = false
            holder.destroySafely(skipBlankLoad = renderCrashed)
        }
    }

    val triggerReload: () -> Unit = {
        if (renderCrashed || holder.webView == null || holder.isDestroyed) {
            hasCustomView = false
            renderCrashed = false
            wasSystemKill = false
            reloadKey++
        } else {
            holder.webView?.reload()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        GlassCard(
            shape = RoundedCornerShape(24.dp),
            contentPadding = 6.dp,
            elevated = true,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    visualSize = 38.dp,
                    modifier = Modifier.testTag("web_preview_toolbar_back"),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.web_preview_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = url,
                        style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                GlassIconButton(
                    onClick = triggerReload,
                    icon = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.web_preview_reload),
                    visualSize = 38.dp,
                    modifier = Modifier.testTag("web_preview_toolbar_reload"),
                )
            }
        }

        if (renderCrashed) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                GlassCard(
                    modifier = Modifier.widthIn(max = 420.dp),
                    shape = RoundedCornerShape(28.dp),
                    contentPadding = 24.dp,
                    elevated = true,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = stringResource(
                                if (wasSystemKill) {
                                    R.string.web_preview_oom_title
                                } else {
                                    R.string.web_preview_crashed_title
                                },
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.web_preview_crashed_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("web_preview_back_button"),
                            ) {
                                Text(text = stringResource(R.string.web_preview_go_back))
                            }
                            Button(
                                onClick = triggerReload,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("web_preview_reload_button"),
                            ) {
                                Text(text = stringResource(R.string.web_preview_reload))
                            }
                        }
                    }
                }
            }
        } else {
            key(reloadKey) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(24.dp)),
                    factory = { ctx ->
                        val container = FrameLayout(ctx).apply {
                            setBackgroundColor(surfaceBackgroundArgb)
                        }
                        holder.container = container
                        val webView = WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mediaPlaybackRequiresUserGesture = false
                            // Use an opaque background matching theme surface to avoid costly transparent compositing.
                            setBackgroundColor(surfaceBackgroundArgb)
                            webChromeClient = object : WebChromeClient() {
                                override fun getDefaultVideoPoster(): Bitmap =
                                    Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

                                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                    if (view == null || holder.isDestroyed) {
                                        runCatching { callback?.onCustomViewHidden() }
                                        return
                                    }
                                    if (holder.customView != null) {
                                        runCatching { callback?.onCustomViewHidden() }
                                        return
                                    }
                                    holder.customView = view
                                    holder.customViewCallback = callback
                                    hasCustomView = true
                                    this@apply.visibility = View.GONE
                                    container.addView(
                                        view,
                                        FrameLayout.LayoutParams(
                                            FrameLayout.LayoutParams.MATCH_PARENT,
                                            FrameLayout.LayoutParams.MATCH_PARENT,
                                        ),
                                    )
                                }

                                override fun onHideCustomView() {
                                    holder.exitCustomView()
                                    hasCustomView = false
                                }
                            }
                            // Restrict navigation strictly to the local embedded server origin and handle renderer crashes.
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val reqUrl = request?.url ?: return true
                                    val scheme = reqUrl.scheme ?: return true
                                    if (scheme != "http" && scheme != "https") return true
                                    val host = reqUrl.host ?: return true
                                    val isLocalOrigin = (host == "127.0.0.1" || host == "localhost") &&
                                        (reqUrl.port == port || reqUrl.port == -1)
                                    return !isLocalOrigin
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?,
                                ): Boolean {
                                    if (view !== holder.webView) return false
                                    val killedBySystem = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        detail?.didCrash() == false
                                    } else {
                                        false
                                    }
                                    // Immediately detach and destroy the dead WebView so Chromium does not kill the app.
                                    holder.destroySafely(skipBlankLoad = true)
                                    hasCustomView = false
                                    wasSystemKill = killedBySystem
                                    renderCrashed = true
                                    return true
                                }
                            }
                            loadUrl(url)
                        }
                        holder.webView = webView
                        container.addView(
                            webView,
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                            ),
                        )
                        container
                    },
                    update = { container ->
                        container.setBackgroundColor(surfaceBackgroundArgb)
                        if (!holder.isDestroyed) {
                            holder.webView?.setBackgroundColor(surfaceBackgroundArgb)
                        }
                    },
                    onRelease = { _ ->
                        hasCustomView = false
                        holder.destroySafely(skipBlankLoad = renderCrashed)
                    },
                )
            }
        }
    }
}
