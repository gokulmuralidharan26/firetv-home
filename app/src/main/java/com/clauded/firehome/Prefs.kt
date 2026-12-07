package com.clauded.firehome

import android.content.Context
import android.os.SystemClock

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("home", Context.MODE_PRIVATE)

    /** Minutes of no button presses on the home screen before the wallpaper slideshow starts. */
    fun idleMinutes(c: Context) = sp(c).getInt("idle", 3)
    fun setIdleMinutes(c: Context, m: Int) = sp(c).edit().putInt("idle", m.coerceIn(1, 60)).apply()

    fun city(c: Context) = sp(c).getString("city", "") ?: ""
    fun lat(c: Context) = sp(c).getFloat("lat", Float.NaN)
    fun lon(c: Context) = sp(c).getFloat("lon", Float.NaN)
    fun setPlace(c: Context, city: String, lat: Double, lon: Double) =
        sp(c).edit().putString("city", city).putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).apply()

    fun fahrenheit(c: Context) = sp(c).getBoolean("f", true)
    fun setFahrenheit(c: Context, f: Boolean) = sp(c).edit().putBoolean("f", f).apply()

    /**
     * Where photos come from: "skyline" (FireHome's illustrated dusk skyline), "nyc" (New York skyline photos), "album" (your shared Google Photos album)
     * or "daily" (photo of the day). The home-screen background and the screensaver are set separately.
     */
    fun bgSource(c: Context) = sp(c).getString("bgSource", "skyline") ?: "skyline"
    fun setBgSource(c: Context, v: String) = sp(c).edit().putString("bgSource", v).apply()
    fun saverSource(c: Context) = sp(c).getString("saverSource", null) ?: if (albumUrl(c).isNotEmpty()) "album" else "city"
    fun setSaverSource(c: Context, v: String) = sp(c).edit().putString("saverSource", v).apply()

    /** A Google Photos *shared album* link, e.g. https://photos.app.goo.gl/AbCd1234 */
    fun albumUrl(c: Context) = sp(c).getString("album", "") ?: ""
    fun setAlbumUrl(c: Context, v: String) = sp(c).edit().putString("album", v).apply()

    /** Apps you've hidden from All Apps (hold OK on an app to hide it). */
    fun hiddenApps(c: Context): Set<String> = sp(c).getStringSet("hidden", emptySet()) ?: emptySet()
    fun setHidden(c: Context, pkg: String, hide: Boolean) {
        val s = HashSet(hiddenApps(c)); if (hide) s += pkg else s -= pkg
        sp(c).edit().putStringSet("hidden", s).apply()
    }
    fun unhideAll(c: Context) = sp(c).edit().remove("hidden").apply()

    /** When each app was last opened from FireHome: a fallback for "recent apps". */
    fun launchHistory(c: Context): Map<String, Long> =
        (sp(c).getStringSet("launches", emptySet()) ?: emptySet()).mapNotNull {
            val i = it.lastIndexOf('|'); if (i < 0) null else it.substring(0, i) to (it.substring(i + 1).toLongOrNull() ?: 0L)
        }.toMap()
    fun recordLaunch(c: Context, pkg: String) {
        val m = HashMap(launchHistory(c)); m[pkg] = System.currentTimeMillis()
        val keep = m.entries.sortedByDescending { it.value }.take(30).map { "${it.key}|${it.value}" }.toSet()
        sp(c).edit().putStringSet("launches", keep).apply()
    }

    /** Briefly lets Amazon's own home through (used by the "Amazon Home" tile to reach its extras). */
    /** Home screen apps in order: a package name, or "pin:<Label>" for a default pin. Null = defaults. */
    fun homeOrder(c: Context): List<String>? =
        sp(c).getString("homeOrder", null)?.split("\n")?.filter { it.isNotEmpty() }
    fun setHomeOrder(c: Context, keys: List<String>) = sp(c).edit().putString("homeOrder", keys.joinToString("\n")).apply()

    fun allowAmazonHomeUntil(c: Context) = sp(c).getLong("allowAmazon", 0L)
    fun allowAmazonHomeFor(c: Context, ms: Long) =
        sp(c).edit().putLong("allowAmazon", SystemClock.elapsedRealtime() + ms).apply()
    fun stopAllowingAmazonHome(c: Context) = sp(c).edit().putLong("allowAmazon", 0L).apply()
    /** One-time migrations. */
    fun flag(c: Context, name: String) = sp(c).getBoolean("flag_$name", false)
    fun setFlag(c: Context, name: String) = sp(c).edit().putBoolean("flag_$name", true).apply()
}
