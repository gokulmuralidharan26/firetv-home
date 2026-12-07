package com.clauded.firehome

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

/** One tile on the home screen. Several package names are listed because Fire TV versions differ. */
data class FavApp(val id: String, val label: String, val color: Int, val packages: List<String>)

data class ResolvedApp(val id: String, val label: String, val color: Int, val pkg: String, val banner: Drawable?)

object AppCatalog {

    val favorites = listOf(
        FavApp("netflix", "Netflix", 0xFFE50914.toInt(), listOf("com.netflix.ninja", "com.netflix.mediaclient")),
        FavApp("prime", "Prime Video", 0xFF00A8E1.toInt(), listOf("com.amazon.firebat", "com.amazon.avod", "com.amazon.amazonvideo.livingroom")),
        FavApp("youtube", "YouTube", 0xFFFF0000.toInt(), listOf("com.amazon.firetv.youtube", "com.google.android.youtube.tv", "com.amazon.firetv.youtube.tv")),
        FavApp("hulu", "Hulu", 0xFF1CE783.toInt(), listOf("com.hulu.plus", "com.hulu.livingroomplus")),
        FavApp("max", "HBO Max", 0xFF5822F5.toInt(), listOf("com.hbo.hbonow", "com.wbd.stream", "com.hbo.max.android.tv")),
        FavApp("spotify", "Spotify", 0xFF1DB954.toInt(), listOf("com.spotify.tv.android", "com.spotify.music")),
    )

    fun resolveFavorites(ctx: Context): List<ResolvedApp> {
        val pm = ctx.packageManager
        return favorites.mapNotNull { fav ->
            val pkg = fav.packages.firstOrNull { isInstalled(pm, it) } ?: return@mapNotNull null
            ResolvedApp(fav.id, fav.label, fav.color, pkg, loadBanner(pm, pkg))
        }
    }

    /** Every launchable app on the TV, for the "All apps" grid and the phone remote. */
    fun allApps(ctx: Context): List<ResolvedApp> {
        val pm = ctx.packageManager
        val seen = HashSet<String>()
        val out = ArrayList<ResolvedApp>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(cat)
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg == ctx.packageName || !seen.add(pkg)) continue
                val label = ri.loadLabel(pm).toString()
                out += ResolvedApp(pkg, label, 0xFF2A3350.toInt(), pkg, loadBanner(pm, pkg))
            }
        }
        return out.sortedBy { it.label.lowercase() }
    }

    fun launchIntent(ctx: Context, pkg: String): Intent? {
        val pm = ctx.packageManager
        return (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }

    fun launch(ctx: Context, pkg: String): Boolean {
        val i = launchIntent(ctx, pkg) ?: return false
        return try { ctx.startActivity(i); true } catch (e: Exception) { false }
    }

    private fun isInstalled(pm: PackageManager, pkg: String) =
        try { pm.getApplicationInfo(pkg, 0).enabled } catch (e: PackageManager.NameNotFoundException) { false }

    private fun loadBanner(pm: PackageManager, pkg: String): Drawable? = try {
        pm.getApplicationBanner(pkg) ?: pm.getApplicationIcon(pkg)
    } catch (e: Exception) { null }
}
