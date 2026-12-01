package com.jondhale.iteam

import android.content.Context
import android.graphics.*
import android.location.Geocoder
import android.location.Location
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

/** Punch selfies get a geo-tag strip at the bottom (same as iPhone): small map with a pin, place, address,
 *  lat/long, date and time, and "Punch in / out · iTeam Attendance". Call off the main thread. */
object GeoStamp {
    fun make(ctx: Context, photo: Bitmap, loc: Location?, label: String): Bitmap {
        val s = 720f / maxOf(photo.width, photo.height)
        val base = Bitmap.createScaledBitmap(photo, (photo.width * s).toInt(), (photo.height * s).toInt(), true).copy(Bitmap.Config.ARGB_8888, true)
        val addr = loc?.let { l -> runCatching { @Suppress("DEPRECATION") Geocoder(ctx, Locale("en", "IN")).getFromLocation(l.latitude, l.longitude, 1)?.firstOrNull() }.getOrNull() }
        val map = loc?.let { runCatching { tile(it.latitude, it.longitude) }.getOrNull() }
        val w = base.width.toFloat(); val h = base.height.toFloat()
        val c = Canvas(base)
        val pad = w * 0.025f; val mapSide = w * 0.24f; val bandH = mapSide + pad * 2
        val top = h - bandH - pad
        if (map != null) {
            val r = RectF(pad, top + pad, pad + mapSide, top + pad + mapSide)
            c.save(); c.clipPath(Path().apply { addRoundRect(r, 18f, 18f, Path.Direction.CW) }); c.drawBitmap(map, null, r, Paint(Paint.FILTER_BITMAP_FLAG)); c.restore()
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(230, 57, 70) }
            c.drawCircle(r.centerX(), r.centerY() - 8, 12f, p); c.drawCircle(r.centerX(), r.centerY() - 8, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
        val tx = if (map == null) pad else pad * 2 + mapSide
        val box = RectF(tx, top, w - pad, top + bandH)
        c.drawRoundRect(box, 22f, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(140, 0, 0, 0) })
        val title = listOfNotNull(addr?.subLocality ?: addr?.locality, addr?.adminArea, addr?.countryName).joinToString(", ")
        val full = addr?.getAddressLine(0).orEmpty()
        val lines = mutableListOf<Pair<String, Float>>()
        lines += (if (title.isEmpty()) "Location unavailable" else title + if (addr?.countryCode == "IN") " 🇮🇳" else "") to w * 0.04f
        if (full.isNotEmpty()) lines += full to w * 0.026f
        loc?.let { lines += String.format(Locale.US, "Lat %.6f° Long %.6f°", it.latitude, it.longitude) to w * 0.026f }
        lines += SimpleDateFormat("EEEE, dd/MM/yyyy hh:mm a 'GMT' XXX", Locale("en", "IN")).format(Date()) to w * 0.026f
        lines += "$label · iTeam Attendance" to w * 0.026f
        var y = top + pad * 0.7f
        val maxW = box.width() - pad * 1.6f
        for ((text, size) in lines) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = size; typeface = if (size > w * 0.03f) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
            // Wrap to two lines at most.
            val words = text.split(" "); var line = ""; var n = 0
            for (wd in words) {
                val tryL = if (line.isEmpty()) wd else "$line $wd"
                if (p.measureText(tryL) > maxW && line.isNotEmpty() && n < 1) { y += size; c.drawText(line, box.left + pad * 0.8f, y, p); line = wd; n++ } else line = tryL
            }
            var last = line; while (p.measureText(last) > maxW && last.length > 4) last = last.dropLast(2) + "…"
            y += size; c.drawText(last, box.left + pad * 0.8f, y, p); y += size * 0.25f
        }
        return base
    }

    /** One satellite-free street tile from OpenStreetMap around the point (z17), cropped to the centre. */
    private fun tile(lat: Double, lon: Double): Bitmap? {
        val z = 17; val n = 2.0.pow(z)
        val xf = (lon + 180) / 360 * n
        val yf = (1 - ln(tan(Math.toRadians(lat)) + 1 / cos(Math.toRadians(lat))) / PI) / 2 * n
        val conn = java.net.URL("https://tile.openstreetmap.org/$z/${xf.toInt()}/${yf.toInt()}.png").openConnection() as java.net.HttpURLConnection
        conn.setRequestProperty("User-Agent", "iTeamChat-Android/1.0 (attendance geo-tag; contact deven86@me.com)")
        conn.connectTimeout = 6000; conn.readTimeout = 6000
        val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) } ?: return null
        // Put the point in the middle: shift by its position inside the tile.
        val px = ((xf - xf.toInt()) * bmp.width).toInt(); val py = ((yf - yf.toInt()) * bmp.height).toInt()
        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.rgb(230, 230, 225)); drawBitmap(bmp, (bmp.width / 2 - px).toFloat(), (bmp.height / 2 - py).toFloat(), null) }
        return out
    }
}
