package com.clauded.firehome

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Process

/** Apps we look for first. Several package names are listed because Fire TV versions differ. */
data class FavApp(val id: String, val label: String, val color: Int, val packages: List<String>)

/** An installed app. [banner] is its wide TV artwork if it has one; [icon] is its square icon. */
data class ResolvedApp(val id: String, val label: String, val color: Int, val pkg: String,
                       val banner: Drawable?, val icon: Drawable? = null)

object AppCatalog {

    val favorites = listOf(
        FavApp("netflix", "Netflix", 0xFFE50914.toInt(), listOf("com.netflix.ninja", "com.netflix.mediaclient")),
        FavApp("youtube", "YouTube", 0xFFFF0000.toInt(), listOf("com.amazon.firetv.youtube", "com.google.android.youtube.tv", "com.amazon.firetv.youtube.tv")),
        FavApp("prime", "Prime Video", 0xFF00A8E1.toInt(), listOf("com.amazon.firebat", "com.amazon.avod", "com.amazon.amazonvideo.livingroom")),
        FavApp("spotify", "Spotify", 0xFF1DB954.toInt(), listOf("com.spotify.tv.android", "com.spotify.music")),
        FavApp("max", "HBO Max", 0xFF5822F5.toInt(), listOf("com.hbo.hbonow", "com.wbd.stream", "com.hbo.max.android.tv")),
        FavApp("hulu", "Hulu", 0xFF1CE783.toInt(), listOf("com.hulu.plus", "com.hulu.livingroomplus")),
    )

    /** A home-screen app, in order. Several package names because Fire TV versions differ. */
    data class Pin(val label: String, val packages: List<String>)

    /** The seven apps on the home screen (All Apps is always the eighth, bottom-right). */
    val homePins = listOf(
        Pin("Instagram", listOf("com.instagram.airwave", "com.instagram.android")),
        Pin("Spotify", listOf("com.spotify.tv.android", "com.spotify.music")),
        Pin("Netflix", listOf("com.netflix.ninja", "com.netflix.mediaclient")),
        Pin("Prime Video", listOf("com.amazon.firebat", "com.amazon.avod", "com.amazon.amazonvideo.livingroom")),
        Pin("Hulu", listOf("com.hulu.plus", "com.hulu.livingroomplus")),
        Pin("Disney+", listOf("com.disney.disneyplus")),
        Pin("HBO Max", listOf("com.wbd.stream", "com.hbo.hbonow", "com.hbo.max.android.tv")),
    )

    /** Each pinned app with its installed copy, or null when it isn't installed yet. */
    fun homeApps(ctx: Context): List<Pair<Pin, ResolvedApp?>> {
        val pm = ctx.packageManager
        return homePins.map { pin ->
            val pkg = pin.packages.firstOrNull { isInstalled(pm, it) }
            pin to pkg?.let { ResolvedApp(it, pin.label, 0, it, banner(pm, it), icon(pm, it)) }
        }
    }

    /** Opens the Amazon Appstore at an app, so a missing pinned app is one click away. */
    const val STORE = "com.amazon.venezia"

