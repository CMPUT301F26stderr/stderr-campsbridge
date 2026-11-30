// Debug builds made for a demo role (-PdemoRole) only: lets the Final demo's harness read and drive the app
// directly, instead of through uiautomator and adb input. Other builds never start it.

package io.github.CMPUT301F26stderr.campsbridge.demo

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.CMPUT301F26stderr.campsbridge.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.lang.ref.WeakReference
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * The harness's agent inside a demo-role debug build. It connects out to the harness on the emulator's host
 * (10.0.2.2), pushes the screen's elements whenever they change, and carries out the harness's commands:
 * touches injected into the app's own windows, typing into the focused field, and deep links.
 *
 * Every screen read and action happens on the main thread, where Compose keeps its semantics; the socket is
 * written from one background thread, so the main thread never waits on the network.
 */
object DemoAgent {
    private const val TAG = "DemoAgent"

    /** The emulator's address for its host machine, where the harness listens (127.0.0.1 there). */
    private const val HOST = "10.0.2.2"

    /** The port the harness listens on for agents. */
    private const val PORT = 8095

    /** How often the main thread looks for a changed screen, in milliseconds. */
    private const val WATCH_MS = 60L

    private val main = Handler(Looper.getMainLooper())
    private val sender = Executors.newSingleThreadExecutor()

    /**
     * Says "alive" whenever the app has been quiet for a second, from a background thread: the harness treats a
     * silent link as gone (a connection can outlive the app through the emulator's network), and a busy main
     * thread mustn't look like a dead app.
     */
    private val heartbeat =
        Executors.newSingleThreadScheduledExecutor().apply {
            scheduleWithFixedDelay({
                if (writer != null &&
                    SystemClock.uptimeMillis() - lastSent >= 1000
                ) {
                    send(JSONObject().put("type", "alive"))
                }
            }, 1, 1, java.util.concurrent.TimeUnit.SECONDS)
        }
    private val roots = mutableListOf<WeakReference<ViewRootForTest>>()
    private var resumed: WeakReference<Activity>? = null
    private var app: Application? = null
    private var role = ""

    @Volatile private var writer: BufferedWriter? = null

    private var lastScreen = ""
    private var seq = 0

    /** When the last message went to the harness (uptime ms); a quiet second gets a heartbeat. */
    @Volatile private var lastSent = 0L

    /** When a window the harness can tap last drew a frame (uptime ms): animations keep this recent. */
    private var lastDraw = 0L

    /**
     * Starts the agent once per process: remembers every Compose window as it's created, follows which
     * activity is in front, and keeps a connection to the harness open.
     * @param application The app, from the agent's starter provider.
     */
    fun start(application: Application) {
        role = BuildConfig.DEMO_EMAIL.substringAfter("demo-", "").substringBefore("@")
        if (role.isEmpty() || app != null) return
        app = application
        val previous = ViewRootForTest.onViewCreatedCallback
        ViewRootForTest.onViewCreatedCallback = { root ->
            previous?.invoke(root)
            roots.removeAll { it.get() == null }
            roots += WeakReference(root)
            root.view.viewTreeObserver.addOnDrawListener {
                if (touchable(root.view)) lastDraw = SystemClock.uptimeMillis()
            }
        }
        application.registerActivityLifecycleCallbacks(Foreground)
        Thread(::connectLoop, "demo-agent").apply { isDaemon = true }.start()
        main.post(::watch)
    }

    /** Tracks the activity in front, so the harness knows when the launcher or another app is showing. */
    private object Foreground : Application.ActivityLifecycleCallbacks {
        /**
         * Marks the activity as the one in front.
         * @param activity The resumed activity.
         */
        override fun onActivityResumed(activity: Activity) {
            resumed = WeakReference(activity)
        }

        /**
         * Clears the front activity when it leaves.
         * @param activity The paused activity.
         */
        override fun onActivityPaused(activity: Activity) {
            if (resumed?.get() === activity) resumed = null
        }

        /**
         * Not needed by the agent.
         * @param activity The created activity.
         * @param savedInstanceState Its saved state.
         */
        override fun onActivityCreated(
            activity: Activity,
            savedInstanceState: Bundle?,
        ) =
            Unit

        /**
         * Not needed by the agent.
         * @param activity The started activity.
         */
        override fun onActivityStarted(activity: Activity) =
            Unit

