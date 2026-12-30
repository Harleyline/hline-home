package app.orchard.tv

import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.os.Build
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.getSystemService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.lifecycleScope
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.apps.CustomIcons
import app.orchard.tv.apps.IconLibrary
import app.orchard.tv.apps.AppNames
import app.orchard.tv.apps.SourceLooks
import app.orchard.tv.apps.TileArtFactory
import app.orchard.tv.guard.GuardSetup
import app.orchard.tv.guard.HomeGuardService
import app.orchard.tv.ui.home.HomeScreen
import app.orchard.tv.ui.home.LiveFilm
import app.orchard.tv.ui.home.asFocusedTile
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.home.TileFaces
import app.orchard.tv.ui.theme.FontWarmup
import app.orchard.tv.ui.theme.canvasDensity
import app.orchard.tv.ui.components.UhdCanvas
import app.orchard.tv.settings.HLineSettings
import app.orchard.tv.wallpaper.PhoneServer
import app.orchard.tv.wallpaper.Wallpapers
import app.orchard.tv.system.BootOpen
import app.orchard.tv.system.DeviceClass
import app.orchard.tv.system.DiagLog
import app.orchard.tv.system.FrameStats
import app.orchard.tv.system.Shots
import app.orchard.tv.wallpaper.HLineFormats
import app.orchard.tv.wallpaper.ScreensaverMode
import app.orchard.tv.system.SystemScreensaver
import app.orchard.tv.system.Diagnostics
import app.orchard.tv.system.MissingClipboard
import app.orchard.tv.system.Sounds
import app.orchard.tv.system.NetKind
import app.orchard.tv.system.Standby
import app.orchard.tv.system.SystemProbe
import app.orchard.tv.system.HisenseSources
import app.orchard.tv.system.IdlePower
import app.orchard.tv.system.TvLight
import app.orchard.tv.system.UsageReport
import app.orchard.tv.system.LaunchFallback
import app.orchard.tv.system.settingsLaunchIntent
import app.orchard.tv.update.Updates
import app.orchard.tv.weather.Weather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {

    // The language chosen in Personalize, applied to everything this activity resolves: strings,
    // dates, the weather's place. Read straight from the prefs, as attach runs before HLineSettings
    // has necessarily started. A test hook on top: `adb shell settings put global
    // hline_locale_preview ja-JP` renders this build in that locale whatever the setting says.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(app.orchard.tv.settings.HLineSettings.localized(newBase))
    }

    private val vm by viewModels<HomeViewModel>()

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = vm.reload()
    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = vm.refreshVolume()
    }

    /** Midnight, or the clock set at boot: a new daily photo, and the next of the rotating ones. */
    private val dayReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Wallpapers.refreshDailyIfStale()
            Wallpapers.rotateIfDue()
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = runOnUiThread {
            vm.refreshNetwork()
            Wallpapers.refreshDailyIfStale(networkCameUp = true)
            Weather.refreshIfStale(networkCameUp = true)
            Updates.checkIfStale()
        }
        override fun onLost(network: Network) = runOnUiThread { vm.refreshNetwork() }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = runOnUiThread { vm.refreshNetwork() }
    }

    // See MissingClipboard.
    override fun getSystemService(name: String): Any? =
        super.getSystemService(name) ?: if (name == CLIPBOARD_SERVICE) MissingClipboard.standIn else null

    /**
     * Started at power-on before the user is unlocked. Home is direct-boot aware so that it, not the
     * firmware's launcher, is what shows then (TCL MT5879 showed its own launcher for a few
     * seconds, PR #334). Until unlock nothing in credential storage can be read (settings, the
     * PIN, photos, the app list), so it shows only the picture Wallpapers keeps for this and
     * starts for real when the user is unlocked.
     */
    private var locked = false

    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = startReal(null)
    }

    private fun showLocked() {        locked = true
        DiagLog.i("onCreate before the user is unlocked; showing the kept backdrop")
        val picture = Wallpapers.lockedBootBackdrop(this)?.takeIf { it.exists() }
            ?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
        window.setBackgroundDrawable(picture?.let { BitmapDrawable(resources, it) } ?: ColorDrawable(Color.BLACK))
        ContextCompat.registerReceiver(this, unlocked, IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_EXPORTED)
        // Unlocked between the check and the registration.
        if (GuardSetup.isUserUnlocked(this)) startReal(null)
    }

    /**
     * Plain text over everything else — a photograph of this screen is the whole report, and any
     * key goes on to Home. A diagnostic build restarts itself the moment it dies, so the report is
     * the first thing this start draws: no "open the app again", no waiting for two dead starts
     * (owner, 11-11). A release build keeps the quiet rule: only after two failed starts, once.
     * The record stays on disk either way.
     */
    private fun showCrashScreen(safe: Boolean): Boolean {
        if (showingCrash) return false
        val unread = DiagLog.takeUnreadCrash(this)
        val report: String
        if (unread != null) {
            report = unread
        } else {
            if (!safe) return false
            val prefs = getSharedPreferences("system", MODE_PRIVATE)
            if (prefs.getBoolean("crash_shown", false)) return false
            report = DiagLog.lastCrash(this) ?: return false
            prefs.edit().putBoolean("crash_shown", true).commit()
        }
        showingCrash = true
        hideSystemBars()
        val screen = TextView(this).apply {
            setBackgroundColor(Color.BLACK)
            setTextColor(Color.WHITE)
            // One screen, readable from a sofa: the head of the trace is what says where it broke,
            // and a photograph has to hold all of it — the rest is in the file beside it.
            textSize = 19f
            setPadding(56, 44, 56, 44)
            isFocusable = true
            isVerticalScrollBarEnabled = true
            movementMethod = android.text.method.ScrollingMovementMethod()
            text = buildString {
                appendLine("HLine Home 上次没有启动起来")
                appendLine()
                appendLine("请把这一屏拍照发给开发者，按任意键进入桌面。")
                appendLine("完整记录在 Android/data/app.orchard.tv/files/film-crash.log")
                appendLine()
                appendLine("────────────────────────────")
                appendLine()
                append(report.lines().filter { it.isNotBlank() }.take(24).joinToString("\n"))
            }
        }
        setContentView(screen)
        return true
    }

    private var realStarted = false
    private var showingCrash = false

    /**
     * Where the firmware ships its own FallbackHome (not one of AOSP's), leaves the locked boot to
     * it: HLine only comes back once the user is unlocked, by the guard or the boot receiver.
     * Redmi Projector 4 and 5 Pro (ASU mt5873, Android 13, com.asu.settings.FallbackHome) stayed
     * on the boot animation for good, with no network and no ADB, from 1.47 on, when Home Guard
     * stopped crashing the process before the unlock and the locked start below got to stay in
     * front; 1.36, before Home was direct-boot aware, booted fine. Not seen on
     * that TV: we have none; the hand-over itself was walked on the Android 13 Google TV emulator.
     * Once per process, so a FallbackHome that steps aside before the unlock cannot start a loop;
     * and only when it starts, or Home would be restarted to HLine again.
     */
    private fun handOverToFirmwareFallbackHome(): Boolean {
        if (handedOverAtBoot) return false
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val fallback = runCatching { packageManager.queryIntentActivities(home, PackageManager.MATCH_SYSTEM_ONLY) }
            .getOrDefault(emptyList())
            .map { it.activityInfo }
            .firstOrNull { it.packageName != packageName && it.name.endsWith(".FallbackHome") && it.name !in AOSP_FALLBACK_HOMES }
            ?: return false
        handedOverAtBoot = true
        val started = runCatching {
            startActivity(home.setClassName(fallback.packageName, fallback.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        DiagLog.i("onCreate before the user is unlocked; ${if (started) "left to" else "could not start"} ${fallback.packageName}/${fallback.name}")
        if (started) finish()
        return started
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        DiagLog.catchCrashes(this)
        if (!GuardSetup.isUserUnlocked(this)) {
            super.onCreate(null)
            if (handOverToFirmwareFallbackHome()) return
            hideSystemBars()
            showLocked()
            return
        }
        super.onCreate(savedInstanceState)
        startReal(savedInstanceState)
    }

    /**
     * The real start, in the window the locked instance already shows. Recreating the activity at
     * the unlock left the screen black for the second or two the new window took: unlock 20.4 s,
     * new window 21.9 s, first frame 22.5 s on an OPPO K9 (ColorOS TV 2.4, 2026-10-24).
     */
    private fun startReal(savedInstanceState: Bundle?) {
        if (realStarted) return
        realStarted = true
        val fromLocked = locked
        if (locked) {
            locked = false
            runCatching { unregisterReceiver(unlocked) }
        }
        DiagLog.init(this)
        // Two starts in a row that never reached a frame mean Home could not come up on this set:
        // the next try draws with what no firmware can refuse (see DiagLog.safeStart).
        val safe = DiagLog.safeStart(this)
        DiagLog.i("onCreate ${intent.action} restored=${savedInstanceState != null}${if (safe) " compat mode" else ""}; ${DiagLog.device()}")
        // Nothing else happens on this start: the screen holds the crash, and a key goes on to Home.
        if (showCrashScreen(safe)) return
        hideSystemBars()
        // Unlocked at power-on: what the system kept. Unlocked under the locked window: nothing to
        // restore, and this is the boot's first real start.
        val fresh = savedInstanceState == null
        FontWarmup.start(this)
        val uhd = UhdCanvas.scale(this)
        Wallpapers.init(this)
        Weather.init(this)
        Updates.init(this)
        Standby.apply(this)
        CustomIcons.init(this)
        IconLibrary.init(this)
        SourceLooks.init(this)
        AppNames.init(this)
        HLineSettings.init(this)
        // The anonymous install line, once per version, and only once the owner said yes to the
        // card in Personalize (system/UsageReport): a build without an address sends nothing.
        UsageReport.start(this)
        // The families follow the language: on this Android the two scripts no TV ships can only
        // be the base family, so the styles are built for the one the app is speaking.
        app.orchard.tv.ui.theme.Type.applyLanguage(HLineSettings.localeTag(this))
        // After the settings: the artwork's size follows the number of apps a row.
        TileArtFactory.useCanvasDensity(canvasDensity(resources.displayMetrics) * uhd)
        Sounds.init(this)
        val reducedMotion = safe || Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        // The home screen paints every pixel itself; a window background would be one more
        // full-screen fill per frame for the TV's GPU. Only until Home's first frame, the backdrop
        // baked at the last start, so the window never shows black while Compose sets up. Without
        // one, keep what the window already shows (the kept backdrop of a locked start).
        val baked = Wallpapers.backdrop
        if (baked != null) window.setBackgroundDrawable(BitmapDrawable(resources, baked.asAndroidBitmap()))
        // Clear whatever the window showed until the first frame (the baked backdrop, or the kept
        // one of a locked start): from then on Home paints every pixel itself.
        window.decorView.viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                // Not from inside the draw itself.
                idleHandler.post {
                    DiagLog.alive(this@MainActivity) // Home is up: this start is not one that failed
                    window.setBackgroundDrawable(null)
                    window.decorView.viewTreeObserver.removeOnDrawListener(this)
                }
            }
        })
        if (DiagLog.modeSwitch(this)) preferSmoothestRefreshRate() else DiagLog.i("refresh rate left as it is (mode_switch off)")
        // Software rendering used to be the compat mode's fallback. It cannot be one: on Android 8+
        // any Bitmap.Config.HARDWARE image throws "Software rendering doesn't support hardware
        // bitmaps" the moment a panel draws it. Home's first frame draws none, so the set looked
        // healthy until the control centre opened and died (owner, 11-10). Compat mode now only
        // stills the animations and offers the crash screen; the GPU layer stays as the system made it.
        FrameStats.attach(window)
        logWindow()

        val home: @Composable () -> Unit = {
            // TVs ship at different densities for the same 1080p panel (Xiaomi 320dpi, TCL 240dpi),
            // which would make the same layout bigger on one and smaller on the other. HLine is
            // designed on a 960×540 canvas, so it scales that canvas to whatever the panel is.
            val canvas = Density(
                density = canvasDensity(resources.displayMetrics),
                fontScale = LocalDensity.current.fontScale,
            )
            CompositionLocalProvider(LocalReducedMotion provides reducedMotion, LocalDensity provides canvas) {
                HomeScreen(
                    vm = vm,
                    onLaunch = ::launch,
                    onOpen = ::open,
                    onAppInfo = { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", it, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                    onUninstall = { open(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", it, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                    // Posted so the key-up of the Back press that started it does not end it at once.
                    onStartScreensaver = { idleHandler.postDelayed({ startScreensaver(asked = true) }, 150) },
                )
            }
        }
        if (Build.VERSION.SDK_INT >= 29 && uhd > 1f) {
            setContentView(UhdCanvas.host(this, ComposeView(this).apply { setContent(home) }, uhd))
        } else {
            setContent(content = home)
        }
        // For screenshots on firmware that returns a black frame to screencap (system/Shots.kt).
        Shots.attach(window)

        ContextCompat.registerReceiver(
            this, screenOnReceiver,
            IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // Control Center shows things that change while it is open (Home Guard binds a few seconds
        // after HLine starts): look again every few seconds, only while it is open and HLine is on screen.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                snapshotFlow { vm.overlay is Overlay.ControlCenter }.collectLatest { open ->
                    while (open) {
                        delay(PANEL_REFRESH_MS)
                        vm.refreshPanel()
                    }
                }
            }
        }
        if (fresh && firstStartSinceBoot()) openBootSource("boot")
        if (intent.getBooleanExtra(EXTRA_WOKE, false)) openBootSource("brought back on wake")
        if (intent.getBooleanExtra(EXTRA_REOPEN_BOOT, false)) openBootSource("covered by the stock launcher", again = true)
        if (fromLocked) {
            // This window already went through onStart and onResume while locked (both returned
            // early) and the system will not call them again unless it stops and starts the
            // activity: do their work for the state it is in now. Doing it unconditionally would
            // register receivers while stopped, or mark HLine resumed with the screen off.
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) startWork()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) resumeWork()
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    /**
     * The system is short of memory. On a 1-2 GB TV HLine is killed in the background while a
     * video plays, and Home then starts cold at the next press of Home; what it can
     * make again cheaply goes first, so that it is less likely to be the process picked.
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Memory running low, or HLine in the background on the system's list to kill. Not merely
        // Home out of sight (UI_HIDDEN, every time an app opens): coming back, the first moves along
        // the row would make the focused faces again on the main thread.
        if (level < TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_UI_HIDDEN) return
        DiagLog.i("trim memory, level $level")
        Wallpapers.trimMemory()
        TileFaces.trimMemory()
    }

    override fun onDestroy() {
        if (locked) runCatching { unregisterReceiver(unlocked) }
        runCatching { unregisterReceiver(screenOnReceiver) }
        super.onDestroy()
    }

    // ---- The input the TV starts on ----

    private var bootSourceOpenedAt = Long.MIN_VALUE / 2

    /**
     * Woken with HLine still in front (TCL keeps it through standby). Where the firmware killed
     * HLine instead (Xiaomi), Home Guard brings it back with [EXTRA_WOKE].
     */
    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) { BootOpen.noteScreenOff(context); return }
            idleHandler.postDelayed({
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) openBootSource("screen on")
            }, 1500)
        }
    }

    /** Once per boot (Settings.Global.BOOT_COUNT, Android 7+), within a few minutes of it. */
    private fun firstStartSinceBoot(): Boolean {
        if (SystemClock.elapsedRealtime() > 3 * 60 * 1000L) return false
        if (Build.VERSION.SDK_INT < 24) return true
        val boot = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
        val prefs = getSharedPreferences("system", MODE_PRIVATE)
        if (boot < 0 || prefs.getInt("boot_source_boot", -2) == boot) return false
        prefs.edit().putInt("boot_source_boot", boot).apply()
        return true
    }

    /**
     * Opens the input or app the owner wants the TV to start on, if any. Both list with the apps,
     * so wait for them a moment. Several routes may fire for one wake; the first wins.
     */
    private fun openBootSource(reason: String, again: Boolean = false) {
        val id = HLineSettings.bootSource
        val pkg = HLineSettings.bootApp
        if (id == null && pkg == null) return
        if (!again && SystemClock.elapsedRealtime() - bootSourceOpenedAt < 15_000) return
        if (!again && !BootOpen.due(this)) {
            android.util.Log.i("HLine", "$reason: already opened ${id ?: pkg} since the TV came on")
            return
        }
        bootSourceOpenedAt = SystemClock.elapsedRealtime()
        lifecycleScope.launch {
            // An app opens from its own entry at once: listing every app took 6.5 s at power-on on
            // Xiaomi MiTV-MFTR0 once HLine came up earlier in the boot, all of it on PatchWall's
            // heels. Inputs and HLine's own tiles (AppCatalog.shortcuts) only Home lists.
            val direct = pkg?.let { p ->
                runCatching {
                    val launch = packageManager.getLeanbackLaunchIntentForPackage(p) ?: packageManager.getLaunchIntentForPackage(p)
                    launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                        ?.let { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString() to it }
                }.getOrNull()
            }
            // Inputs can take a while to list right after a wake (Xiaomi MiTV-MTEQ0).
            val intent = direct ?: withTimeoutOrNull(30_000) {
                snapshotFlow {
                    if (id != null) vm.sources.firstOrNull { it.id == id }?.let { it.label to it.intent }
                    else vm.entry(pkg!!)?.let { it.label to it.launchIntent() }
                }.filterNotNull().first()
            } ?: run {
                android.util.Log.w("HLine", "$reason: ${id ?: pkg} not listed; not opening it")
                return@launch
            }
            // A live TV app opened before the network is up shows an error and stays on it: a box
            // that boots fast had no network yet. Inputs need none.
            if (id == null && SystemProbe.network(this@MainActivity).kind == NetKind.Offline) {
                withTimeoutOrNull(BOOT_APP_NETWORK_WAIT_MS) {
                    while (SystemProbe.network(this@MainActivity).kind == NetKind.Offline) delay(500)
                }
            }
            android.util.Log.i("HLine", "$reason: opening ${intent.first}, what the TV starts on")
            BootOpen.noteOpened(this@MainActivity)
            openedAppSinceHome = true
            open(intent.second)
        }
    }

    /**
     * Runs Home at the fastest refresh rate the panel can switch to without going black, so focus
     * and scrolling move as smoothly as the TV allows (a 120 Hz TV that idles its UI at 60 Hz).
     * Only seamless switches, which Android 12 can name: on a TV a mode change is otherwise a second
     * of black screen, every time Home comes back. Xiaomi MiTV-MFTR0 and MFFU1 have a single 60 Hz
     * mode; TCL MT5879 (Android 11) lists 50 to 120 Hz but cannot say which switches are seamless,
     * so both stay as they are.
     *
     * Only on a TV with the headroom ([DeviceClass.capable]): twice the frames is twice the GPU's
     * work, and a 120 Hz mode on a two-core box drops every other frame instead of looking smoother.
     * Before Android 12 nothing says which switches are seamless, so there the rate is only a hint
     * (`preferredRefreshRate`) and the firmware decides — Sony's Android 10 sets report a 120 Hz
     * panel and hand Home 60 Hz, and this is all they will take without a black screen.
     */
    private fun preferSmoothestRefreshRate() {
        // Twice the frames is twice the GPU's work: Lite stays at the rate the TV chose.
        if (HLineSettings.lite) return DiagLog.i("refresh rate left as it is (lite effects)")
        if (!DeviceClass.capable(this)) return DiagLog.i("refresh rate left as it is (no headroom: ${DeviceClass.describe(this)})")
        val d = display() ?: return
        val current = d.mode
        if (Build.VERSION.SDK_INT < 31) {
            val best = d.supportedModes
                .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                .maxByOrNull { it.refreshRate }?.refreshRate ?: return
            if (best <= current.refreshRate + 0.5f) return
            window.attributes = window.attributes.apply { preferredRefreshRate = best }
            DiagLog.i("refresh rate hint ${current.refreshRate} -> $best Hz (a hint: only Android 12 says which switches are seamless)")
            return
        }
        val seamless = current.alternativeRefreshRates
        val best = d.supportedModes
            .filter { m ->
                m.physicalWidth == current.physicalWidth && m.physicalHeight == current.physicalHeight &&
                    m.refreshRate <= 144.5f && seamless.any { kotlin.math.abs(it - m.refreshRate) < 0.5f }
            }
            .maxByOrNull { it.refreshRate }
            ?.takeIf { it.refreshRate > current.refreshRate + 0.5f } ?: return
        DiagLog.i("refresh rate ${current.refreshRate} -> ${best.refreshRate} Hz (mode ${best.modeId})")
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    // ---- What Home's window does, for a TV whose logcat shows nothing (see DiagLog) ----

    private var draws = 0
    private var keysLogged = 0

    private fun logWindow() {
        val m = resources.displayMetrics
        val modes = if (Build.VERSION.SDK_INT >= 23) display()?.let { d ->
            val alt = if (Build.VERSION.SDK_INT >= 31) d.mode.alternativeRefreshRates.joinToString() else "?"
            "mode ${d.mode.modeId} ${d.mode.physicalWidth}x${d.mode.physicalHeight}@${d.mode.refreshRate} (seamless: $alt) of " +
                d.supportedModes.joinToString { "${it.modeId}:${it.physicalWidth}x${it.physicalHeight}@${it.refreshRate}" }
        } else null
        DiagLog.i(
            "display ${m.widthPixels}x${m.heightPixels} ${m.densityDpi}dpi, canvas density ${canvasDensity(m)}, uhd ${UhdCanvas.scale(this)} (${UhdCanvas.why}); $modes; " +
                "hwui ${systemProperty("debug.hwui.renderer")}, soft_layer=${DiagLog.softLayer(this)}, saver_fade_offscreen=${DiagLog.saverFadeOffscreen(this)}",
        )
        window.decorView.viewTreeObserver.addOnDrawListener {
            draws++
            if (draws <= 3) DiagLog.i("draw $draws: ${window.decorView.width}x${window.decorView.height}, hw=${window.decorView.isHardwareAccelerated}")
        }
        // A heartbeat for the first two minutes: whether frames come at all, keys arrive and Home is in.
        for (s in 2..120 step 6) idleHandler.postDelayed({
            val asked = SystemClock.uptimeMillis()
            Choreographer.getInstance().postFrameCallback {
                DiagLog.i(
                    "${s}s: frame after ${SystemClock.uptimeMillis() - asked} ms, draws $draws, " +
                        "focus ${window.decorView.hasWindowFocus()}, shown ${window.decorView.isShown}, " +
                        "state ${lifecycle.currentState}, apps ${vm.apps.size} loaded ${vm.loaded}, " +
                        "screensaver ${vm.screensaverVisible}, overlay ${vm.overlay}",
                )
            }
        }, s * 1000L)
    }

    private fun display(): android.view.Display? =
        if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay

    private fun systemProperty(key: String): String? = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, key) as String
    }.getOrNull()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        DiagLog.i("window focus $hasFocus")
    }

    override fun dump(prefix: String, fd: java.io.FileDescriptor?, writer: java.io.PrintWriter, args: Array<out String>?) {
        super.dump(prefix, fd, writer, args)
        if (locked) return
        // `... MainActivity report`: what tools/report.sh pastes into an issue.
        if (args?.contains("report") == true) writer.print(Diagnostics.report(this)) else DiagLog.dump(writer)
    }

    // ---- Screensaver: HLine's own, before the firmware's ad-carrying one can start ----

    private val idleHandler = Handler(Looper.getMainLooper())
    private val showScreensaver = Runnable { startScreensaver(asked = false) }

    /** Home's bounce did not bring HLine back in time: the film lets its decoder go as usual. */
    private val endHomeBounce = Runnable {
        if (vm.homeBounce) DiagLog.i("not back from Home's bounce; the film lets go")
        vm.homeBounce = false
    }

    /**
     * The minutes chosen in Personalize without a key, and the TV goes to standby: the window lets
     * go of the screen so the TV's own delay — the same minutes, see [IdlePower.arm] — can put it
     * to sleep. The picture keeps the brightness it had: HLine no longer dims it on the way there
     *. Not while an app is in front: then the key is not aimed at the desktop at
     * all.
     */
    private val holdStandby = Runnable {
        if (locked || !vm.resumed) return@Runnable
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // The strip goes out first: the firmware freezes the app that drives it the moment the set
        // suspends, so a broadcast sent after the delay would find nobody to act on it (MiTV-MFTP0,
        // 幻彩随影 over USB-serial; see TvLight).
        TvLight.put(this, true)
        idleHandler.postDelayed(standbyNow, LED_LEAD_MS)
    }

    /** [holdStandby]'s second half, once the strip has had its [LED_LEAD_MS] to go dark. */
    private val standbyNow = Runnable { IdlePower.forceSleep(this) }

    /**
     * [asked]: Back, or "Start now", rather than the idle timer.
     *
     * Where HLine's dream is the TV's screensaver (TCL), that dream is the one shown either way:
     * Home's own screensaver was a second one, which the TV's timer then replaced with the dream
     * (in its own quality), and which never held it off (TCL MT5879). With "System" chosen, HLine
     * starts nothing on the timer, and Back starts the firmware's.
     */
    private fun startScreensaver(asked: Boolean) {
        HLineSettings.relock()
        if (Wallpapers.screensaver == ScreensaverMode.System) {
            if (asked && !SystemScreensaver.startFirmware(this)) DiagLog.i("no system screensaver to start")
            return
        }
        // HLineFilms over the film wallpaper: Home carries the wallpaper's film on, the same player in
        // the same format, so there is no black between them; the dream would be a new player in a
        // new window, and showed black even in 4K (TCL MT5879). Not with Dolby Vision chosen by hand,
        // which the wallpaper does not play (HLineFormats.screensaverCarriesWallpaper).
        val carry = Wallpapers.selectedId == Wallpapers.LIVE && Wallpapers.screensaver == ScreensaverMode.Films &&
            HLineFormats.screensaverCarriesWallpaper(this)
        if (!carry && !dreamFails && SystemScreensaver.isHLineFilms(this)) {
            // The dream's film needs the decoder the wallpaper's holds: TCL MT5879 failed Dolby
            // Vision beside it and the dream fell back to 4K HEVC.
            LiveFilm.onHome?.letDecoderGo()
            if (SystemScreensaver.startDream(this)) {
                DiagLog.i("screensaver starts as the system's dream")
                dreamAskedAt = SystemClock.uptimeMillis()
                return
            }
            LiveFilm.onHome?.goOn()
        }
        DiagLog.i("screensaver starts (${Wallpapers.screensaver})")
        vm.screensaverVisible = true
        // Holding the screen on keeps the firmware's screensaver from starting over ours. After a
        // long stretch, let go so the TV's own power policy can still turn the panel off. Not
        // where the screen never goes off: letting go only handed it to the firmware's
        // screensaver, Xiaomi's a minute later, 4 h into HLine's (MiTV-MFTR0, 2026-10-27 03:35).
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!screenNeverOff()) idleHandler.postDelayed(releaseScreen, SCREENSAVER_HOLD_MS)
    }
    private val releaseScreen = Runnable { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    /**
     * When HLine last asked the system for its dream. The dream's starter closes at once and Home
     * resumes; a dream that shows pauses it again within a moment. Hisense VIDAA (MT9655, Android
     * 14; T963D4, Android 11) never shows it, so Home stayed in front, its
     * wallpaper's film let go for nothing.
     */
    private var dreamAskedAt = Long.MIN_VALUE / 2
    private val dreamCheck = Runnable {
        // Up to Android 10 the dream is a window over Home, which stays resumed: the focus says.
        if (!vm.resumed || !hasWindowFocus()) return@Runnable
        dreamFails = true
        DiagLog.i("the system's dream did not show; HLine's own screensaver instead")
        LiveFilm.onHome?.goOn()
        startScreensaver(asked = false)
    }
    private var swallowKeyUp = -1

    /**
     * Until when every key only finishes waking the screensaver. An IR remote can send one press as
     * two (TCL MT5879: a Down that woke it, then another that moved focus into the grid); Xiaomi's
     * Bluetooth remote never did.
     */
    private var wakeQuietUntil = 0L
    private var swallowTouch = false

    /** An app (or the stock launcher) was opened from the grid and Home has not been pressed since. */
    private var openedAppSinceHome = false

    private fun restartIdleTimer() {
        vm.lastInputAt = SystemClock.uptimeMillis()
        IdlePower.armIfSpent(this)
        TvLight.put(this, false)
        idleHandler.removeCallbacks(holdStandby)
        idleHandler.removeCallbacks(standbyNow)
        idleHandler.postDelayed(holdStandby, HLineSettings.standbyAfterMs)
        idleHandler.removeCallbacks(showScreensaver)
        if (HLineSettings.screensaverMinutes != HLineSettings.NEVER) {
            idleHandler.postDelayed(showScreensaver, idleBeforeScreensaver())
            if (holdsOffTheDream() && window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON == 0) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        // Not with "System": the firmware's screensaver is wanted then, and holding the screen on
        // held it off (Xiaomi's starts on its own timer, screen_saver_timeout).
        else if (Wallpapers.screensaver != ScreensaverMode.System &&
            window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON == 0 && screenNeverOff()) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /**
     * HLine's screensaver has to start before the firmware's (ad-carrying) one. Xiaomi keeps its
     * delay in system/screen_saver_timeout: 120000 on some MiTV-MFTR0 units, 480000 on others, -1
     * when off. Start 15 s ahead of it when it is shorter than the delay chosen in Personalize.
     */
    /**
     * "Never" for the screensaver, on a TV whose screen itself never goes off: Home keeps the
     * screen on, which also holds off the firmware's own screensaver. Xiaomi's HyperOS one is not
     * the system's (screen_saver_timeout, 8 minutes on MiTV-MFTR0) and came up over Home anyway,
     * read as the screensaver "jumping back" to Xiaomi's. Where the screen does go off, that stays.
     */
    private fun screenNeverOff(): Boolean =
        runCatching { Settings.System.getLong(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT) }.getOrDefault(0L) >= 24 * 60 * 60 * 1000L

    private fun idleBeforeScreensaver(): Long {
        val chosen = HLineSettings.screensaverMinutes * 60_000L
        // Where HLine's dream is the TV's screensaver, the TV starts it on its own after
        // screen_off_timeout (TCL MT5879: 2 minutes); Home starts its own first, so that the
        // film wallpaper's film can carry on (startScreensaver).
        val firmware = firmwareScreensaverDelay() ?: dreamDelay()?.takeUnless { holdsOffTheDream() }
        return if (firmware != null && firmware > 0) minOf(chosen, maxOf(30_000L, firmware - 15_000L))
        else chosen
    }

    private fun firmwareScreensaverDelay(): Long? =
        runCatching { Settings.System.getLong(contentResolver, "screen_saver_timeout") }.getOrNull()?.takeIf { it > 0 }

    private fun dreamDelay(): Long? =
        if (SystemScreensaver.isHLineFilms(this)) runCatching { Settings.System.getLong(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT) }.getOrNull()?.takeIf { it > 0 } else null

    /**
     * Where the TV's own delay for HLine's dream is shorter than the one chosen in Personalize,
     * Home holds the screen on until its own screensaver starts, rather than starting 15 s ahead
     * of the TV: Coocaa C10 keeps screen_off_timeout at 60 s and its settings do not change it, so
     * every choice came out as 45 s. Only HLine's dream is held off this way; a firmware
     * screensaver of its own (screen_saver_timeout) is still beaten to it. The flag is the Home
     * window's, so it lets go as the dream covers Home and the TV's power policy goes on from there.
     */
    private fun holdsOffTheDream(): Boolean {
        if (firmwareScreensaverDelay() != null) return false
        val dream = dreamDelay() ?: return false
        return HLineSettings.screensaverMinutes * 60_000L > dream - 15_000L
    }

    private fun hideScreensaver() {
        if (vm.screensaverVisible) DiagLog.i("screensaver ends")
        vm.screensaverVisible = false
        idleHandler.removeCallbacks(releaseScreen)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (showingCrash) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                showingCrash = false
                idleHandler.post { recreate() } // not from inside the key dispatch
            }
            return true
        }
        if (locked) return super.dispatchKeyEvent(event)
        if (event.keyCode == dreamWokeKey) {
            DiagLog.i("key ${KeyEvent.keyCodeToString(event.keyCode)} #${event.repeatCount} is the rest of the press that woke the dream")
            if (event.action == KeyEvent.ACTION_UP) { dreamWokeKey = -1; return true }
            if (event.repeatCount > 0) return true
            dreamWokeKey = -1 // a new press of the same key
        }
        if (keysLogged++ < 200) DiagLog.i("key ${KeyEvent.keyCodeToString(event.keyCode)} ${if (event.action == KeyEvent.ACTION_DOWN) "down" else "up"} #${event.repeatCount} at ${event.eventTime}, view focused ${currentFocus != null}")
        restartIdleTimer()
        // The key that wakes the screensaver only wakes it, silently.
        if (!vm.screensaverVisible && event.keyCode != swallowKeyUp) Sounds.onKey(event)
        // Left / right step through the films or photos and keep the screensaver up.
        if (vm.screensaverVisible && vm.screensaverSkips.onKey(event)) return true
        if (vm.screensaverVisible && event.action == KeyEvent.ACTION_DOWN) {
            // The key that wakes the screen only wakes it; it does not also move focus or open an app.
            hideScreensaver()
            swallowKeyUp = event.keyCode
            wakeQuietUntil = SystemClock.uptimeMillis() + WAKE_QUIET_MS
            return true
        }
        // The waking key, repeats included, through to its lift; and anything else just after.
        if (event.keyCode == swallowKeyUp) {
            if (event.action == KeyEvent.ACTION_UP) swallowKeyUp = -1
            return true
        }
        if (event.eventTime < maxOf(wakeQuietUntil, dreamWokeAt + WAKE_QUIET_MS)) {
            DiagLog.i("key ${KeyEvent.keyCodeToString(event.keyCode)} right after waking, ignored")
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (locked) return super.dispatchTouchEvent(event)
        restartIdleTimer()
        // As with keys: the touch that ends the screensaver only ends it, through to the lift.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            swallowTouch = vm.screensaverVisible
            if (swallowTouch) hideScreensaver()
        }
        if (swallowTouch) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) swallowTouch = false
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (locked) return
        DiagLog.i("onNewIntent ${intent.action}")
        if (intent.getBooleanExtra(EXTRA_WOKE, false)) openBootSource("brought back on wake")
        if (intent.getBooleanExtra(EXTRA_REOPEN_BOOT, false)) openBootSource("covered by the stock launcher", again = true)
        if (intent.action == ACTION_PREVIEW_SCREENSAVER) {
            idleHandler.post { startScreensaver(asked = true) }
            return
        }
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Intent.ACTION_MAIN) {
            // Since 1.11 Home Guard answers Home from an app by bringing HLine back with this same
            // intent, so the intent alone cannot tell Home-on-Home from coming back from an app.
            vm.onHomePressed(resetFocus = !openedAppSinceHome)
            openedAppSinceHome = false
        }
    }

    override fun onStart() {
        super.onStart()
        if (locked) return
        startWork()
    }

    /** What onStart does once the user is unlocked; also run by a start that was locked before. */
    private fun startWork() {
        DiagLog.i("onStart")
        // The phone and computer page, at any time the TV is on (only once unlocked: its token is
        // in credential-protected storage).
        lifecycleScope.launch(Dispatchers.IO) { PhoneServer.listen(this@MainActivity) }
        GuardSetup.ensureEnabled(this)
        idleHandler.postDelayed({ GuardSetup.rebindIfStalled(this) }, 5_000)
        vm.reloadIfPackagesChanged()
        ContextCompat.registerReceiver(
            this, packageReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this, volumeReceiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            ContextCompat.RECEIVER_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this, dayReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        getSystemService<ConnectivityManager>()?.let { cm ->
            if (Build.VERSION.SDK_INT >= 24) cm.registerDefaultNetworkCallback(networkCallback)
            // A request leaves VPNs out unless told otherwise; the status pill shows one coming up.
            else cm.registerNetworkCallback(NetworkRequest.Builder().removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), networkCallback)
        }
        // Apps can change while HLine is in the background without it hearing about it.
        vm.reload()
        Wallpapers.refreshDailyIfStale()
        Wallpapers.rotateIfDue()
        Weather.refreshIfStale()
        Updates.checkIfStale()
    }

    private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null

    /** 前台持有高性能 Wi-Fi 锁，阻止电视芯片在无操作时进入省电休眠导致延迟升高与信号虚降。 */
    private fun acquireWifiLock() {
        runCatching {
            val lock = wifiLock ?: run {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                    ?: return
                val mode = if (Build.VERSION.SDK_INT >= 29) {
                    android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wm.createWifiLock(mode, "HLineHome:WifiPerf").apply {
                    setReferenceCounted(false)
                    wifiLock = this
                }
            }
            if (!lock.isHeld) lock.acquire()
        }
    }

    private fun releaseWifiLock() {
        runCatching {
            wifiLock?.takeIf { it.isHeld }?.release()
        }
    }

    override fun onResume() {
        super.onResume()
        // Three minutes between weather readings while someone is in front.
        Weather.active = true
        acquireWifiLock()
        if (locked) return
        resumeWork()
    }

    /** What onResume does once the user is unlocked; also run by a start that was locked before. */
    private fun resumeWork() {
        vm.resumed = true
        idleHandler.removeCallbacks(endHomeBounce)
        vm.homeBounce = false
        DiagLog.i("onResume; screensaver after ${idleBeforeScreensaver() / 1000} s")
        IdlePower.arm(this)
        if (SystemClock.uptimeMillis() - dreamAskedAt < 1_000) idleHandler.postDelayed(dreamCheck, 1_500)
        restartIdleTimer()
        GuardSetup.setHomeInFront(this, true)
        HomeGuardService.onHLineResumed()
        Updates.onHomeResumed()
        vm.refreshSystem()
        // Back in front by any route (Home was handled in onNewIntent, which runs first; Back from
        // the app lands here directly), so the next Home press is a Home-on-Home again.
        openedAppSinceHome = false
        LaunchFallback.next()?.let {
            DiagLog.i("the page just opened closed at once; opening ${it.component ?: it.action}")
            open(it)
        }
    }

    override fun onPause() {
        super.onPause()
        // Half an hour while the screen is dark, kept going by Weather's own ticker.
        Weather.active = false
        releaseWifiLock()
        if (locked) return
        vm.resumed = false
        DiagLog.i("onPause")
        GuardSetup.setHomeInFront(this, false)
        if (HomeGuardService.onHLinePaused()) {
            // Only Home's bounce: the film plays on, unless HLine is not back soon after all
            // (Home pressed again and again, the recent apps opened).
            vm.homeBounce = true
            idleHandler.removeCallbacks(endHomeBounce)
            idleHandler.postDelayed(endHomeBounce, HOME_BOUNCE_MS)
        }
        idleHandler.removeCallbacks(showScreensaver)
        idleHandler.removeCallbacks(dreamCheck)
        hideScreensaver()
    }

    override fun onStop() {
        super.onStop()
        if (locked) return
        DiagLog.i("onStop")
        // Out of sight after all: no bounce to wait out (homeBounce).
        idleHandler.removeCallbacks(endHomeBounce)
        vm.homeBounce = false
        // An app, the screensaver or standby in front: the PIN is asked again, as in Lite.
        HLineSettings.relock()
        unregisterReceiver(packageReceiver)
        unregisterReceiver(volumeReceiver)
        unregisterReceiver(dayReceiver)
        runCatching { getSystemService<ConnectivityManager>()?.unregisterNetworkCallback(networkCallback) }
    }

    /** Opens an app, growing it out of its tile. */
    private fun launch(app: AppEntry, bounds: Rect?) {
        // The TV's settings app behind the parental PIN as well, not only Control Center's button.
        if (HLineSettings.locked && SystemProbe.isSettingsApp(this, app.packageName)) {
            vm.whenUnlocked { launch(app, bounds) }
            return
        }
        openedAppSinceHome = true
        // The stock launcher (Xiaomi's PatchWall, with the maker's own iQIYI / Mango content) opens
        // through the system Home action where it can; see HomeGuardService.openStockLauncher.
        if (HomeGuardService.isStockHome(app.packageName) &&
            HomeGuardService.openStockLauncher(app.packageName) { runCatching { startActivity(app.launchIntent()) }.isSuccess }
        ) return
        val options = bounds?.asFocusedTile()?.let {
            ActivityOptions.makeScaleUpAnimation(
                window.decorView, it.left.toInt(), it.top.toInt(), it.width.toInt(), it.height.toInt(),
            ).toBundle().apply {
                // The options name HLine's package, and on TCL 65C6 (MStar m7221, Android 8) the
                // app opened with them ran as HLine's: 云视听极光 failed its settings read for a
                // package not its own and 凤凰秀's packer refused to load; both opened from adb
                //. A scale-up needs no package; not yet tried on that TV.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) remove("android:activity.packageName")
            }
        }
        try {
            if (HisenseSources.open(this, app.launchIntent())) return
            startActivity(settingsLaunchIntent(this, app.launchIntent()), options)
        } catch (e: Exception) {
            // XGIMI (GMUI): nothing answers the passthrough intent a source tile carries, so the tile
            // opens the source page of its settings service instead.
            if (app.source != null && SystemProbe.openInputPicker(this)) return
            Toast.makeText(this, getString(R.string.launch_failed, app.label), Toast.LENGTH_SHORT).show()
        }
    }

    private fun open(intent: Intent) {
        try {
            SystemProbe.startSettingsIntent(this, intent)
        } catch (e: Exception) {
            // XGIMI (GMUI): its inputs carry a passthrough intent that nothing answers, so switching
            // goes through the source page of its settings service.
            if (intent.data?.host == "android.media.tv" && SystemProbe.openInputPicker(this)) return
            LaunchFallback.next()?.let { return open(it) }
            Toast.makeText(this, R.string.unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        /** How long the film waits for HLine to come back from Home's bounce (MFTR0: 120-290 ms). */
        private const val HOME_BOUNCE_MS = 500L

        /**
         * How long the back-of-the-set strip is given to go dark before the set is put to standby:
         * one broadcast to `com.xiaomi.mitv.light`, one serial write, measured at ~20 ms on
         * MiTV-MFTP0; the rest is room for a loaded main thread.
         */
        private const val LED_LEAD_MS = 600L

        /** The system's dream did not show when asked (see dreamCheck); for this process. */
        private var dreamFails = false

        /** See handOverToFirmwareFallbackHome; for this process. */
        private var handedOverAtBoot = false
        private val AOSP_FALLBACK_HOMES = setOf("com.android.settings.FallbackHome", "com.android.tv.settings.system.FallbackHome", "com.android.tv.settings.ui.activity.FallbackHome")

        /** How Home Guard and the boot receiver bring HLine back: the same task the launcher entry uses. */
        fun bringBackIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

        const val SCREENSAVER_HOLD_MS = 4 * 60 * 60 * 1000L

        /** How often an open Control Center looks again at what it shows. */
        private const val PANEL_REFRESH_MS = 3_000L

        /** How long the app the TV starts on waits for a network at most. */
        private const val BOOT_APP_NETWORK_WAIT_MS = 20_000L

        /** `adb shell am start -a app.orchard.tv.PREVIEW_SCREENSAVER -n app.orchard.tv/.MainActivity` */
        const val ACTION_PREVIEW_SCREENSAVER = "app.orchard.tv.PREVIEW_SCREENSAVER"

        /** Set by Home Guard when it brings HLine back after standby or a boot. */
        const val EXTRA_WOKE = "app.orchard.tv.WOKE"

        /** Set by Home Guard when the stock launcher came down over what the TV starts on. */
        const val EXTRA_REOPEN_BOOT = "app.orchard.tv.REOPEN_BOOT"

        /** How long after the key that woke a screensaver other keys are still taken as waking it. */
        const val WAKE_QUIET_MS = 400L

        /**
         * When the system's screensaver (HLineDream) last ended on a key, in uptime: a second press
         * the remote sent with it reaches Home, which takes it as waking too.
         */
        @Volatile
        var dreamWokeAt = 0L

        /**
         * The key that woke HLineDream, until its lift. The rest of that press (its repeats and its
         * lift) comes to Home once the dream is gone; on TCL MT5879 the dream's teardown can hold
         * the lift back long enough for Android to repeat the key, and one Down moved focus several
         * rows. Set by HLineDream.
         */
        @Volatile var dreamWokeKey = -1
    }
}
