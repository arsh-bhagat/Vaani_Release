package com.bithead.shelter.feature.community

import com.bithead.shelter.ui.screens.*

import com.bithead.shelter.ui.localization.uiText
import com.bithead.shelter.ui.localization.tr
import com.bithead.shelter.ui.localization.LocalUiLanguage

import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import com.bithead.shelter.R

import androidx.compose.material3.Text
import android.annotation.SuppressLint
import android.location.Location
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import com.bithead.shelter.ui.walkthrough.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bithead.shelter.ui.components.*
import com.bithead.shelter.ui.theme.*
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.math.abs
import kotlin.math.cos

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LeafletMap(
    filter: String,
    latitude: Double?,
    longitude: Double?,
    accuracyMeters: Float?,
    locationTimestamp: Long?,
    recenterRequest: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var mapError by remember { mutableStateOf<String?>(null) }
    var mapReady by remember { mutableStateOf(false) }
    var mapLoadAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(mapLoadAttempt) {
        delay(8_000L)
        if (!mapReady && mapError == null) mapError = "Map did not finish loading. Tap Retry to reload it."
    }
    val checkMapSize: (WebView) -> Unit = { view ->
        if (view.width > 0 && view.height > 0) {
            view.evaluateJavascript(
                "window.invalidateMapSize && window.invalidateMapSize(); Boolean(window.isMapReady && window.isMapReady());"
            ) { result ->
                if (result == "true" || result == "\"true\"") {
                    mapReady = true
                    mapError = null
                }
            }
        }
    }
    val webView = remember(context, mapLoadAttempt) {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.domStorageEnabled = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.userAgentString = "${settings.userAgentString} VAANI-Android/1.0"
            addJavascriptInterface(object {
                @JavascriptInterface
                fun onMapReady() {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        mapReady = true
                        mapError = null
                    }
                }
            }, "AndroidBridge")
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                    if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        Log.e("VaaniMap", "${message.message()} (${message.sourceId()}:${message.lineNumber()})")
                    }
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.scheme != "https" || request.url.host != "appassets.androidplatform.net") return null
                    val path = request.url.path.orEmpty()
                    val asset = path.removePrefix("/assets/")
                    if (!path.startsWith("/assets/") || asset.contains("..") ||
                        (asset != "leaflet_map.html" && asset != "ui_copy.js" && !asset.startsWith("leaflet/"))) {
                        return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(byteArrayOf()))
                    }
                    val mime = when {
                        asset.endsWith(".html") -> "text/html"
                        asset.endsWith(".css") -> "text/css"
                        asset.endsWith(".js") -> "text/javascript"
                        asset.endsWith(".png") -> "image/png"
                        else -> "text/plain"
                    }
                    return try {
                        WebResourceResponse(mime, if (mime.startsWith("text/")) "UTF-8" else null, context.assets.open(asset))
                    } catch (_: IOException) {
                        WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(byteArrayOf()))
                    }
                }

                override fun onPageFinished(view: WebView, url: String) {
                    (view.tag as? String)?.let { view.evaluateJavascript(it, null) }
                    view.post { checkMapSize(view) }
                    view.postDelayed({ checkMapSize(view) }, 500L)
                    view.postDelayed({ checkMapSize(view) }, 1500L)
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) {
                        mapReady = false
                        mapError = "Map page could not load. Tap Retry to try again."
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
            }
            addOnLayoutChangeListener { view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (right > left && bottom > top) {
                    if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                        view.post { checkMapSize(view as WebView) }
                    }
                }
            }
            loadUrl("https://appassets.androidplatform.net/assets/leaflet_map.html")
        }
    }
    val validLocation = latitude?.isFinite() == true && longitude?.isFinite() == true
    val uiLanguage = LocalUiLanguage.current
    val zonesJson = "[]"
    val script = remember(filter, latitude, longitude, accuracyMeters, locationTimestamp, zonesJson, recenterRequest, uiLanguage) {
        val lat = if (validLocation) latitude.toString() else "null"
        val lng = if (validLocation) longitude.toString() else "null"
        val accuracy = accuracyMeters?.takeIf { it.isFinite() && it > 0f }?.toString() ?: "null"
        val timestamp = locationTimestamp?.takeIf { it > 0L }?.toString() ?: "null"
        buildString {
            append("window.setUiLanguage && window.setUiLanguage(").append(JSONObject.quote(uiLanguage)).append(");")
            append("window.applyNativeState && window.applyNativeState(")
            append(JSONObject.quote(filter)).append(", ").append(lat).append(", ").append(lng)
            append(", ").append(accuracy).append(", ").append(timestamp).append(", ").append(zonesJson).append(");")
            append("window.requestRecenter && window.requestRecenter(").append(recenterRequest).append(");")
        }
    }
    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
        }
    }
    Box(modifier) {
        AndroidView(
            factory = { webView },
            update = { view ->
                if (view.tag != script) {
                    view.tag = script
                    view.evaluateJavascript(script, null)
                }
                view.post { checkMapSize(view) }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (!mapReady) {
            Column(
                Modifier.fillMaxSize().background(ShelterSurface).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (mapError == null) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(uiText("Loading map…"))
                } else {
                    Text(uiText(mapError ?: "Map unavailable"))
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        mapError = null
                        mapReady = false
                        mapLoadAttempt++
                    }) { Text(uiText("Retry map")) }
                }
            }
        }
    }
}

