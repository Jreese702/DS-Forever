package app.gamenative

import android.hardware.display.DisplayManager
import android.os.Build
import android.os.StrictMode
import android.util.DisplayMetrics
import android.view.Display
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.NavController
import app.gamenative.events.EventDispatcher
import app.gamenative.ui.screen.xserver.RadialMenuCoordinator
import android.app.Application
import com.winlator.container.Container
import com.winlator.inputcontrols.InputControlsManager
import com.winlator.widget.InputControlsView
import com.winlator.widget.TouchpadView
import com.winlator.widget.XServerRendererView
import com.winlator.xenvironment.XEnvironment
import timber.log.Timber
import dagger.hilt.android.HiltAndroidApp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

typealias NavChangedListener = NavController.OnDestinationChangedListener

@HiltAndroidApp
class PluviaApp : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        android.system.Os.setenv("EVSHIM_BASE_PATH", filesDir.absolutePath, true)

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        } else {
            Timber.plant(ReleaseTree())
        }

        CrashHandler.initialize(this)
        // how the last run ended, when it was a crash / native crash / ANR / low-memory kill: a report the player can share
        Thread({ CrashLogs.recordLastExit(this) }, "crash-logs").apply { isDaemon = true; start() }
        PrefManager.init(this)
        // the user's ruling 2026-11-18: old backups / dumps / reports past their caps go, in the background, never while the game runs
        runCatching { com.jrees.wowcompanion.AppTidy.startInBackground(this) }
        // issue 568: the indoor maps' quiet service (IndoorBuildService), asked for by the builder's keep-alive only after a game
        com.jrees.wowcompanion.IndoorKeepAlive.service = IndoorBuildService.Control
    }

    companion object {
        @JvmField
        val events: EventDispatcher = EventDispatcher()
        internal var onDestinationChangedListener: NavChangedListener? = null

        private lateinit var instance: PluviaApp
        @Volatile private var cachedDefaultScreenSize: String? = null

        // TODO: find a way to make this saveable, this is terrible (leak that memory baby)
        internal var xEnvironment: XEnvironment? = null
        internal var xServerView: XServerRendererView? = null
        var inputControlsView: InputControlsView? = null
        var inputControlsManager: InputControlsManager? = null
        var touchpadView: TouchpadView? = null
        var imeInputReceiver: app.gamenative.externaldisplay.IMEInputReceiver? = null
        var radialMenuCoordinator: RadialMenuCoordinator? = null

        @JvmStatic
        @Volatile
        var keepAlive: Boolean = false

        var isOverlayPaused by mutableStateOf(false)
        @Volatile
        var isActivityInForeground: Boolean = true
        // True while the booting splash covers the game screen (and its Resume overlay).
        @Volatile
        var isBootingSplashShowing: Boolean = false

        // Active runtime suspend policy for the current in-game session.
        var activeSuspendPolicy: String = Container.SUSPEND_POLICY_MANUAL
            private set
        private var hasInitializedSuspendPolicyState: Boolean = false

        fun setActiveSuspendPolicy(policy: String) {
            activeSuspendPolicy = Container.normalizeSuspendPolicy(policy)
            hasInitializedSuspendPolicyState = true
        }

        /**
         * full environment teardown — shared by XServerScreen.exit() and
         * MainActivity.onDestroy fallback so both paths clean up identically
         */
        fun shutdownEnvironment() {
            val env = xEnvironment
            Timber.i("shutdownEnvironment: env=%s", env != null)

            // per-step catch so one failing teardown doesn't prevent the rest from running
            runCatching { touchpadView?.releasePointerCapture() }
                .onFailure { Timber.e(it, "shutdownEnvironment: releasePointerCapture") }
            runCatching { radialMenuCoordinator?.detach() }
                .onFailure { Timber.e(it, "shutdownEnvironment: radialMenuCoordinator.detach") }
            runCatching { env?.stopEnvironmentComponents() }
                .onFailure { Timber.e(it, "shutdownEnvironment: stopEnvironmentComponents") }


            xEnvironment = null
            inputControlsView = null
            inputControlsManager = null
            touchpadView = null
            radialMenuCoordinator = null
            keepAlive = false
            clearActiveSuspendState()
            // the game-running foreground service ends with the game (every exit route comes through here)
            runCatching { GameSessionService.stop(instance) }
                .onFailure { Timber.e(it, "shutdownEnvironment: GameSessionService.stop") }
        }

        fun clearActiveSuspendState() {
            activeSuspendPolicy = Container.SUSPEND_POLICY_MANUAL
            isOverlayPaused = false
            hasInitializedSuspendPolicyState = false
        }

        fun hasValidSuspendPolicyState(): Boolean = hasInitializedSuspendPolicyState

        fun isNeverSuspendMode(): Boolean = activeSuspendPolicy.equals(Container.SUSPEND_POLICY_NEVER, ignoreCase = true)

        fun isManualSuspendMode(): Boolean = activeSuspendPolicy.equals(Container.SUSPEND_POLICY_MANUAL, ignoreCase = true)

        fun getDefaultScreenSize(): String {
            cachedDefaultScreenSize?.let { return it }

            return try {
                val displayManager = instance.getSystemService(DISPLAY_SERVICE) as? DisplayManager
                val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
                if (display != null) {
                    val width : Int
                    val height : Int

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val mode = display.mode
                        width = mode.physicalWidth
                        height = mode.physicalHeight
                    } else {
                        // API < 30 - Use deprecated Display API
                        val displayMetrics = DisplayMetrics()
                        @Suppress("DEPRECATION")
                        display.getRealMetrics(displayMetrics)
                        width = displayMetrics.widthPixels
                        height = displayMetrics.heightPixels
                    }

                    // The rule (landscape ratio): PanelFit.defaultFor - 4:3 under 1.5, 16:10 under 1.7, else 16:9; issue 717: a
                    // near-square panel (a Fold, unfolded: 2160x1856) 16:9, letterboxed, not a forced 4:3
                    val result = app.gamenative.ui.screen.wow.PanelFit.defaultFor(width, height) ?: Container.DEFAULT_SCREEN_SIZE_16_9
                    cachedDefaultScreenSize = result
                    forgetOnDisplayChange(displayManager)
                    result
                } else {
                    val fallback = Container.DEFAULT_SCREEN_SIZE_16_9  // Fallback to default
                    cachedDefaultScreenSize = fallback
                    fallback
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to get device screen size")
                val fallback = Container.DEFAULT_SCREEN_SIZE_16_9  // Fallback to default
                cachedDefaultScreenSize = fallback
                fallback
            }
        }

        @Volatile private var defaultSizeWatch = false

        /**
         * Issue 717: the default was read ONCE a process, so a Fold started folded (the tall cover screen) kept that shape's size after
         * unfolding. Display 0 changing forgets it, and the next ask reads the panel again (the same answer on a device whose display 0
         * never changes shape: the Thor, the Duo). Registered once a process, on the main thread's looper.
         */
        private fun forgetOnDisplayChange(dm: DisplayManager) {
            if (defaultSizeWatch) return
            defaultSizeWatch = true
            runCatching {
                dm.registerDisplayListener(object : DisplayManager.DisplayListener {
                    override fun onDisplayAdded(displayId: Int) {}
                    override fun onDisplayRemoved(displayId: Int) {}
                    override fun onDisplayChanged(displayId: Int) {
                        if (displayId == Display.DEFAULT_DISPLAY) cachedDefaultScreenSize = null
                    }
                }, android.os.Handler(android.os.Looper.getMainLooper()))
            }.onFailure { Timber.w(it, "default screen size: no display listener") }
        }
    }

}
