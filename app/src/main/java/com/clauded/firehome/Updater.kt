package com.clauded.firehome

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates FireHome from its GitHub repo, with no computer: reads dist/version.json, downloads the
 * newer APK, hands it to the TV's own ADB (SelfAdb) and installs it, then reopens FireHome.
 */
object Updater {
    private const val BASE = "https://raw.githubusercontent.com/gokulmuralidharan26/firetv-home/main/dist/"

    data class Release(val code: Int, val name: String, val apk: String)

    fun latest(): Release {
        val j = JSONObject(Net.get(BASE + "version.json?t=" + System.currentTimeMillis() / 60_000))
        return Release(j.getInt("code"), j.getString("name"), j.getString("apk"))
    }

    fun installedCode(ctx: Context): Long =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode

    /** Checks and, if there's something newer, installs it. Progress goes to [log]. */
    fun run(ctx: Context, log: (String) -> Unit) {
        val rel = try { latest() } catch (e: Exception) { log("✗ Couldn't check for updates: ${e.message}"); return }
        val have = installedCode(ctx)
        if (rel.code <= have) { log("✓ FireHome is up to date (v${rel.name})."); return }
        log("↓ Downloading FireHome v${rel.name}…")
        val f = File(ctx.cacheDir, "update.apk")
        try {
            val c = URL(BASE + rel.apk).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 30_000; c.instanceFollowRedirects = true
            c.inputStream.use { input -> f.outputStream().use { input.copyTo(it) } }
        } catch (e: Exception) { log("✗ Download failed: ${e.message}"); return }
        log("→ Installing. FireHome will close for a few seconds and come back by itself.")
        try {
            SelfAdb.push(f, "/data/local/tmp/firehome-update.apk")
            // Runs detached, so it carries on after the install stops this app
            SelfAdb.shell("nohup sh -c 'pm install -r /data/local/tmp/firehome-update.apk; " +
                "rm /data/local/tmp/firehome-update.apk; am start -n ${ctx.packageName}/.MainActivity' >/dev/null 2>&1 &")
        } catch (e: Exception) {
            log("✗ Couldn't install: ${e.message}. Is ADB Debugging on? (Setup › Test Connection)")
        }
    }
}
