package com.recorte.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

class SelectionView(
    context: Context,
    private val shot: Bitmap,
    private val onSave: (Rect) -> Unit,
    private val onCancel: () -> Unit
) : View(context) {

    private val d = resources.displayMetrics.density

    private val dimPaint = Paint().apply { color = 0xAA000000.toInt() }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2 * d
    }
    private val savePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E88E5.toInt() }
    private val cancelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF616161.toInt() }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 16 * d
        textAlign = Paint.Align.CENTER
    }

    private val saveBtn = RectF()
    private val cancelBtn = RectF()
    private var sel: RectF? = null
    private var startX = 0f
    private var startY = 0f
    private var pressed: RectF? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val bw = 120 * d
        val bh = 48 * d
        val gap = 16 * d
        val top = h - 96 * d - bh
        cancelBtn.set(w / 2f - gap / 2 - bw, top, w / 2f - gap / 2, top + bh)
        saveBtn.set(w / 2f + gap / 2, top, w / 2f + gap / 2 + bw, top + bh)
    }

    override fun onDraw(c: Canvas) {
        val full = RectF(0f, 0f, width.toFloat(), height.toFloat())
        c.drawBitmap(shot, null, full, null)
        c.drawRect(full, dimPaint)

        sel?.let {
            c.save()
            c.clipRect(it)
            c.drawBitmap(shot, null, full, null)
            c.restore()
            c.drawRect(it, borderPaint)
        }

        if (sel == null) {
            c.drawText("Arrastra para seleccionar el área", width / 2f, 120 * d, textPaint)
        }

        c.drawRoundRect(cancelBtn, 12 * d, 12 * d, cancelPaint)
        c.drawRoundRect(saveBtn, 12 * d, 12 * d, savePaint)
        val ty = cancelBtn.centerY() - (textPaint.ascent() + textPaint.descent()) / 2
        c.drawText("Cancelar", cancelBtn.centerX(), ty, textPaint)
        c.drawText("Guardar", saveBtn.centerX(), ty, textPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x.coerceIn(0f, width.toFloat())
        val y = e.y.coerceIn(0f, height.toFloat())
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = listOf(saveBtn, cancelBtn).firstOrNull { it.contains(e.x, e.y) }
                if (pressed == null) {
                    startX = x
                    startY = y
                    sel = null
                    invalidate()
                }
            }
            MotionEvent.ACTION_MOVE -> if (pressed == null) {
                sel = RectF(minOf(startX, x), minOf(startY, y), maxOf(startX, x), maxOf(startY, y))
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val p = pressed
                pressed = null
                if (p != null && p.contains(e.x, e.y)) {
                    if (p === cancelBtn) onCancel() else toRect()?.let(onSave)
                }
            }
            MotionEvent.ACTION_CANCEL -> pressed = null
        }
        return true
    }

    /** Convierte la selección en pantalla a coordenadas reales de la captura. */
    private fun toRect(): Rect? {
        val s = sel ?: return null
        val sx = shot.width / width.toFloat()
        val sy = shot.height / height.toFloat()
        val r = Rect(
            (s.left * sx).toInt().coerceIn(0, shot.width - 1),
            (s.top * sy).toInt().coerceIn(0, shot.height - 1),
            (s.right * sx).toInt().coerceIn(1, shot.width),
            (s.bottom * sy).toInt().coerceIn(1, shot.height)
        )
        return if (r.width() >= 8 && r.height() >= 8) r else null
    }
}
