package com.clauded.firehome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

object Net {
    val io = Executors.newFixedThreadPool(3)

    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "FireHome/1.0")
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    /** Downloads (and caches on disk) a wallpaper, decoded at TV resolution to save memory. */
    fun bitmap(ctx: Context, url: String): Bitmap? = try {
        val f = File(ctx.cacheDir, "wp_" + url.hashCode().toUInt().toString(16) + ".jpg")
        if (!f.exists()) {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 20000
            c.inputStream.use { inp -> f.outputStream().use { inp.copyTo(it) } }
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, opts)
        var sample = 1
        while (opts.outWidth / (sample * 2) >= 1920) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply {
            inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565
        })
    } catch (e: Exception) { null }
}

object Wallpapers {
    @Volatile private var cached: List<Pair<String, String>> = emptyList()   // url to caption

    /** Bing's photo-of-the-day archive (stunning, changes daily, no account) + random Picsum photos. */
    fun list(): List<Pair<String, String>> {
        if (cached.isNotEmpty()) return cached
        val out = ArrayList<Pair<String, String>>()
        try {
            val arr = JSONObject(Net.get("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=en-US"))
                .getJSONArray("images")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out += ("https://www.bing.com" + o.getString("urlbase") + "_1920x1080.jpg") to
                        o.optString("copyright").substringBefore(" (©")
            }
        } catch (_: Exception) {}
        val seed = System.currentTimeMillis() / 86_400_000
        for (i in 0 until 12) out += "https://picsum.photos/seed/fh$seed-$i/1920/1080" to ""
        cached = out.shuffled()
        return cached
    }
}

object Weather {
    data class Now(val temp: Int, val desc: String, val icon: String, val hi: Int, val lo: Int)
    @Volatile var latest: Now? = null; private set
    private var fetchedAt = 0L

    fun refresh(ctx: Context): Now? {
        if (System.currentTimeMillis() - fetchedAt < 15 * 60_000 && latest != null) return latest
        var lat = Prefs.lat(ctx).toDouble(); var lon = Prefs.lon(ctx).toDouble()
        if (lat.isNaN()) {
            // No city set yet: rough location from the internet connection.
            try {
                val j = JSONObject(Net.get("https://ipapi.co/json/"))
                lat = j.getDouble("latitude"); lon = j.getDouble("longitude")
                Prefs.setPlace(ctx, j.optString("city"), lat, lon)
            } catch (e: Exception) { return latest }
        }
        val unit = if (Prefs.fahrenheit(ctx)) "fahrenheit" else "celsius"
        return try {
            val j = JSONObject(Net.get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min" +
                    "&temperature_unit=$unit&timezone=auto&forecast_days=1"))
            val cur = j.getJSONObject("current")
            val d = j.getJSONObject("daily")
            val (desc, icon) = describe(cur.getInt("weather_code"), cur.optInt("is_day", 1) == 1)
            Now(Math.round(cur.getDouble("temperature_2m")).toInt(), desc, icon,
                Math.round(d.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
                Math.round(d.getJSONArray("temperature_2m_min").getDouble(0)).toInt()
            ).also { latest = it; fetchedAt = System.currentTimeMillis() }
        } catch (e: Exception) { latest }
    }

    /** Looks up a city/ZIP typed on the phone remote. Returns the display name or null. */
    fun setCity(ctx: Context, query: String): String? = try {
        val j = JSONObject(Net.get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" +
                URLEncoder.encode(query, "UTF-8")))
        val r = j.getJSONArray("results").getJSONObject(0)
        val name = r.getString("name") + (r.optString("admin1").let { if (it.isNotEmpty()) ", $it" else "" })
        Prefs.setPlace(ctx, name, r.getDouble("latitude"), r.getDouble("longitude"))
        fetchedAt = 0; name
    } catch (e: Exception) { null }

    private fun describe(code: Int, day: Boolean): Pair<String, String> = when (code) {
        0 -> "Clear" to if (day) "☀️" else "🌙"
        1, 2 -> "Partly cloudy" to if (day) "⛅" else "☁️"
        3 -> "Cloudy" to "☁️"
        45, 48 -> "Fog" to "🌫️"
        in 51..57 -> "Drizzle" to "🌦️"
        in 61..67, in 80..82 -> "Rain" to "🌧️"
        in 71..77, 85, 86 -> "Snow" to "❄️"
        in 95..99 -> "Thunderstorms" to "⛈️"
        else -> "—" to "🌡️"
    }
}
