package com.clauded.firehome

import android.content.Context
import android.util.Log
import dadb.AdbKeyPair
import dadb.Dadb
import java.io.File
import java.util.concurrent.Executors

/**
 * Connects to the TV's *own* ADB daemon on 127.0.0.1:5555.
 *
 * This is what lets the phone remote press real buttons inside Netflix/YouTube/etc. and lets the
 * tune-up remove bloatware with no computer. The first time it connects, the TV shows
 * "Allow USB debugging?" — tick "Always allow from this computer" and press OK.
 *
 * Requires: Settings > My Fire TV > Developer Options > ADB Debugging = ON.
 */
object SelfAdb {
    private const val TAG = "SelfAdb"
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var conn: Dadb? = null
    private lateinit var keys: AdbKeyPair

    fun init(ctx: Context) {
        if (::keys.isInitialized) return
        val priv = File(ctx.filesDir, "adbkey")
        val pub = File(ctx.filesDir, "adbkey.pub")
        if (!priv.exists()) AdbKeyPair.generate(priv, pub)
        keys = AdbKeyPair.read(priv, pub)
    }

    @Synchronized
    private fun connection(): Dadb {
        conn?.let { return it }
        val d = Dadb.create("127.0.0.1", 5555, keys, connectTimeout = 4000, socketTimeout = 15000, keepAlive = true)
        conn = d
        return d
    }

    /** Runs a shell command synchronously and returns its output (or throws). */
    @Synchronized
    fun shell(cmd: String): String {
        return try {
            connection().shell(cmd).allOutput
        } catch (e: Exception) {
            // Connection dropped (TV slept, ADB toggled) — reconnect once.
            try { conn?.close() } catch (_: Exception) {}
            conn = null
            connection().shell(cmd).allOutput
        }
    }

    /** Fire-and-forget; used for remote key presses so the HTTP request returns immediately. */
    fun shellAsync(cmd: String) = worker.execute {
        try { shell(cmd) } catch (e: Exception) { Log.w(TAG, "shell failed: $cmd", e) }
    }

    /** Copies a file onto the TV where the shell can read it (e.g. /data/local/tmp). */
    @Synchronized
    fun push(file: File, remotePath: String) {
        try { connection().push(file, remotePath) }
        catch (e: Exception) {
            try { conn?.close() } catch (_: Exception) {}
            conn = null
            connection().push(file, remotePath)
        }
    }

    fun isWorking(): Boolean = try { shell("echo ok").trim() == "ok" } catch (e: Exception) { false }

    fun key(code: Int) = shellAsync("input keyevent $code")
    fun longKey(code: Int) = shellAsync("input keyevent --longpress $code")

    fun text(s: String) {
        // `input text` needs spaces as %s and shell-special characters escaped.
        val escaped = s.replace("\\", "\\\\").replace(" ", "%s")
            .replace(Regex("""([()<>|;&*~"'`$!?#])"""), "\\\\$1")
        shellAsync("input text $escaped")
    }

    fun launch(pkg: String) = shellAsync("monkey -p $pkg -c android.intent.category.LEANBACK_LAUNCHER 1 || monkey -p $pkg 1")
}
