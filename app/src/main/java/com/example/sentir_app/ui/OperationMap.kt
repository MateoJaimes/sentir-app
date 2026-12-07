package com.example.sentir_app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import com.example.sentir_app.domain.*
import org.json.JSONArray
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OperationMap(requests: List<Request>, teams: List<Team>, obstacles: List<Obstacle>, origin: Point?,
    modifier: Modifier = Modifier, onRequest: (Request) -> Unit) {
    val latestRequests by rememberUpdatedState(requests)
    val latestClick by rememberUpdatedState(onRequest)
    val data=JSONObject().put("requests",JSONArray(requests.map { r -> JSONObject().put("id",r.id).put("name",r.type.name)
        .put("ref",r.reference).put("lat",r.point.lat).put("lon",r.point.lon).put("urgency",r.urgency).put("people",r.people) }))
        .put("teams",JSONArray(teams.map { t -> JSONObject().put("name",t.ref.name).put("lat",t.point.lat).put("lon",t.point.lon) }))
        .put("obstacles",JSONArray(obstacles.map { o -> JSONObject().put("name",o.type.name).put("state",o.state).put("count",o.confirmations)
            .put("lat",o.point.lat).put("lon",o.point.lon) }))
        .put("origin", origin?.let { JSONObject().put("lat",it.lat).put("lon",it.lon) } ?: JSONObject.NULL).toString()
    AndroidView(modifier=modifier.clipToBounds(), factory={ context ->
        WebView(context).apply {
            layoutParams=ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
            // Leaflet is small; software composition also renders reliably on emulator GPUs.
            setLayerType(View.LAYER_TYPE_SOFTWARE,null)
            settings.javaScriptEnabled=true
            settings.allowFileAccess=false; settings.allowContentAccess=false
            settings.domStorageEnabled=false
            settings.cacheMode=WebSettings.LOAD_NO_CACHE
            settings.mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.userAgentString="SENTIR-Android/1.0"
            webViewClient=object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if(request.url.host != "sentir.local") return null
                    val asset=when(request.url.path) {
                        "/map.html" -> "map.html"; "/leaflet/leaflet.js" -> "leaflet/leaflet.js"; "/leaflet/leaflet.css" -> "leaflet/leaflet.css"; else -> return WebResourceResponse("text/plain","UTF-8",404,"Not found",emptyMap(),null)
                    }
                    val mime=when { asset.endsWith(".js") -> "application/javascript"; asset.endsWith(".css") -> "text/css"; else -> "text/html" }
                    return WebResourceResponse(mime,"UTF-8",context.assets.open(asset))
                }
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri=request.url
                    if(uri.scheme == "sentir" && uri.host == "solicitud") {
                        latestRequests.find { it.id == uri.lastPathSegment }?.let { latestClick(it) }
                    }
                    if(uri.scheme == "https" && uri.host == "www.openstreetmap.org" && uri.path == "/copyright") {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,uri)) }
                    }
                    // No remote document can load into the local map WebView.
                    return true
                }
                override fun onPageFinished(view: WebView, url: String) {
                    (view.tag as? String)?.let { view.evaluateJavascript("window.renderData($it)",null) }
                }
            }
            loadUrl("https://sentir.local/map.html")
        }
    }, update={ view ->
        if(view.tag != data) { view.tag=data; view.evaluateJavascript("if(window.renderData) window.renderData($data)",null) }
    }, onRelease={ view -> view.stopLoading(); view.destroy() })
}
