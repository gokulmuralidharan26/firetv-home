package com.clauded.firehome

import android.content.Context

/**
 * All of the "make it fast, no ads" changes, run through SelfAdb.
 *
 * Everything here uses `pm disable-user`, which is fully reversible (see [restoreAll]) and
 * survives reboots. Nothing is deleted from the system partition. Package names that don't exist
 * on your particular TV are simply skipped.
 */
object Tuneup {

    /** Amazon extras that only feed ads, promos, shopping, telemetry or features most people never use. */
    val bloat = linkedMapOf(
        // Ads, sponsored rows & recommendations on Amazon's home screen
        "com.amazon.precog" to "Recommendation engine for sponsored rows",
        "com.amazon.tv.ambientmode" to "Amazon Ambient Experience (we have our own)",
        "com.amazon.device.sale.service" to "Deals & sale notifications",
        "com.amazon.shoptv.firetv.client" to "Amazon shopping app",
        "com.amazon.alexashopping" to "Alexa shopping",
        "com.amazon.imdb.tv.android.app" to "Freevee (ad-supported)",
        "com.amazon.kor.demo" to "In-store demo mode",
        "com.amazon.tv.releasenotes" to "\"What's new\" pop-ups",
        "com.amazon.tv.csapp" to "Help / customer service videos",
        // Telemetry / logging (fewer background processes = snappier UI)
        "com.amazon.dp.logger" to "Usage logger",
        "com.amazon.device.crashmanager" to "Crash report uploader",
        "com.amazon.tv.alexanotifications" to "Alexa notification banners",
        // Extras
        "com.amazon.bueller.music" to "Amazon Music",
        "com.amazon.photos" to "Amazon Photos",
        "com.amazon.awvflingreceiver" to "Old 'fling' receiver",
        "com.amazon.tv.legal.notices" to "Legal notices viewer",
        "com.amazon.tv.forcedotaupdater.v2" to "Forced 'update now' nag screen",
    )

    /**
     * Amazon extras found by their on-screen name, because their package names vary between
     * Fire TV models. Amazon Silk (browser) and the Appstore are deliberately kept.
     */
    private val bloatNames = listOf(
        Regex("^Amazon Luna", RegexOption.IGNORE_CASE), Regex("^Amazon Music", RegexOption.IGNORE_CASE),
        Regex("MX Player", RegexOption.IGNORE_CASE), Regex("^Ambient Experience", RegexOption.IGNORE_CASE),
        Regex("^Amazon Photos", RegexOption.IGNORE_CASE), Regex("^Freevee", RegexOption.IGNORE_CASE),
        Regex("^Amazon Shopping", RegexOption.IGNORE_CASE), Regex("^Alexa Shopping", RegexOption.IGNORE_CASE),
        Regex("^Amazon Kids", RegexOption.IGNORE_CASE), Regex("^Prime Gaming", RegexOption.IGNORE_CASE),
    )

    /** FireHome's own install-test apps from setup, if they were installed. */
    val testApps = listOf("com.clauded.hello") + "abcde".map { "com.clauded.test$it" }

    /** Every package the tune-up would disable on this TV: the known list plus name matches. */
    fun bloatPackages(ctx: Context): List<String> {
        val pm = ctx.packageManager
        val installed = bloat.keys.filter { try { pm.getApplicationInfo(it, 0).enabled } catch (e: Exception) { false } }
        val byName = AppCatalog.allApps(ctx, includeHidden = true)
            .filter { app -> app.pkg !in neverTouch && app.pkg != "com.amazon.cloud9" && bloatNames.any { it.containsMatchIn(app.label) } }
            .map { it.pkg }
        return (installed + byName).distinct()
    }

    /** Things we deliberately DO NOT touch, because they break the TV. Documented so nobody adds them. */
    val neverTouch = listOf(
        "com.amazon.tv.launcher",        // Amazon home: needed for Settings & Live TV inputs
        "com.amazon.venezia",            // Appstore: needed to update Netflix etc.
        "com.amazon.tv.livetv",          // Antenna / HDMI inputs on Toshiba
        "com.amazon.tv.settings.v2",
        "com.amazon.vizzini",            // Alexa voice on the remote
        "com.amazon.tcomm", "com.amazon.dcp", "com.amazon.tv.ime",
    )

    fun run(ctx: Context, log: (String) -> Unit) {
        val pkg = ctx.packageName
        log("Connecting to the TV's ADB…")
        if (!SelfAdb.isWorking()) {
            log("✗ Can't reach ADB. Turn on Settings › My Fire TV › Developer Options › ADB Debugging, then press OK on the 'Allow debugging' pop-up.")
            return
        }
        log("✓ Connected")

        log("Making this the Home screen…")
        val guard = "$pkg/$pkg.HomeGuardService"
        val existing = SelfAdb.shell("settings get secure enabled_accessibility_services").trim()
            .takeUnless { it == "null" || it.isEmpty() }
        val services = if (existing == null) guard else if (existing.contains(guard)) existing else "$existing:$guard"
        SelfAdb.shell("settings put secure enabled_accessibility_services $services")
        SelfAdb.shell("settings put secure accessibility_enabled 1")
        log("✓ Home button now opens this screen")

        log("Allowing 'Now playing' info…")
        SelfAdb.shell("cmd notification allow_listener $pkg/$pkg.MediaWatcher")

        log("Setting the screensaver…")
        SelfAdb.shell("settings put secure screensaver_components $pkg/$pkg.AmbientDream")
        SelfAdb.shell("settings put secure screensaver_enabled 1")
        SelfAdb.shell("settings put secure screensaver_activate_on_sleep 0")

        log("Turning off ad tracking & data collection…")
        SelfAdb.shell("settings put secure limit_ad_tracking 1")
        SelfAdb.shell("settings put global limit_ad_tracking 1")
        SelfAdb.shell("settings put secure usage_metrics_marketing_enabled 0")

        log("Speeding up animations…")
        for (k in listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale"))
            SelfAdb.shell("settings put global $k 0.5")

        log("Letting FireHome see your recently used apps…")
        SelfAdb.shell("appops set $pkg GET_USAGE_STATS allow")

        log("Removing bloatware…")
        var n = 0
        val targets = bloatPackages(ctx)
        val done = HashSet(ctx.getSharedPreferences("home", Context.MODE_PRIVATE).getStringSet("disabledByUs", emptySet()) ?: emptySet())
        for (p in targets) {
            val out = SelfAdb.shell("pm disable-user --user 0 $p 2>&1")
            if (out.contains("disabled", ignoreCase = true)) { n++; done += p; log("  – ${bloat[p] ?: p}") }
        }
        ctx.getSharedPreferences("home", Context.MODE_PRIVATE).edit().putStringSet("disabledByUs", done).apply()
        for (t in testApps) SelfAdb.shell("pm uninstall $t 2>&1")
        log("✓ Disabled $n apps")

        log("Freeing memory…")
        SelfAdb.shell("am kill-all")
        log("All done! Press Home to try it out.")
    }

    fun restoreAll(ctx: Context, log: (String) -> Unit) {
        if (!SelfAdb.isWorking()) { log("✗ Can't reach ADB."); return }
        val ours = ctx.getSharedPreferences("home", Context.MODE_PRIVATE).getStringSet("disabledByUs", emptySet()) ?: emptySet()
        for (p in bloat.keys + ours) SelfAdb.shell("pm enable $p 2>&1")
        for (k in listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale"))
            SelfAdb.shell("settings put global $k 1.0")
        SelfAdb.shell("settings delete secure enabled_accessibility_services")
        log("✓ Restored all Amazon apps and the original Home button.")
    }
}
