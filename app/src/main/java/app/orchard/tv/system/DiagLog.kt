package app.orchard.tv.system

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import app.orchard.tv.BuildConfig
import app.orchard.tv.MainActivity
import java.io.File
import java.io.PrintWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * A log of its own for firmwares whose logcat shows nothing from apps (Skyworth 7T631_T60,
 * Android 13: black Home, remote did nothing, no app line in logcat). Every line also goes to
 * logcat. The last lines are kept in memory and printed by
 *   adb shell dumpsys activity app.orchard.tv/.MainActivity
 * and, in a diagnostic build (`./gradlew -Pdiag ...`) or after
 *   adb shell am broadcast -a app.orchard.tv.CONFIG -n app.orchard.tv/.guard.ConfigReceiver --ez diag true
 * also written to Android/data/app.orchard.tv/files/film-diag.log, which `adb pull` can fetch.
 */
object DiagLog {
    private const val TAG = "HLineDiag"
    private const val KEEP = 600
    private const val FILE_LIMIT = 1 shl 20

    private val lines = ArrayDeque<String>()
    // Made on the first line written to the file, so a release build without diag has no thread.
    private val writer by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "HLineDiag").apply { isDaemon = true } }
    }
    private val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    @Volatile private var file: File? = null
    @Volatile private var crashDir: File? = null

    private const val CRASH_FILE = "film-crash.log"
    /** Two crashes are worth more than a megabyte in a TV's storage. */
    private const val CRASH_KEEP = 240_000
    private const val KEY_START_PENDING = "start_pending"
    private const val KEY_SAFE_CODE = "safe_code"
    /** A crash that nobody has seen yet. The diagnostic build shows it on the very next start. */
    private const val KEY_CRASH_UNREAD = "crash_unread"
    private const val KEY_RELAUNCH_AT = "crash_relaunch_at"

    /** Whether lines go to the file as well; set from ConfigReceiver, on in a diagnostic build. */
    fun enabled(context: Context): Boolean = BuildConfig.DIAG || prefs(context).getBoolean("diag", false)

    fun setEnabled(context: Context, on: Boolean) {
        setOption(context, "diag", on)
        if (on) init(context) else file = null
    }

    /**
     * Experiments for a black Home, set over ADB (ConfigReceiver) and read when Home starts:
     * mode_switch lets Home change the display's refresh rate (off in a diagnostic build, the only
     * Android 12+ display change HLine makes); soft_layer draws Home in software, past the GPU.
     */
    fun modeSwitch(context: Context): Boolean = prefs(context).getBoolean("mode_switch", !BuildConfig.DIAG)
    fun softLayer(context: Context): Boolean = prefs(context).getBoolean("soft_layer", false)

    /**
     * An experiment for issue #654 (Redmi X50, MiTV-NSOP0, Novatek): the apps fading into the
     * screensaver each in a buffer of their own rather than with their alpha laid on every drawing.
     * Their frame and shadow are cut to the tile while they fade.
     */
    fun saverFadeOffscreen(context: Context): Boolean = prefs(context).getBoolean("saver_fade_offscreen", false)
    fun setOption(context: Context, key: String, on: Boolean) = prefs(context).edit().putBoolean(key, on).apply()
    private fun prefs(context: Context) = context.getSharedPreferences("system", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (file != null || !enabled(context)) return
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        file = File(dir, "film-diag.log")
        i("log file ${file?.absolutePath}")
    }

    fun i(message: String) {
        Log.i(TAG, message)
        // SimpleDateFormat is not thread-safe; lines come from the main thread and the player's.
        val line = synchronized(lines) {
            "${stamp.format(Date())} +${SystemClock.uptimeMillis()} $message".also {
                lines.addLast(it)
                while (lines.size > KEEP) lines.removeFirst()
            }
        }
        val f = file ?: return
        writer.execute {
            runCatching {
                if (f.length() > FILE_LIMIT) f.renameTo(File(f.parentFile, "film-diag.old.log"))
                val fresh = !f.exists()
                f.appendText(line + "\n")
                // Created 0600 on Xiaomi MiTV-MFTR0 (Android 14), which adb pull could not read.
                if (fresh) f.setReadable(true, false)
            }
        }
    }

    fun e(message: String, error: Throwable) = i("$message: ${Log.getStackTraceString(error)}")

    /** Logs whatever kills the process before it goes. */
    fun catchCrashes(context: Context) {
        crashDir = runCatching { context.getExternalFilesDir(null) ?: context.filesDir }
            .getOrElse { context.filesDir }
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Crashes) return
        Thread.setDefaultUncaughtExceptionHandler(Crashes(app, previous))
    }

    /**
     * The report for a crash nobody has looked at yet, consumed the moment the screen shows it.
     * Diagnostic builds only; a release build keeps its quiet "two dead starts" rule (11-11).
     */
    fun takeUnreadCrash(context: Context): String? {
        if (!BuildConfig.DIAG) return null
        val p = prefs(context)
        if (!p.getBoolean(KEY_CRASH_UNREAD, false)) return null
        // commit(), not apply(): the process is being replaced and an async write can be lost.
        p.edit().putBoolean(KEY_CRASH_UNREAD, false).commit()
        return lastCrash(context)
    }

    /**
     * A crash has to explain itself without a second trip to the app icon: whoever holds the
     * remote wants the white text screen, not a launcher and "please open it again" (11-11).
     * Ask the system for a fresh Home start before the default handler ends this process; the new
     * process finds KEY_CRASH_UNREAD and draws the report instead of Home. One relaunch per crash,
     * and never twice inside five seconds, so a set that dies on its way in cannot restart forever.
     */
    private fun showCrashNow(app: Context) {
        if (!BuildConfig.DIAG) return
        val p = prefs(app)
        if (p.getBoolean(KEY_CRASH_UNREAD, false)) return
        val now = SystemClock.elapsedRealtime()
        if (now - p.getLong(KEY_RELAUNCH_AT, -60_000L) < 5_000L) return
        p.edit().putBoolean(KEY_CRASH_UNREAD, true).putLong(KEY_RELAUNCH_AT, now).commit()
        val intent = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("from_crash", true)
        runCatching { app.startActivity(intent) }
        Log.i(TAG, "crash: asked for a fresh Home start to show the report")
    }

    /**
     * Where a crash goes, on every build and not only a diagnostic one. A TV whose Home cannot start
     * leaves nothing behind otherwise: no log file, no line, nobody at the set to attach a cable —
     * which is how a Xiaomi Mi Box 4C (Android 6) stayed unexplainable. Kept under Android/data,
     * which a file manager and `adb pull` can both read.
     */
    private fun writeCrash(text: String) {
        val dir = crashDir ?: return
        runCatching {
            dir.mkdirs()
            val f = File(dir, CRASH_FILE)
            if (f.length() > CRASH_KEEP) {
                f.writeText("=== earlier crashes trimmed ===\n" + f.readText().takeLast(CRASH_KEEP / 2))
            }
            val fresh = !f.exists()
            f.appendText(text + "\n")
            if (fresh) f.setReadable(true, false)
        }
    }

    /** The crashes written so far, newest last, for Send Feedback Log and the phone page. */
    fun lastCrash(context: Context): String? = runCatching {
        val dir = crashDir ?: (context.getExternalFilesDir(null) ?: context.filesDir)
        File(dir, CRASH_FILE).takeIf { it.isFile }?.readText()?.takeLast(12_000)
    }.getOrNull()

    /**
     * Whether this start should use the smallest way of drawing Home: true after two starts in a row
     * that never reached a frame. That is what a set which crashes on its way into Home looks like
     * from the outside, and the reader cannot tell us anything else — so the next try draws without
     * the GPU layer and without the animations, which is where a firmware's own limits usually bite.
     *
     * The decision is kept against the version code: a new install gets an ordinary start again,
     * so a fix is never hidden behind a mode remembered from an older build.
     */
    fun safeStart(context: Context): Boolean {
        val p = prefs(context)
        val code = BuildConfig.VERSION_CODE
        val held = p.getInt(KEY_SAFE_CODE, -1)
        if (held == code) return true
        if (held >= 0) p.edit().remove(KEY_SAFE_CODE).putInt(KEY_START_PENDING, 0).apply()
        val starts = p.getInt(KEY_START_PENDING, 0) + 1
        if (starts >= 2) {
            p.edit().putInt(KEY_SAFE_CODE, code).putInt(KEY_START_PENDING, 0).apply()
            return true
        }
        p.edit().putInt(KEY_START_PENDING, starts).apply()
        return false
    }

    /**
     * A frame was drawn: this start worked. Drop both the pending-start count and any compat mode
     * remembered from an earlier start, otherwise a false alarm stayed with the version for life —
     * the next start kept drawing in the reduced mode even on a perfectly healthy set (11-10).
     */
    fun alive(context: Context) {
        val p = prefs(context)
        if (p.getInt(KEY_START_PENDING, 0) != 0 || p.getInt(KEY_SAFE_CODE, -1) >= 0) {
            p.edit().putInt(KEY_START_PENDING, 0).remove(KEY_SAFE_CODE).apply()
        }
    }

    private class Crashes(val app: Context, val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            val whenLine = synchronized(lines) { stamp.format(Date()) }
            val tail = synchronized(lines) { lines.toList().takeLast(60).joinToString("\n") }
            val text = buildString {
                appendLine("=== $whenLine crash on ${t.name} ===")
                appendLine(device())
                appendLine(Log.getStackTraceString(e))
                appendLine("--- last log lines ---")
                append(tail)
            }
            Log.e(TAG, text)
            writeCrash(text)
            val f = file
            if (f != null) runCatching { f.appendText(text + "\n") }
            // Before the default handler ends this process: bring the report up on its own.
            showCrashNow(app)
            previous?.uncaughtException(t, e)
        }
    }

    fun device(): String =
        "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}, ${Build.HARDWARE}, ${Build.BOARD}), " +
            "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.FINGERPRINT}, " +
            "HLine ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    /** The last [n] lines, oldest first. */
    fun recent(n: Int): List<String> = synchronized(lines) { lines.toList().takeLast(n) }

    fun dump(writer: PrintWriter) {
        writer.println("HLine log (${device()}):")
        synchronized(lines) { lines.forEach { writer.println("  $it") } }
    }
}
