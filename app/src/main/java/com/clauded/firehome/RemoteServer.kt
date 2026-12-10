package com.clauded.firehome

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serves the phone remote at http://<tv-ip>:8765 and turns its button presses into real
 * Fire TV key presses via [SelfAdb]. Only reachable on your home Wi-Fi.
 */
class RemoteServer(private val ctx: Context, port: Int) : NanoHTTPD(port) {

    private val keys = mapOf(
        "up" to 19, "down" to 20, "left" to 21, "right" to 22, "ok" to 23,
        "back" to 4, "menu" to 82, "playpause" to 85, "rewind" to 89, "forward" to 90,
        "next" to 87, "prev" to 88, "volup" to 24, "voldown" to 25, "mute" to 164,
        "power" to 26, "sleep" to 223, "wake" to 224, "del" to 67, "enter" to 66,
    )

    override fun serve(s: IHTTPSession): Response {
        val p = s.parms
        return try {
            when (s.uri) {
                "/", "/index.html" -> asset("remote/index.html", "text/html; charset=utf-8")
                "/manifest.json" -> asset("remote/manifest.json", "application/manifest+json")
                "/icon.svg" -> asset("remote/icon.svg", "image/svg+xml")

                "/api/key" -> {
                    val k = p["k"] ?: return bad()
                    ScreensaverActivity.current?.let { it.runOnUiThread { it.finish() }; if (k != "power") return ok() }
                    if (k == "home") SelfAdb.shellAsync("am start -n ${ctx.packageName}/.MainActivity")
                    else {
                        val code = keys[k] ?: return bad()
                        if (p["long"] == "1") SelfAdb.longKey(code) else SelfAdb.key(code)
                    }
                    ok()
                }
                "/api/text" -> { SelfAdb.text(p["t"] ?: ""); ok() }
                "/api/app" -> { SelfAdb.launch(p["pkg"]?.takeIf { it.matches(Regex("[\\w.]+")) } ?: return bad()); ok() }
                "/api/wallpaper" -> {
                    SelfAdb.shellAsync("am start -n ${ctx.packageName}/.ScreensaverActivity"); ok()
                }
                "/api/update" -> {
                    val msgs = java.util.Collections.synchronizedList(ArrayList<String>())
                    val t = Thread { Updater.run(ctx) { msgs += it } }
                    t.start(); t.join(25_000)        // long enough to report "up to date" or "installing"
                    json(JSONObject().put("log", msgs.joinToString("\n")))
                }
                "/api/sleep" -> { RemoteService.instance?.setSleepTimer(p["min"]?.toIntOrNull() ?: 0); status() }
                "/api/settings" -> {
                    p["idle"]?.toIntOrNull()?.let { Prefs.setIdleMinutes(ctx, it) }
                    p["f"]?.let { Prefs.setFahrenheit(ctx, it == "1"); Weather.refresh(ctx) }
                    val city = p["city"]?.takeIf { it.isNotBlank() }?.let {
                        Weather.setCity(ctx, it).also { Weather.refresh(ctx) } ?: return json(JSONObject().put("error", "City not found"))
                    }
                    p["bg"]?.takeIf { it in Wallpapers.SOURCES }?.let { Prefs.setBgSource(ctx, it) }
                    p["saver"]?.takeIf { it in Wallpapers.SAVER_SOURCES }?.let { Prefs.setSaverSource(ctx, it) }
                    var albumCount = -1
                    p["album"]?.let { raw ->
                        val link = raw.trim()
                        if (link.isEmpty()) { Prefs.setAlbumUrl(ctx, ""); return@let }
                        if (!(link.startsWith("https://photos.app.goo.gl/") || link.startsWith("https://photos.google.com/share/")))
                            return json(JSONObject().put("error", "That isn't a Google Photos shared-album link"))
                        albumCount = try { Wallpapers.googleAlbum(link).size } catch (e: Exception) { 0 }
                        if (albumCount == 0) return json(JSONObject().put("error", "Couldn't find photos at that link. Is the album shared with \"anyone with the link\"?"))
                        Prefs.setAlbumUrl(ctx, link); Wallpapers.forget("album")
                        if (p["saver"] == null) Prefs.setSaverSource(ctx, "album")
                    }
                    json(JSONObject().put("ok", true).put("city", city ?: Prefs.city(ctx)).put("albumCount", albumCount))
                }
                "/api/apps" -> {
                    val favs = AppCatalog.resolveFavorites(ctx).map { it.pkg }.toSet()
                    val arr = JSONArray()
                    for (a in AppCatalog.resolveFavorites(ctx) + AppCatalog.allApps(ctx).filter { it.pkg !in favs })
                        arr.put(JSONObject().put("label", a.label).put("pkg", a.pkg).put("fav", a.pkg in favs)
                            .put("color", String.format("#%06X", a.color and 0xFFFFFF)))
                    json(arr.toString())
                }
                "/api/status" -> status()
                // Plain list for tools/tuneup.sh, which disables these from a computer over adb
                "/api/bloat.txt" -> newFixedLengthResponse(Response.Status.OK, "text/plain", Tuneup.bloatPackages(ctx).joinToString("\n"))
                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "not found")
            }
        } catch (e: Exception) {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", e.message ?: "error")
        }
    }

    private fun status(): Response {
        val np = NowPlaying.current(ctx)
        val w = Weather.latest
        val sleepAt = RemoteService.instance?.sleepAt ?: 0L
        return json(JSONObject()
            .put("playing", np?.let { JSONObject().put("title", it.title).put("artist", it.artist).put("app", it.app).put("isPlaying", it.playing) })
            .put("weather", w?.let { "${it.icon} ${it.temp}° ${it.desc}" })
            .put("city", Prefs.city(ctx))
            .put("idle", Prefs.idleMinutes(ctx))
            .put("fahrenheit", Prefs.fahrenheit(ctx))
            .put("bg", Prefs.bgSource(ctx))
            .put("saver", Prefs.saverSource(ctx))
            .put("album", Prefs.albumUrl(ctx))
            .put("sleepInMin", if (sleepAt > 0) ((sleepAt - System.currentTimeMillis()) / 60_000 + 1) else 0))
    }

    private fun asset(path: String, mime: String) =
        newFixedLengthResponse(Response.Status.OK, mime, ctx.assets.open(path).bufferedReader().use { it.readText() })

    private fun ok() = json(JSONObject().put("ok", true))
    private fun bad() = newFixedLengthResponse(Response.Status.BAD_REQUEST, "text/plain", "bad request")
    private fun json(o: JSONObject) = json(o.toString())
    private fun json(s: String) = newFixedLengthResponse(Response.Status.OK, "application/json", s)
        .apply { addHeader("Cache-Control", "no-store") }
}
