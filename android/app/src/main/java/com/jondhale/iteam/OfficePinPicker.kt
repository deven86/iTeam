package com.jondhale.iteam

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch

/** Attendance → Rules & settings → Office location: move the map so the pin sits on the office, then set it.
 *  OpenStreetMap in a web view (no Google Maps key needed); the circle shows the allowed punch distance. */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfficePinPicker(lat: Double, lon: Double, radius: Double, onPick: (Double, Double) -> Unit, onCancel: () -> Unit) {
    val has = lat != 0.0 || lon != 0.0
    var cLat by remember { mutableDoubleStateOf(if (has) lat else 19.0760) }   // Mumbai until the map or "my location" moves it
    var cLon by remember { mutableDoubleStateOf(if (has) lon else 72.8777) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val html = """
<!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>html,body,#m{height:100%;margin:0}#pin{position:absolute;left:50%;top:50%;z-index:999;font-size:40px;transform:translate(-50%,-92%);pointer-events:none}</style></head>
<body><div id="m"></div><div id="pin">📍</div><script>
var map=L.map('m').setView([$cLat,$cLon],${if (has) 17 else 12});
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'© OpenStreetMap'}).addTo(map);
var circle=L.circle(map.getCenter(),{radius:$radius,color:'#2979ff',weight:1,fillOpacity:0.12}).addTo(map);
function tell(){var c=map.getCenter();circle.setLatLng(c);Pin.moved(c.lat,c.lng);}
map.on('move',tell);tell();
function go(a,b){map.setView([a,b],17);}
</script></body></html>"""
    androidx.compose.ui.window.Dialog(onCancel, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(topBar = { TopAppBar(title = { Text(tr("Office on the map")) }, navigationIcon = { IconButton(onCancel) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
                bottomBar = {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(14.dp)) {
                        Text("%.5f, %.5f · ${radius.toInt()} m".format(cLat, cLon), style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.padding(top = 6.dp)) {
                            OutlinedButton({
                                app_locate(scope, ctx) { a, b -> web?.evaluateJavascript("go($a,$b)", null) }
                            }, shape = RoundedCornerShape(50)) { Text(tr("My location")) }
                            Spacer(Modifier.width(8.dp))
                            Button({ onPick(cLat, cLon) }, Modifier.weight(1f), shape = RoundedCornerShape(50)) { Text(tr("Set the office here")) }
                        }
                    }
                }) { pad ->
                AndroidView(factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        addJavascriptInterface(object { @JavascriptInterface fun moved(a: Double, b: Double) { post { cLat = a; cLon = b } } }, "Pin")
                        loadDataWithBaseURL("https://iteamchat.in/", html, "text/html", "utf-8", null)
                        web = this
                    }
                }, modifier = Modifier.padding(pad).fillMaxSize())
            }
        }
    }
}

private fun app_locate(scope: kotlinx.coroutines.CoroutineScope, ctx: android.content.Context, done: (Double, Double) -> Unit) {
    scope.launch(kotlinx.coroutines.Dispatchers.Main) {
        val l = runCatching { Nearby.locate(ctx, precise = true) }.getOrNull()
        if (l != null) done(l.latitude, l.longitude)
    }
}