    /** Opens the Appstore, or its search for [name]. The home guard steps aside while it's up. */
    fun openInStore(ctx: Context, name: String? = null) {
        Prefs.allowAmazonHomeFor(ctx, HomeGuardService.STORE_MS)
        if (name == null) {
            ctx.packageManager.getLaunchIntentForPackage(STORE)?.let {
                ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
            }
        }
        val q = android.net.Uri.encode(name ?: "")
        for (u in listOf("amzn://apps/android?s=$q", "market://search?q=$q")) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {}
        }
    }

    /** Never shown as "recent": the system home screens and settings themselves. */
    private val notApps = setOf(
        "com.amazon.tv.launcher", "com.amazon.tv.settings.v2", "com.amazon.tv.settings",
        "com.android.settings", "com.android.tv.settings", "com.amazon.firehomestarter",
        "com.amazon.tv.quicksettings.ui", "com.amazon.tv.quicksettings.ui.curiosity.overlay",
    )

    /**
     * Amazon's built-in apps that are real things you'd open. Every other built-in Amazon package
     * with a launcher entry is a system screen (Quick Settings, Profile UI, ...) and is left out.
     */
    private val amazonKeep = setOf(
        "com.amazon.venezia",                                    // Appstore
        "com.amazon.firebat", "com.amazon.avod", "com.amazon.amazonvideo.livingroom",   // Prime Video
        "com.amazon.cloud9",                                     // Silk browser
        "com.amazon.tv.livetv",                                  // Live TV / antenna
        "com.amazon.firetv.youtube", "com.amazon.firetv.youtube.tv",
        "com.amazon.bueller.music", "com.amazon.photos", "com.amazon.spiderpork",
        "com.amazon.minitv.android.app", "com.amazon.imdb.tv.android.app",
    )

    private fun isSystemScreen(pm: PackageManager, pkg: String): Boolean {
        if (!pkg.startsWith("com.amazon.") || pkg in amazonKeep) return false
        return try {
            pm.getApplicationInfo(pkg, 0).flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
        } catch (e: Exception) { false }
    }

    fun resolveFavorites(ctx: Context): List<ResolvedApp> {
        val pm = ctx.packageManager
        return favorites.mapNotNull { fav ->
            val pkg = fav.packages.firstOrNull { isInstalled(pm, it) } ?: return@mapNotNull null
            ResolvedApp(fav.id, fav.label, fav.color, pkg, banner(pm, pkg), icon(pm, pkg))
        }
    }

    /** Every launchable app on the TV (minus ones you've hidden), sorted by name. */
    fun allApps(ctx: Context, includeHidden: Boolean = false): List<ResolvedApp> {
        val pm = ctx.packageManager
        val hidden = if (includeHidden) emptySet() else Prefs.hiddenApps(ctx)
        val seen = HashSet<String>()
        val out = ArrayList<ResolvedApp>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(cat)
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg == ctx.packageName || pkg in notApps || pkg in hidden || !seen.add(pkg)) continue
                if (isSystemScreen(pm, pkg)) continue
                out += ResolvedApp(pkg, ri.loadLabel(pm).toString(), 0xFF2A3350.toInt(), pkg, banner(pm, pkg), icon(pm, pkg))
            }
        }
        return out.sortedBy { it.label.lowercase() }
    }

    /**
     * The [count] apps you used most recently. Uses Fire TV's own usage history when FireHome has
     * been allowed to read it (Setup grants this), plus every launch made from FireHome itself;
     * gaps are filled with your favourite streaming apps.
     */
    fun recent(ctx: Context, count: Int): List<ResolvedApp> {
        val all = allApps(ctx).associateBy { it.pkg }
        val lastUsed = HashMap<String, Long>()
        if (hasUsageAccess(ctx)) {
            val usm = ctx.getSystemService(UsageStatsManager::class.java)
            val now = System.currentTimeMillis()
            for (s in usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 60L * 86_400_000, now)) {
                if (s.lastTimeUsed > 0 && s.totalTimeInForeground > 5_000)
                    lastUsed[s.packageName] = maxOf(lastUsed[s.packageName] ?: 0L, s.lastTimeUsed)
            }
        }
        for ((pkg, t) in Prefs.launchHistory(ctx)) lastUsed[pkg] = maxOf(lastUsed[pkg] ?: 0L, t)

        val ordered = LinkedHashSet<String>()
        lastUsed.entries.sortedByDescending { it.value }.map { it.key }.filter { it in all }.forEach { ordered += it }
        resolveFavorites(ctx).map { it.pkg }.filter { it in all }.forEach { ordered += it }
        all.keys.forEach { ordered += it }
        return ordered.take(count).mapNotNull { all[it] }
    }

    fun hasUsageAccess(ctx: Context): Boolean = try {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) { false }

    fun launchIntent(ctx: Context, pkg: String): Intent? {
        val pm = ctx.packageManager
        return (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }

    fun launch(ctx: Context, pkg: String): Boolean {
        val i = launchIntent(ctx, pkg) ?: return false
        if (pkg == STORE) Prefs.allowAmazonHomeFor(ctx, HomeGuardService.STORE_MS)
        return try { ctx.startActivity(i); Prefs.recordLaunch(ctx, pkg); true } catch (e: Exception) { false }
    }

    private fun isInstalled(pm: PackageManager, pkg: String) =
        try { pm.getApplicationInfo(pkg, 0).enabled } catch (e: PackageManager.NameNotFoundException) { false }

    private fun banner(pm: PackageManager, pkg: String): Drawable? =
        try { pm.getApplicationBanner(pkg) } catch (e: Exception) { null }

    private fun icon(pm: PackageManager, pkg: String): Drawable? =
        try { pm.getApplicationIcon(pkg) } catch (e: Exception) { null }
}
