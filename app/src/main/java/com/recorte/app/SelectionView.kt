package com.recorte.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs

enum class CaptureAction { SAVE, COPY, SHARE }

class SelectionView(
    context: Context,
    private val shot: Bitmap,
    private val onAction: (CaptureAction, Rect) -> Unit,
    private val onCancel: () -> Unit
) : View(context) {

    private enum class Mode { NONE, ANCHOR, MOVE }

    private val d = resources.displayMetrics.density

    // 0 = recién capturada, 1 = animación terminada
    private var progress = 0f

    private val dimPaint = Paint().apply { color = Color.BLACK }
    private val flashPaint = Paint().apply { color = Color.WHITE }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2 * d
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val bluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E88E5.toInt() }
    private val grayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF424242.toInt() }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 14 * d
        textAlign = Paint.Align.CENTER
    }

    private val cancelBtn = RectF()
    private val copyBtn = RectF()
    private val shareBtn = RectF()
    private val saveBtn = RectF()
    private val fullBtn = RectF()
    private val allButtons = listOf(cancelBtn, copyBtn, shareBtn, saveBtn, fullBtn)

    private var sel: RectF? = null
    private var pressed: RectF? = null
    private var mode = Mode.NONE
    private var anchorX = 0f
    private var anchorY = 0f
    private var lastX = 0f
    private var lastY = 0f

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val gap = 8 * d
        val bh = 48 * d
        val bw = ((w - 5 * gap) / 4f).coerceAtMost(110 * d)
        val left = (w - (4 * bw + 3 * gap)) / 2f
        val top = h - 96 * d - bh
        listOf(cancelBtn, copyBtn, shareBtn, saveBtn).forEachIndexed { i, r ->
            val l = left + i * (bw + gap)
            r.set(l, top, l + bw, top + bh)
        }
        val fw = 200 * d
        fullBtn.set((w - fw) / 2f, 72 * d, (w + fw) / 2f, 72 * d + 44 * d)
        if (sel == null) sel = defaultSel()
    }

    private fun defaultSel() =
        RectF(width * 0.12f, height * 0.28f, width * 0.88f, height * 0.72f)

    private fun isFull(): Boolean {
        val s = sel ?: return false
        return s.left <= 1f && s.top <= 1f && s.right >= width - 1f && s.bottom >= height - 1f
    }

    override fun onDraw(c: Canvas) {
        val p = progress
        val w = width.toFloat()
        val h = height.toFloat()
        val full = RectF(0f, 0f, w, h)

        // Captura que "se asienta" con un pequeño zoom, sombreado y selección
        c.save()
        val scale = 1.04f - 0.04f * p
        c.scale(scale, scale, w / 2f, h / 2f)
        c.drawBitmap(shot, null, full, null)
        dimPaint.alpha = (0xAA * p).toInt()
        c.drawRect(full, dimPaint)
        sel?.let {
            c.save()
            c.clipRect(it)
            c.drawBitmap(shot, null, full, null)
            c.restore()
            c.drawRect(it, borderPaint)
            val r = 7 * d
            c.drawCircle(it.left, it.top, r, handlePaint)
            c.drawCircle(it.right, it.top, r, handlePaint)
            c.drawCircle(it.left, it.bottom, r, handlePaint)
            c.drawCircle(it.right, it.bottom, r, handlePaint)
        }
        c.restore()

        // Destello blanco al capturar
        if (p < 1f) {
            flashPaint.alpha = (200 * (1f - p)).toInt()
            c.drawRect(full, flashPaint)
        }

        // Botones, con aparición suave
        val layer = c.saveLayerAlpha(0f, 0f, w, h, (255 * p).toInt())
        drawButton(c, cancelBtn, "Cancelar", grayPaint)
        drawButton(c, copyBtn, "Copiar", grayPaint)
        drawButton(c, shareBtn, "Compartir", grayPaint)
        drawButton(c, saveBtn, "Guardar", bluePaint)
        drawButton(c, fullBtn, if (isFull()) "Ajustar área" else "Pantalla completa", grayPaint)
        c.restoreToCount(layer)
    }

    private fun drawButton(c: Canvas, r: RectF, label: String, bg: Paint) {
        c.drawRoundRect(r, 12 * d, 12 * d, bg)
        val ty = r.centerY() - (textPaint.ascent() + textPaint.descent()) / 2
        c.drawText(label, r.centerX(), ty, textPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x.coerceIn(0f, width.toFloat())
        val y = e.y.coerceIn(0f, height.toFloat())
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mode = Mode.NONE
                pressed = allButtons.firstOrNull { it.contains(e.x, e.y) }
                if (pressed == null) startDrag(x, y)
            }
            MotionEvent.ACTION_MOVE -> if (pressed == null) drag(x, y)
            MotionEvent.ACTION_UP -> {
                val b = pressed
                pressed = null
                mode = Mode.NONE
                if (b != null && b.contains(e.x, e.y)) tap(b)
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = null
                mode = Mode.NONE
            }
        }
        return true
    }

    private fun startDrag(x: Float, y: Float) {
        val s = sel
        val hit = 36 * d
        if (s != null) {
            val corners = listOf(
                s.left to s.top, s.right to s.top,
                s.left to s.bottom, s.right to s.bottom
            )
            for ((cx, cy) in corners) {
                if (abs(x - cx) < hit && abs(y - cy) < hit) {
                    // Redimensionar: el ancla es la esquina opuesta
                    anchorX = if (cx == s.left) s.right else s.left
                    anchorY = if (cy == s.top) s.bottom else s.top
                    mode = Mode.ANCHOR
                    return
                }
            }
            if (s.contains(x, y)) {
                mode = Mode.MOVE
                lastX = x
                lastY = y
                return
            }
        }
        // Dibujar un cuadro nuevo desde este punto
        anchorX = x
        anchorY = y
        mode = Mode.ANCHOR
    }

    private fun drag(x: Float, y: Float) {
        when (mode) {
            Mode.ANCHOR -> sel = RectF(
                minOf(anchorX, x), minOf(anchorY, y),
                maxOf(anchorX, x), maxOf(anchorY, y)
            )
            Mode.MOVE -> {
                val s = sel ?: return
                val dx = (x - lastX).coerceIn(-s.left, width - s.right)
                val dy = (y - lastY).coerceIn(-s.top, height - s.bottom)
                s.offset(dx, dy)
                lastX = x
                lastY = y
            }
            Mode.NONE -> return
        }
        invalidate()
    }

    private fun tap(b: RectF) {
        if (b === cancelBtn) {
            onCancel()
            return
        }
        if (b === fullBtn) {
            sel = if (isFull()) defaultSel() else RectF(0f, 0f, width.toFloat(), height.toFloat())
            invalidate()
            return
        }
        val rect = toRect() ?: return
        val action = when {
            b === copyBtn -> CaptureAction.COPY
            b === shareBtn -> CaptureAction.SHARE
            else -> CaptureAction.SAVE
        }
        onAction(action, rect)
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
