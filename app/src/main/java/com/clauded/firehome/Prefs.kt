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


    /** Briefly lets Amazon's own home through (used by the "Amazon Home" tile to reach its extras). */
    fun allowAmazonHomeUntil(c: Context) = sp(c).getLong("allowAmazon", 0L)
    fun allowAmazonHomeFor(c: Context, ms: Long) =
        sp(c).edit().putLong("allowAmazon", SystemClock.elapsedRealtime() + ms).apply()
}
