package dev.finall.signaldigest.capture

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ScreenCapturePayload(
    val sourcePackage: String,
    val extracted: ExtractedScreenContent,
    val screenshotPath: String?,
)

/**
 * AccessibilityService providing dual-path capture (view-tree text + Accessibility takeScreenshot)
 * and a lightweight TYPE_ACCESSIBILITY_OVERLAY capsule for multi-frame capture (e.g., comments).
 */
class DigestAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var lastExternalPackage: String = ""
    private var overlayController: AppendOverlayController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connectedFlow.value = true
        overlayController = AppendOverlayController(this, mainHandler)
        Log.i(TAG, "DigestAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && !IGNORED_PACKAGES.contains(pkg)) {
            lastExternalPackage = pkg
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        overlayController?.hide()
        overlayController = null
        if (instance === this) {
            instance = null
        }
        _connectedFlow.value = false
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    fun showAppendCapsule(
        captureId: String,
        frameCount: Int,
        onAppendClick: () -> Unit,
        onFinishTimeout: () -> Unit,
    ) {
        mainHandler.post {
            overlayController?.show(
                captureId = captureId,
                frameCount = frameCount,
                onAppendClick = onAppendClick,
                onFinish = onFinishTimeout,
            )
        }
    }

    fun hideAppendCapsule() {
        mainHandler.post {
            overlayController?.hide()
        }
    }

    fun captureCurrentScreen(
        outputFile: File,
        onComplete: (ScreenCapturePayload) -> Unit,
    ) {
        mainHandler.post {
            val (pkg, snapshots) = collectActiveScreenSnapshots()
            val screenWidth = resources.displayMetrics.widthPixels
            val extracted = ViewTreeExtractor.extract(snapshots, screenWidth = screenWidth)

            runCatching {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    ioExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            var savedPath: String? = null
                            val buffer = screenshot.hardwareBuffer
                            try {
                                val hwBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                if (hwBitmap != null) {
                                    try {
                                        val soft = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                        if (soft != null) {
                                            try {
                                                savedPath = writeResizedJpeg(soft, outputFile)
                                            } finally {
                                                soft.recycle()
                                            }
                                        }
                                    } finally {
                                        hwBitmap.recycle()
                                    }
                                }
                            } catch (t: Throwable) {
                                Log.w(TAG, "Failed saving screenshot bitmap", t)
                            } finally {
                                buffer.close()
                            }
                            mainHandler.post {
                                onComplete(
                                    ScreenCapturePayload(
                                        sourcePackage = pkg,
                                        extracted = extracted,
                                        screenshotPath = savedPath,
                                    ),
                                )
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            Log.w(TAG, "takeScreenshot failed with code=$errorCode, falling back to view-tree")
                            mainHandler.post {
                                onComplete(
                                    ScreenCapturePayload(
                                        sourcePackage = pkg,
                                        extracted = extracted,
                                        screenshotPath = null,
                                    ),
                                )
                            }
                        }
                    },
                )
            }.onFailure { err ->
                Log.w(TAG, "takeScreenshot threw exception", err)
                onComplete(
                    ScreenCapturePayload(
                        sourcePackage = pkg,
                        extracted = extracted,
                        screenshotPath = null,
                    ),
                )
            }
        }
    }

    private fun collectActiveScreenSnapshots(): Pair<String, List<NodeSnapshot>> {
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        val activeRoot = rootInActiveWindow
        if (activeRoot != null) {
            val activePkg = activeRoot.packageName?.toString().orEmpty()
            if (activePkg.isNotBlank() && !IGNORED_PACKAGES.contains(activePkg)) {
                candidates.add(activeRoot)
            }
        }

        if (candidates.isEmpty()) {
            val appWindows = windows.orEmpty()
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.layer }
            for (win in appWindows) {
                val root = win.root ?: continue
                val pkg = root.packageName?.toString().orEmpty()
                if (pkg.isNotBlank() && !IGNORED_PACKAGES.contains(pkg)) {
                    candidates.add(root)
                    break
                }
            }
        }

        val targetRoot = candidates.firstOrNull()
        val pkg = targetRoot?.packageName?.toString()?.takeIf { it.isNotBlank() }
            ?: lastExternalPackage.ifBlank { "unknown" }

        val snapshots = mutableListOf<NodeSnapshot>()
        if (targetRoot != null) {
            traverseNode(targetRoot, snapshots, depth = 0, inScrollableContainer = false)
        }
        return pkg to snapshots
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo,
        out: MutableList<NodeSnapshot>,
        depth: Int,
        inScrollableContainer: Boolean,
    ) {
        if (depth > MAX_TRAVERSE_DEPTH || out.size >= MAX_TRAVERSE_NODES) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val className = node.className?.toString()
        val nextInScrollable = inScrollableContainer || isVerticalContentContainer(node, className)
        val text = node.text?.toString()
        val desc = node.contentDescription?.toString()
        if (!text.isNullOrBlank() || !desc.isNullOrBlank()) {
            out.add(
                NodeSnapshot(
                    text = text,
                    contentDescription = desc,
                    className = className,
                    top = rect.top,
                    left = rect.left,
                    right = rect.right,
                    bottom = rect.bottom,
                    visibleToUser = node.isVisibleToUser,
                    isClickable = node.isClickable,
                    inScrollableContainer = nextInScrollable,
                    viewIdResourceName = node.viewIdResourceName,
                ),
            )
        }
        val childCount = node.childCount
        for (i in 0 until childCount) {
            val child = node.getChild(i) ?: continue
            traverseNode(child, out, depth + 1, nextInScrollable)
            if (out.size >= MAX_TRAVERSE_NODES) break
        }
    }

    private fun isVerticalContentContainer(node: AccessibilityNodeInfo, className: String?): Boolean {
        val cls = className.orEmpty()
        if (cls.contains("ViewPager", ignoreCase = true) ||
            cls.contains("HorizontalScrollView", ignoreCase = true) ||
            cls.contains("TabLayout", ignoreCase = true)
        ) {
            return false
        }
        if (cls.contains("WebView", ignoreCase = true) ||
            cls.contains("ScrollView", ignoreCase = true) ||
            cls.contains("RecyclerView", ignoreCase = true) ||
            cls.contains("ListView", ignoreCase = true)
        ) {
            return true
        }
        return node.isScrollable
    }

    private fun writeResizedJpeg(source: Bitmap, outFile: File): String? {
        outFile.parentFile?.mkdirs()
        val maxWidth = 1080
        val target = if (source.width > maxWidth) {
            val ratio = maxWidth.toFloat() / source.width.toFloat()
            val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, maxWidth, targetH, true)
        } else {
            source
        }
        return try {
            FileOutputStream(outFile).use { fos ->
                target.compress(Bitmap.CompressFormat.JPEG, 82, fos)
            }
            outFile.absolutePath
        } finally {
            if (target !== source) {
                target.recycle()
            }
        }
    }

    companion object {
        private const val TAG = "DigestA11yService"
        private const val MAX_TRAVERSE_DEPTH = 64
        private const val MAX_TRAVERSE_NODES = 2500

        @Volatile
        var instance: DigestAccessibilityService? = null
            private set

        private val _connectedFlow = MutableStateFlow(false)
        val connectedFlow: StateFlow<Boolean> = _connectedFlow.asStateFlow()

        private val IGNORED_PACKAGES = setOf(
            "dev.finall.signaldigest",
            "dev.finall.signaldigest.trigger",
            "com.android.systemui",
            "com.miui.home",
            "com.android.launcher",
            "com.android.launcher3",
            "com.google.android.apps.nexuslauncher",
        )
    }
}

