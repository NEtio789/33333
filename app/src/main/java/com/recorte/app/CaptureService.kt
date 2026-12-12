package com.recorte.app

import android.accessibilityservice.AccessibilityService
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class CaptureService : AccessibilityService() {

    private var overlay: SelectionView? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        removeOverlay()
        return super.onUnbind(intent)
    }

    /** Espera un momento para que se cierre el panel o la app que lo lanzó, y captura. */
    fun startCapture() {
        removeOverlay()
        handler.postDelayed({ takeShot() }, 450)
    }

    private fun takeShot() {
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                val bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                hw?.recycle()
                result.hardwareBuffer.close()
                if (bmp == null) {
                    toast("No se pudo leer la captura")
                    return
                }
                showOverlay(bmp)
            }

            override fun onFailure(errorCode: Int) {
                toast("Error al capturar ($errorCode)")
            }
        })
    }

    private fun showOverlay(bmp: Bitmap) {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = SelectionView(
            this, bmp,
            onSave = { rect ->
                save(bmp, rect)
                removeOverlay()
            },
            onCancel = { removeOverlay() }
        )
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        wm.addView(view, lp)
        overlay = view
    }

    private fun removeOverlay() {
        overlay?.let {
            try {
                (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)
            } catch (_: Exception) {
            }
        }
        overlay = null
    }

    private fun save(bmp: Bitmap, r: Rect) {
        try {
            val crop = Bitmap.createBitmap(bmp, r.left, r.top, r.width(), r.height())
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Recorte_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Recorte")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri == null) {
                toast("No se pudo guardar")
                return
            }
            contentResolver.openOutputStream(uri)?.use {
                crop.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            toast("Guardado en Pictures/Recorte")
        } catch (e: Exception) {
            toast("Error al guardar: ${e.message}")
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        @Volatile
        var instance: CaptureService? = null
    }
}
