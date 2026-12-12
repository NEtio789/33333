package com.recorte.app

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.net.Uri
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

    // Para no guardar dos veces la misma selección (p. ej. Copiar y luego Compartir)
    private var lastRect: Rect? = null
    private var lastUri: Uri? = null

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
        lastRect = null
        lastUri = null
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = SelectionView(
            this, bmp,
            onAction = { action, rect ->
                if (handle(action, bmp, rect)) removeOverlay()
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

    /** Devuelve true si la acción se completó y se puede cerrar la vista. */
    private fun handle(action: CaptureAction, bmp: Bitmap, r: Rect): Boolean {
        val uri = saveToGallery(bmp, r) ?: return false
        when (action) {
            CaptureAction.SAVE -> toast("Guardado en Pictures/Recorte")
            CaptureAction.COPY -> {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newUri(contentResolver, "Recorte", uri))
                toast("Copiado al portapapeles")
            }
            CaptureAction.SHARE -> {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(send, "Compartir captura")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(chooser)
            }
        }
        return true
    }

    private fun saveToGallery(bmp: Bitmap, r: Rect): Uri? {
        val cached = lastUri
        if (cached != null && lastRect == r) return cached
        return try {
            val crop = Bitmap.createBitmap(bmp, r.left, r.top, r.width(), r.height())
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Recorte_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Recorte")
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri == null) {
                toast("No se pudo guardar")
                null
            } else {
                contentResolver.openOutputStream(uri)?.use {
                    crop.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                lastRect = Rect(r)
                lastUri = uri
                uri
            }
        } catch (e: Exception) {
            toast("Error al guardar: ${e.message}")
            null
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
