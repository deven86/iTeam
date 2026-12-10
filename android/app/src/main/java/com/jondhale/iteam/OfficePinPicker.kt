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
 *  OpenStreetMap in a web view (no Google Maps key needed); the circle shows the allowed punch distance.
 *
 *  10 Dec 2026 — the map itself never showed on Android (white area, see the web view's size below) and the two
 *  buttons sat under the phone's buttons bar on Android 15+ (now a FullPage). Also made safe for every company: a damaged office position or distance opens the default place instead
 *  of breaking the map; "Set the office here" works only once the map has really loaded (before, with no internet it
 *  silently saved the default place); a company with no office opens near this phone; and a plain note is shown when
 *  the map cannot load or the phone's location cannot be read. */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfficePinPicker(lat: Double, lon: Double, radius: Double, onPick: (Double, Double) -> Unit, onCancel: () -> Unit) {
    // A real place on Earth. 0, 0 means "not set"; anything out of range is treated the same way.
    val has = (lat != 0.0 || lon != 0.0) && lat.isFinite() && lon.isFinite() && kotlin.math.abs(lat) <= 90 && kotlin.math.abs(lon) <= 180
    val meters = if (radius.isFinite()) radius.coerceIn(50.0, 5000.0) else 200.0
    var cLat by remember { mutableDoubleStateOf(if (has) lat else 19.0760) }   // Mumbai until the map or "my location" moves it
    var cLon by remember { mutableDoubleStateOf(if (has) lon else 72.8777) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(false) }     // the map has loaded and told us where it is
    var note by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(7000)
        if (!ready) note = tr("The map needs internet. Check the connection and open it again, or go back and use “Use my current location as the office”.")
    }
    // No office yet: open near this phone (only if Location is already allowed; it never asks here).
    // The position can take some seconds: if the map has been moved by hand meanwhile, it is left where it is.
    LaunchedEffect(ready) {
        if (ready && !has) app_locate(scope, ctx, {}) { a, b ->
            if (kotlin.math.abs(cLat - 19.0760) < 0.002 && kotlin.math.abs(cLon - 72.8777) < 0.002) web?.evaluateJavascript("go($a,$b)", null)
        }
    }
    if (Probe.on) DisposableEffect(Unit) { android.util.Log.i("PROBE", "office map opened"); onDispose { android.util.Log.i("PROBE", "office map left") } }
    val html = remember { """
<!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>html,body,#m{height:100%;margin:0}#pin{position:absolute;left:50%;top:50%;z-index:999;font-size:40px;transform:translate(-50%,-92%);pointer-events:none}</style></head>
<body><div id="m"></div><div id="pin">📍</div><script>
var map=L.map('m').setView([$cLat,$cLon],${if (has) 17 else 12});
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'© OpenStreetMap'}).addTo(map);
var circle=L.circle(map.getCenter(),{radius:$meters,color:'#2979ff',weight:1,fillOpacity:0.12}).addTo(map);
function tell(){var c=map.getCenter();circle.setLatLng(c);Pin.moved(c.lat,c.lng);}
map.on('move',tell);tell();
setTimeout(function(){map.invalidateSize();},400);
function go(a,b){map.setView([a,b],17);}
</script></body></html>""" }
    FullPage(onCancel) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(topBar = { TopAppBar(title = { Text(tr("Office on the map")) }, navigationIcon = { IconButton(onCancel) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
                bottomBar = {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(14.dp)) {
                        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 6.dp))
                        Text(if (ready) String.format(java.util.Locale.US, "%.5f, %.5f · %d m", cLat, cLon, meters.toInt()) else tr("Loading the map…"), style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.padding(top = 6.dp)) {
                            OutlinedButton({
                                note = ""
                                app_locate(scope, ctx, { note = tr("Couldn't get your location. Turn on Location for iTeam and try again.") }) { a, b -> web?.evaluateJavascript("go($a,$b)", null) }
                            }, enabled = ready, shape = RoundedCornerShape(50)) { Text(tr("My location")) }
                            Spacer(Modifier.width(8.dp))
                            Button({ onPick(cLat, cLon) }, Modifier.weight(1f), enabled = ready, shape = RoundedCornerShape(50)) { Text(tr("Set the office here")) }
                        }
                    }
                }) { pad ->
                AndroidView(factory = { c ->
                    WebView(c).apply {
                        // Without this a web view placed by Compose counts as "as tall as its page", and it then tells
                        // the page that the screen is 0 high: the map (height: 100%) collapsed to nothing and the area
                        // stayed white, on every phone (seen in the emulator, 10 Dec 2026).
                        layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        addJavascriptInterface(object { @JavascriptInterface fun moved(a: Double, b: Double) { post { if (a.isFinite() && b.isFinite()) { cLat = a; cLon = b; ready = true; note = "" } } } }, "Pin")
                        loadDataWithBaseURL("https://iteamchat.in/", html, "text/html", "utf-8", null)
                        web = this
                    }
                }, modifier = Modifier.padding(pad).fillMaxSize())
            }
        }
    }
}

private fun app_locate(scope: kotlinx.coroutines.CoroutineScope, ctx: android.content.Context, failed: () -> Unit, done: (Double, Double) -> Unit) {
    scope.launch(kotlinx.coroutines.Dispatchers.Main) {
        val l = runCatching { Nearby.locate(ctx, precise = true) }.getOrNull()
        if (l != null) done(l.latitude, l.longitude) else failed()
    }
}
