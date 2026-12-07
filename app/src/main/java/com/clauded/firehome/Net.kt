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

    fun get(url: String, browser: Boolean = false): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 15000; c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", if (browser)
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
        else "FireHome/1.0 (Fire TV home screen)")
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    /** Downloads (and caches on disk) a wallpaper, decoded at TV resolution to save memory. */
    fun bitmap(ctx: Context, url: String): Bitmap? = if (url.startsWith("skyline://"))
        SkylineArt.render(url.removePrefix("skyline://").toIntOrNull() ?: 7) else try {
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
    data class Photo(val url: String, val caption: String)

    val SOURCES = listOf("skyline", "nyc", "album", "daily")
    /** The screensaver can also be the animated city (CityScape), which isn't a photo source. */
    val SAVER_SOURCES = listOf("city") + SOURCES
    private class Cached(val at: Long, val key: String, val photos: List<Photo>)
    private val cache = HashMap<String, Cached>()

    /** Photos for a source, cached for 6 hours. Falls back to NYC skylines if a source comes back empty. */
    fun list(ctx: Context, source: String): List<Photo> {
        val key = if (source == "album") "album:" + Prefs.albumUrl(ctx) else source
        synchronized(cache) {
            cache[source]?.let { if (it.key == key && System.currentTimeMillis() - it.at < 6 * 3600_000L && it.photos.isNotEmpty()) return it.photos }
        }
        val photos = try {
            when (source) {
                "album" -> googleAlbum(Prefs.albumUrl(ctx))
                "daily" -> daily()
                "skyline" -> (0 until 24).map { Photo("skyline://${7 + it * 101}", "") }
                else -> nycSkylines()
            }
        } catch (e: Exception) { emptyList() }
        if (photos.isEmpty() && source != "nyc") return list(ctx, "nyc")
        val shuffled = if (source == "skyline") photos else photos.shuffled()   // skyline: start with the preview one
        synchronized(cache) { cache[source] = Cached(System.currentTimeMillis(), key, shuffled) }
        return shuffled
    }

    fun forget(source: String) { synchronized(cache) { cache.remove(source) } }

    /**
     * New York City skyline photos from Wikimedia Commons (free to use, no account).
     * Keeps only big landscape shots, and credits each photographer in the caption.
     */
    private fun nycSkylines(): List<Photo> {
        val categories = listOf(
            "Skylines of Manhattan", "Skylines of New York City", "Night skylines of New York City",
            "Skylines of Lower Manhattan", "Skylines of Midtown Manhattan", "Manhattan skyline from Brooklyn",
            "Manhattan skyline from New Jersey", "Views of Manhattan from the Top of the Rock",
        )
        val seen = HashSet<String>()
        val out = ArrayList<Photo>()
        for (cat in categories) {
            try {
                val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=categorymembers" +
                        "&gcmtype=file&gcmlimit=200&gcmtitle=" + URLEncoder.encode("Category:$cat", "UTF-8") +
                        "&prop=imageinfo&iiprop=url%7Csize%7Cextmetadata&iiurlwidth=1920" +
                        "&iiextmetadatafilter=ObjectName%7CArtist%7CLicenseShortName"
                val pages = JSONObject(Net.get(url)).optJSONObject("query")?.optJSONObject("pages") ?: continue
                for (k in pages.keys()) {
                    val ii = pages.getJSONObject(k).optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                    val w = ii.optInt("width"); val h = ii.optInt("height")
                    if (w < 1600 || h == 0) continue
                    val ratio = w.toDouble() / h
                    if (ratio < 1.3 || ratio > 2.1) continue           // skip panoramas and portrait shots
                    val thumb = ii.optString("thumburl")
                    if (thumb.isEmpty() || !seen.add(thumb)) continue
                    val md = ii.optJSONObject("extmetadata")
                    fun meta(n: String) = md?.optJSONObject(n)?.optString("value")?.let { stripHtml(it) } ?: ""
                    val title = meta("ObjectName").ifEmpty { pages.getJSONObject(k).optString("title").removePrefix("File:").substringBeforeLast('.') }
                    val credit = listOf(meta("Artist"), meta("LicenseShortName")).filter { it.isNotBlank() }.joinToString(", ")
                    out += Photo(thumb, if (credit.isEmpty()) title else "$title  ·  Photo: $credit")
                }
            } catch (_: Exception) {}
        }
        return out
    }

    /**
     * Photos from a Google Photos *shared album* link. Google's Photos API no longer lets apps
     * read your library, but a shared album's public web page lists its photos, so we read that.
     * If Google changes that page this may need an update.
     */
    fun googleAlbum(link: String): List<Photo> {
        if (link.isBlank()) return emptyList()
        val html = Net.get(link, browser = true)
        val ids = Regex("""https://lh3\.googleusercontent\.com/pw/[A-Za-z0-9_\-]{20,}""").findAll(html)
            .map { it.value }.distinct().toList()
        return ids.map { Photo("$it=w1920-h1080", "") }
    }

    private fun daily(): List<Photo> {
        val out = ArrayList<Photo>()
        try {
            val arr = JSONObject(Net.get("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=en-US"))
                .getJSONArray("images")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out += Photo("https://www.bing.com" + o.getString("urlbase") + "_1920x1080.jpg",
                    o.optString("copyright").substringBefore(" (©"))
            }
        } catch (_: Exception) {}
        return out
    }

    private fun stripHtml(s: String) = s.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&nbsp;", " ").trim()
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