        /**
         * Not needed by the agent.
         * @param activity The stopped activity.
         */
        override fun onActivityStopped(activity: Activity) =
            Unit

        /**
         * Not needed by the agent.
         * @param activity The activity.
         * @param outState Its state to save.
         */
        override fun onActivitySaveInstanceState(
            activity: Activity,
            outState: Bundle,
        ) =
            Unit

        /**
         * Not needed by the agent.
         * @param activity The destroyed activity.
         */
        override fun onActivityDestroyed(activity: Activity) =
            Unit
    }

    /** Connects to the harness, reads its commands until the connection drops, then tries again a second later. */
    private fun connectLoop() {
        while (true) {
            try {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(HOST, PORT), 2000)
                    val out = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                    writer = out
                    lastScreen = "" // the new connection gets the current screen straight away
                    send(JSONObject().put("type", "hello").put("role", role).put("pid", android.os.Process.myPid()))
                    val input = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                    while (true) {
                        val line = input.readLine() ?: break
                        val command = JSONObject(line)
                        main.post { run(command) }
                    }
                }
            } catch (failure: Exception) {
                Log.d(TAG, "Harness connection: ${failure.message}")
            }
            writer = null
            SystemClock.sleep(1000)
        }
    }

    /**
     * Queues one message for the harness, written on the sender thread.
     * @param message A JSON object; sent as one line.
     */
    private fun send(message: JSONObject) {
        val line = message.toString()
        lastSent = SystemClock.uptimeMillis()
        sender.execute {
            val out = writer ?: return@execute
            try {
                out.write(line)
                out.write("\n")
                out.flush()
            } catch (failure: Exception) {
                Log.d(TAG, "Send failed: ${failure.message}")
            }
        }
    }

    /** Pushes the screen when it has changed since the last push, then looks again shortly. */
    private fun watch() {
        try {
            if (writer != null) {
                val screen = screen()
                val text = screen.toString()
                if (text != lastScreen) {
                    lastScreen = text
                    seq += 1
                    send(JSONObject().put("type", "screen").put("seq", seq).put("screen", screen))
                }
            }
        } catch (failure: Exception) {
            Log.w(TAG, "Screen read failed", failure)
        }
        main.postDelayed(::watch, WATCH_MS)
    }

    /**
     * The app's Compose windows that are showing, oldest first; a dialog hides the windows beneath it. Windows
     * that ignore touches (decorations such as the lottery-win embers) are left out: they hold nothing to read
     * or tap, and a touch must reach the screen beneath them.
     */
    private fun showing(): List<ViewRootForTest> {
        roots.removeAll { it.get() == null }
        val live =
            roots.mapNotNull { it.get() }.filter {
                it.view.isAttachedToWindow && it.view.isShown &&
                    touchable(it.view)
            }
        val dialog =
            live.indexOfLast {
                (it.view.rootView.layoutParams as? WindowManager.LayoutParams)?.type ==
                    WindowManager.LayoutParams.TYPE_APPLICATION
            }
        return if (dialog >= 0) live.drop(dialog) else live
    }

    /**
     * Whether a window takes touches (decorations such as the lottery-win embers don't).
     * @param view Any view in the window.
     */
    private fun touchable(view: View): Boolean {
        val flags = (view.rootView.layoutParams as? WindowManager.LayoutParams)?.flags ?: 0
        return flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE == 0
    }

    /**
     * Where a window's top-left corner is on the screen, in pixels.
     * @param view Any view in the window.
     */
    private fun origin(view: View): IntArray =
        IntArray(2).also { view.rootView.getLocationOnScreen(it) }

    /**
     * The screen as the harness reads it: whether the app is in front, whether the keyboard is showing, and its
     * visible elements, each as
     * [text, description, test tag, left, top, right, bottom, checked, flags]. Flags: c clickable,
     * e editable, s scrollable, f focused, d disabled.
     */
    private fun screen(): JSONObject {
        val front = resumed?.get()
        val nodes = JSONArray()
        if (front != null) {
            for (root in showing()) {
                val (left, top) = origin(root.view).let { it[0] to it[1] }
                for (node in root.semanticsOwner.getAllSemanticsNodes(true)) {
                    describe(node, left, top)?.let(nodes::put)
                }
                classicViews(root.view, nodes)
            }
        }
        val keyboard =
            front?.window?.decorView?.let {
                ViewCompat
                    .getRootWindowInsets(
                        it,
                    )?.isVisible(WindowInsetsCompat.Type.ime())
            } ==
                true
        return JSONObject()
            .put("foreground", front != null)
            .put("activity", front?.javaClass?.simpleName ?: "")
            .put("keyboard", keyboard)
            .put("nodes", nodes)
    }

    /**
     * One element for the harness, or null when it has nothing to match or act on.
     * @param node A merged semantics node.
     * @param left The window's left edge on screen.
     * @param top The window's top edge on screen.
     */
    private fun describe(
        node: SemanticsNode,
        left: Int,
        top: Int,
    ): JSONArray? {
        val config = node.config
        if (config.getOrNull(SemanticsProperties.HideFromAccessibility) != null) return null
        // A list prepares its next items before they scroll into view; until they're placed they report the
        // list's corner as their position, a phantom on top of what's really there.
        if (!node.layoutInfo.isPlaced || !node.layoutInfo.isAttached) return null
        val bounds = node.boundsInWindow
        if (bounds.width <= 0f || bounds.height <= 0f) return null
        val text =
            listOfNotNull(
                config.getOrNull(SemanticsProperties.EditableText)?.text,
                config.getOrNull(SemanticsProperties.Text)?.joinToString("\n") { it.text },
            ).filter { it.isNotEmpty() }.joinToString("\n")
        val description = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("\n").orEmpty()
        val tag = config.getOrNull(SemanticsProperties.TestTag).orEmpty()
        val flags =
            buildString {
                if (config.getOrNull(SemanticsActions.OnClick) != null) append('c')
                if (config.getOrNull(SemanticsActions.SetText) != null) append('e')
                if (config.getOrNull(SemanticsActions.ScrollBy) != null) append('s')
                if (config.getOrNull(SemanticsProperties.Focused) == true) append('f')
                if (config.getOrNull(SemanticsProperties.Disabled) != null) append('d')
            }
        if (text.isEmpty() && description.isEmpty() && tag.isEmpty() && flags.isEmpty()) return null
        val checked =
            config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On ||
                config.getOrNull(SemanticsProperties.Selected) == true
        return JSONArray()
            .put(text)
            .put(description)
            .put(tag)
            .put(left + bounds.left.roundToInt())
            .put(top + bounds.top.roundToInt())
            .put(left + bounds.right.roundToInt())
            .put(top + bounds.bottom.roundToInt())
            .put(checked)
            .put(flags)
    }

    /**
     * Adds the labelled classic Android views inside a Compose window, such as the map: Compose semantics
     * doesn't include views embedded with AndroidView. Compose's own content isn't made of views, so nothing
     * is reported twice.
     * @param view Where to start looking.
     * @param nodes Where to add them, in the same shape as [describe].
     */
    private fun classicViews(
        view: View,
        nodes: JSONArray,
    ) {
        if (!view.isShown) return
        val label = view.contentDescription?.toString().orEmpty()
        val text = (view as? android.widget.TextView)?.text?.toString().orEmpty()
        if (label.isNotEmpty() || text.isNotEmpty()) {
            val at = IntArray(2).also(view::getLocationOnScreen)
            nodes.put(
                JSONArray()
                    .put(text)
                    .put(label)
                    .put("")
                    .put(at[0])
                    .put(at[1])
                    .put(at[0] + view.width)
                    .put(at[1] + view.height)
                    .put(false)
                    .put(if (view.isClickable) "c" else ""),
            )
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) classicViews(view.getChildAt(i), nodes)
        }
    }

    /**
     * Carries out one command from the harness and answers it: {id, op, ...}.
     * @param command The command; ops: touch, type, erase, link, relaunch, back, hideKeyboard, idle, ping.
     */
    private fun run(command: JSONObject) {
        val id = command.optInt("id")
        val reply = { error: String? ->
            send(
                JSONObject().put("type", "reply").put("id", id).put("ok", error == null).apply {
                    if (error != null) put("error", error)
                },
            )
        }
        try {
            when (val op = command.getString("op")) {
                "touch" -> {
                    touch(command.getJSONArray("path"), command.optString("expect")) { reply(it) }
                }

                "type" -> {
                    type(command.getString("text"), command.optLong("ms", 30)) { reply(it) }
                }

                "erase" -> {
                    reply(edit { it.dropLast(command.optInt("count", 50)) })
                }

                "link" -> {
                    reply(open(command.getString("url"), fresh = false))
                }

                "relaunch" -> {
                    reply(open(command.getString("url"), fresh = true))
                }

                "back" -> {
                    val front = resumed?.get() as? ComponentActivity
                    front?.onBackPressedDispatcher?.onBackPressed()
                    reply(if (front == null) "The app isn't in front" else null)
                }

                "hideKeyboard" -> {
                    val front = resumed?.get()
                    val imm = app?.getSystemService(InputMethodManager::class.java)
                    front?.window?.decorView?.let { imm?.hideSoftInputFromWindow(it.windowToken, 0) }
                    reply(if (front == null) "The app isn't in front" else null)
                }

                "idle" -> {
                    idle(command.optLong("quiet", 150), command.optLong("limit", 1500)) { reply(null) }
                }

                "ping" -> {
                    reply(null)
                }

                else -> {
                    reply("Unknown op $op")
                }
            }
        } catch (failure: Exception) {
            reply("${failure.javaClass.simpleName}: ${failure.message}")
        }
    }

    /**
     * Plays one finger's path into the app's window under its first point, as a real touch arrives: down, then
     * moves batched per display frame (several samples in one event, as Android delivers them), then up, each
     * sample with its own time, pressure and contact size. Presses ripple and lists fling as usual.
     * @param path Points [x, y, ms] or [x, y, ms, pressure, size], screen pixels and milliseconds from the start.
     * @param expect If not empty, the text or description of the element the touch is meant for: checked under
     *   the first point at the moment the finger goes down, so a page that changed since the harness looked
     *   (a list that moved) gets no touch at all.
     * @param done Called with null when the finger has lifted, or with what went wrong ("moved" when the
     *   expected element wasn't there).
     */
    private fun touch(
        path: JSONArray,
        expect: String,
        done: (String?) -> Unit,
    ) {
        if (path.length() < 2) return done("A touch needs at least two points")
        val x0 = path.getJSONArray(0).getDouble(0).toFloat()
        val y0 = path.getJSONArray(0).getDouble(1).toFloat()
        val target =
            showing().lastOrNull { root ->
                val (left, top) = origin(root.view).let { it[0] to it[1] }
                val window = root.view.rootView
                x0 >= left && y0 >= top && x0 < left + window.width && y0 < top + window.height
            } ?: return done("No app window under the touch")
        val window = target.view.rootView
        val (left, top) = origin(window).let { it[0] to it[1] }
        if (expect.isNotEmpty() && expect !in labelsAt(x0, y0)) return done("moved")
        val downAt = SystemClock.uptimeMillis()
        val finger =
            arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                },
            )

        /** One sample as pointer coordinates in the window, with its pressure and contact size. */
        fun coords(point: JSONArray) =
            MotionEvent.PointerCoords().apply {
                x = point.getDouble(0).toFloat() - left
                y = point.getDouble(1).toFloat() - top
                pressure = point.optDouble(3, 0.5).toFloat()
                size = point.optDouble(4, 0.25).toFloat()
                touchMajor = size * 160f
                touchMinor = size * 130f
            }

        /** Dispatches samples first..last as one event (the rest batched in as history) and recycles it. */
        fun deliver(
            action: Int,
            first: Int,
            last: Int,
        ) {
            val head = path.getJSONArray(first)
            val event =
                MotionEvent.obtain(
                    downAt,
                    downAt + head.getLong(2),
                    action,
                    1,
                    finger,
                    arrayOf(coords(head)),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    InputDevice.SOURCE_TOUCHSCREEN,
                    0,
                )
            for (i in first + 1..last) {
                val point = path.getJSONArray(i)
                event.addBatch(downAt + point.getLong(2), arrayOf(coords(point)), 0)
            }
            window.dispatchTouchEvent(event)
            event.recycle()
        }

        val lastIndex = path.length() - 1
        deliver(MotionEvent.ACTION_DOWN, 0, 0)
        var next = 1

        /** Each frame, delivers the samples that are due: moves batched together, then finally the lift. */
        fun frame() {
            val now = SystemClock.uptimeMillis() - downAt
            var due = next
            while (due < lastIndex && path.getJSONArray(due).getLong(2) <= now) due++
            if (due > next) {
                deliver(MotionEvent.ACTION_MOVE, next, due - 1)
                next = due
            }
            if (next >= lastIndex && path.getJSONArray(lastIndex).getLong(2) <= now) {
                deliver(MotionEvent.ACTION_UP, lastIndex, lastIndex)
                done(null)
            } else {
                main.postDelayed(::frame, 16)
            }
        }
        main.postDelayed(::frame, 16)
    }

    /**
     * Waits until the app's windows have drawn nothing for `quiet` milliseconds: page transitions and other
     * animations have finished, so what's on screen is where it will stay. Gives up after `limit` (a spinner
     * or a blinking cursor can keep drawing).
     * @param quiet Milliseconds without a frame.
     * @param limit Longest wait in milliseconds.
     * @param done Called when idle or out of time.
     */
    private fun idle(
        quiet: Long,
        limit: Long,
        done: () -> Unit,
    ) {
        val until = SystemClock.uptimeMillis() + limit

        /** Finishes once quiet (or out of time), otherwise looks again next frame. */
        fun check() {
            val now = SystemClock.uptimeMillis()
            if (now - lastDraw >= quiet || now >= until) done() else main.postDelayed(::check, 16)
        }
        check()
    }

    /**
     * The texts and descriptions of the elements under a point, as [describe] reports them.
     * @param x Screen x in pixels.
     * @param y Screen y in pixels.
     */
    private fun labelsAt(
        x: Float,
        y: Float,
    ): Set<String> {
        val labels = mutableSetOf<String>()
        for (root in showing()) {
            val (left, top) = origin(root.view).let { it[0] to it[1] }
            for (node in root.semanticsOwner.getAllSemanticsNodes(true)) {
                val item = describe(node, left, top) ?: continue
                if (x >= item.getInt(3) && x <= item.getInt(5) && y >= item.getInt(4) && y <= item.getInt(6)) {
                    labels += item.getString(0)
                    labels += item.getString(1)
                }
            }
        }
        return labels
    }

    /** The focused text field in the showing windows, or null. */
    private fun focusedField(): SemanticsNode? =
        showing().asReversed().firstNotNullOfOrNull { root ->
            root.semanticsOwner.getAllSemanticsNodes(true).lastOrNull {
                it.config.getOrNull(SemanticsProperties.Focused) == true &&
                    it.config.getOrNull(SemanticsActions.SetText) != null
            }
        }

    /**
     * Replaces the focused field's text through its semantics, as an input method would.
     * @param change Turns the current text into the new text.
     * @return Null when done, or why it couldn't.
     */
    private fun edit(change: (String) -> String): String? {
        val field = focusedField() ?: return "No focused text field"
        val current =
            field.config
                .getOrNull(SemanticsProperties.EditableText)
                ?.text
                .orEmpty()
        val action = field.config[SemanticsActions.SetText].action ?: return "The field can't be edited"
        return if (action(AnnotatedString(change(current)))) null else "The field refused the text"
    }

    /**
     * Inserts text at the focused field's cursor, as a keyboard does. Unlike replacing the whole text, this works
     * for fields that format what they show (a date field displays "12/11/2026" but holds "12112026").
     * @param text What to insert.
     * @return Null when done, or why it couldn't.
     */
    private fun insert(text: String): String? {
        val field = focusedField() ?: return "No focused text field"
        val insertAction = field.config.getOrNull(SemanticsActions.InsertTextAtCursor)?.action
        if (insertAction != null) {
            return if (insertAction(AnnotatedString(text))) null else "The field refused the text"
        }
        return edit { it + text }
    }

    /**
     * Types into the focused field a character at a time, so the audience sees it being typed.
     * @param text What to type.
     * @param ms Milliseconds between characters.
     * @param done Called with null when typed, or with what went wrong.
     */
    private fun type(
        text: String,
        ms: Long,
        done: (String?) -> Unit,
    ) {
        if (text.isEmpty()) return done(null)
        insert(text[0].toString())?.let { return done(it) }
        if (text.length == 1) done(null) else main.postDelayed({ type(text.substring(1), ms, done) }, ms)
    }

    /**
     * Opens one of the app's deep links, e.g. a demo route.
     * @param url The link.
     * @param fresh Start a fresh task, so Back doesn't return to earlier screens.
     * @return Null when started, or why it couldn't.
     */
    private fun open(
        url: String,
        fresh: Boolean,
    ): String? {
        val context = app ?: return "Not started"
        val intent =
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .setPackage(context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or (if (fresh) Intent.FLAG_ACTIVITY_CLEAR_TASK else 0))
        context.startActivity(intent)
        return null
    }
}