@Composable
internal fun CommunityScreen(
    latitude: Double?,
    longitude: Double?,
    accuracyMeters: Float?,
    locationTimestamp: Long?,
    busy: Boolean = false, failed: Boolean = false,
    refreshLocation: () -> Unit
) {
    var recenter by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val access = rememberMapAccess()
    val hasFix = access.granted && access.enabled && latitude != null && longitude != null
    val list = LocalWalkthrough.current?.lists?.get(2) ?: rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val mapHeight = (maxHeight * 0.55f).coerceIn(240.dp, 460.dp)
        LazyColumn(
            modifier = Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(SafetySpacing.page),
            verticalArrangement = Arrangement.spacedBy(SafetySpacing.gap)
        ) {
            item {
                MapStatus(access, busy, failed, refreshLocation)
            }
            item(key = "map") {
                LeafletMap("All Signals", latitude.takeIf { hasFix }, longitude.takeIf { hasFix },
                    accuracyMeters.takeIf { hasFix }, locationTimestamp.takeIf { hasFix }, recenter,
                    Modifier.fillMaxWidth().height(mapHeight).featureTarget(FeatureHelp.MAP)
                        .clip(MaterialTheme.shapes.medium).border(1.dp, BorderMedium, MaterialTheme.shapes.medium))
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SafetySpacing.gap)) {
                    Action("Show my location", Icons.Outlined.MyLocation, refreshLocation, Modifier.weight(1f),
                        enabled = !busy && (!access.granted || access.enabled))
                    if (hasFix) {
                        FilledTonalIconButton(onClick = { recenter++ }, modifier = Modifier.size(52.dp),
                            shape = MaterialTheme.shapes.medium) {
                            Icon(Icons.Outlined.CenterFocusStrong, uiText("Recenter"))
                        }
                    }
                }
                if (hasFix && locationTimestamp != null) {
                    val locale = java.util.Locale.forLanguageTag(LocalUiLanguage.current)
                    val fmt = java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, locale)
                    Spacer(Modifier.height(8.dp))
                    Caption("Last fix: ${fmt.format(java.util.Date(locationTimestamp))}")
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.medium, color = SurfacePanel) {
                    Column {
                        DestinationRow(uiText("Find nearby care"), Icons.Outlined.LocalHospital) {
                            openLink(context, "geo:0,0?q=nearby+hospital")
                        }
                        HorizontalDivider(color = BorderMedium)
                        DestinationRow(uiText("Nearby police stations"), Icons.Outlined.LocalPolice) {
                            openLink(context, "geo:0,0?q=nearby+police+station")
                        }
                    }
                }
            }
        }
    }
}