/**
 * Non-focusable floating capsule rendered via TYPE_ACCESSIBILITY_OVERLAY (no SYSTEM_ALERT_WINDOW needed).
 */
private class AppendOverlayController(
    private val service: AccessibilityService,
    private val mainHandler: Handler,
) {
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: View? = null
    private var appendButton: TextView? = null
    private var activeCaptureId: String? = null
    private var remainingSec = 4
    private var finishCallback: (() -> Unit)? = null

    private val ticker = object : Runnable {
        override fun run() {
            remainingSec -= 1
            if (remainingSec <= 0) {
                val cb = finishCallback
                hide()
                cb?.invoke()
            } else {
                appendButton?.text = "+ 补抓一屏 · ${remainingSec}s"
                mainHandler.postDelayed(this, 1000L)
            }
        }
    }

    fun show(
        captureId: String,
        frameCount: Int,
        onAppendClick: () -> Unit,
        onFinish: () -> Unit,
    ) {
        mainHandler.removeCallbacks(ticker)

        if (rootView != null && activeCaptureId == captureId) {
            finishCallback = onFinish
            remainingSec = 4
            appendButton?.text = "+ 补抓第${frameCount + 1}屏 · ${remainingSec}s"
            mainHandler.postDelayed(ticker, 1000L)
            return
        }
        hide()
        finishCallback = onFinish
        activeCaptureId = captureId
        remainingSec = 4

        val density = service.resources.displayMetrics.density
        val padH = (14 * density).toInt()
        val padV = (9 * density).toInt()
        val container = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 99 * density
                setColor(Color.parseColor("#EB141821"))
                setStroke((0.8f * density).toInt().coerceAtLeast(1), Color.parseColor("#38FFFFFF"))
            }
            elevation = 10 * density
        }

        val btn = TextView(service).apply {
            text = "+ 补抓一屏 · ${remainingSec}s"
            textSize = 13f
            setTextColor(Color.WHITE)
            setOnClickListener {
                mainHandler.removeCallbacks(ticker)
                hide()
                onAppendClick()
            }
        }
        appendButton = btn

        val closeBtn = TextView(service).apply {
            text = "   完成"
            textSize = 12.5f
            setTextColor(Color.parseColor("#7FB3FF"))
            setOnClickListener {
                val cb = finishCallback
                hide()
                cb?.invoke()
            }
        }

        container.addView(btn)
        container.addView(closeBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = (12 * density).toInt()
            y = (40 * density).toInt()
        }

        runCatching {
            wm.addView(container, params)
            rootView = container
            mainHandler.postDelayed(ticker, 1000L)
        }.onFailure {
            rootView = null
            appendButton = null
            onFinish()
        }
    }

    fun hide() {
        mainHandler.removeCallbacks(ticker)
        finishCallback = null
        activeCaptureId = null
        val view = rootView
        rootView = null
        appendButton = null
        if (view != null) {
            runCatching { wm.removeViewImmediate(view) }
        }
    }
}
