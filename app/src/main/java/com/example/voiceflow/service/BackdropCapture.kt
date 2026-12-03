package com.example.voiceflow.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import com.example.voiceflow.ui.overlay.Backdrop
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pictures of what is behind the sphere, for its lens, only while the sphere is on screen. They stay
 * in memory, are never saved or sent, and are dropped when the sphere is gone. Windows protected by
 * their app (passwords, banking) are refused by Android and simply stay unrefracted.
 *
 * - Android 14+: each window below is captured by itself, so the overlay is never in the picture.
 * - Android 11-13: only the whole screen can be captured, overlay included; the part under the
 *   overlay is kept from before.
 * - Older, or no accessibility service: nothing; the sphere is plain translucent glass.
 */
internal class BackdropCapture(
    private val target: Backdrop,
    private val ownPackage: String,
    /** Screen area the overlay draws in now. */
    private val overlayArea: () -> Rect?,
) {
    private var previous: Bitmap? = null

    @Volatile
    private var lastError = 0

    suspend fun run() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            while (true) {
                val service = TextInjectionAccessibilityService.instance
                if (service != null) {
                    try {
                        val layers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) windows(service) else screen(service)
                        if (layers != null) target.layers = layers
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: RuntimeException) {
                        // E.g. the screenshot capability was not granted.
                        Log.w(TAG, "Backdrop capture failed", e)
                    }
                }
                delay(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) INTERVAL_MS else SCREEN_INTERVAL_MS)
            }
        } finally {
            previous = null
        }
    }

    fun clear() {
        target.layers = emptyList()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun windows(service: AccessibilityService): List<Backdrop.Layer>? = withContext(Dispatchers.Default) {
        val display = service.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val layers = ArrayList<Backdrop.Layer>()
        for (window in service.windows.sortedBy { it.layer }) {
            val bounds = Rect().also(window::getBoundsInScreen)
            val root = window.root
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION && (root == null || root.packageName == ownPackage)) continue // the overlay
            root?.getBoundsInScreen(bounds) // the whole window, not only its touchable part
            val bitmap = shot { service.takeScreenshotOfWindow(window.id, Dispatchers.Default.asExecutor(), it) }
            // A covered window must not show through where the one above it could not be captured.
            if (bitmap == null) {
                // Anything but a protected window is a hiccup: keep the frame before.
                if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION && lastError != AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) return@withContext null
                if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION) layers.clear()
                continue
            }
            val full = bitmap.width >= display.width() && bitmap.height >= display.height()
            if (full) bounds.set(0, 0, bitmap.width, bitmap.height)
            layers += Backdrop.Layer(bitmap, bounds, clamp = full)
        }
        layers
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun screen(service: AccessibilityService): List<Backdrop.Layer>? = withContext(Dispatchers.Default) {
        val before = overlayArea()
        val shot = shot { service.takeScreenshot(Display.DEFAULT_DISPLAY, Dispatchers.Default.asExecutor(), it) } ?: return@withContext null
        val picture = shot.copy(Bitmap.Config.ARGB_8888, true) ?: return@withContext null
        // The overlay may have moved while the picture was taken.
        val area = listOfNotNull(before, overlayArea()).reduceOrNull { a, b -> Rect(a).apply { union(b) } }?.let(::Rect)
        if (area != null && area.intersect(0, 0, picture.width, picture.height)) {
            val old = previous?.takeIf { it.width == picture.width && it.height == picture.height }
            val canvas = Canvas(picture)
            if (old != null) {
                canvas.drawBitmap(old, area, area, null)
            } else {
                // Nothing from before: fill in with what is just above (or below) the overlay.
                val strip = Rect(area).apply { offset(0, if (area.top >= area.height()) -area.height() else area.height()) }
                canvas.drawBitmap(shot.copy(Bitmap.Config.ARGB_8888, false), strip, area, null)
            }
        }
        previous = picture
        listOf(Backdrop.Layer(picture, Rect(0, 0, picture.width, picture.height), clamp = true))
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun shot(request: (AccessibilityService.TakeScreenshotCallback) -> Unit): Bitmap? = withTimeoutOrNull(TIMEOUT_MS) {
        lastError = 0
        suspendCancellableCoroutine { waiting ->
            request(object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    val buffer = screenshot.hardwareBuffer
                    val bitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                    buffer.close()
                    if (waiting.isActive) waiting.resume(bitmap)
                }

                override fun onFailure(errorCode: Int) {
                    lastError = errorCode
                    Log.d(TAG, "No picture: error $errorCode")
                    if (waiting.isActive) waiting.resume(null)
                }
            })
        }
    }

    private companion object {
        const val TAG = "BackdropCapture"

        /** Android allows about three pictures of a window per second. */
        const val INTERVAL_MS = 400L
        const val SCREEN_INTERVAL_MS = 1_000L
        const val TIMEOUT_MS = 1_000L
    }
}
