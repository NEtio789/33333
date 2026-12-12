package com.recorte.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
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

    // Barra de herramientas minimalista y translúcida
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x73000000 }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB31E88E5.toInt() }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF2FFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2 * d
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }

    private val bar = RectF()
    private val cancelBtn = RectF()
    private val fullBtn = RectF()
    private val copyBtn = RectF()
    private val shareBtn = RectF()
    private val saveBtn = RectF()
    private val allButtons = listOf(cancelBtn, fullBtn, copyBtn, shareBtn, saveBtn)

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
        if (sel == null) sel = defaultSel()
        layoutToolbar()
    }

    private fun defaultSel() =
        RectF(width * 0.12f, height * 0.28f, width * 0.88f, height * 0.72f)

    private fun isFull(): Boolean {
        val s = sel ?: return false
        return s.left <= 1f && s.top <= 1f && s.right >= width - 1f && s.bottom >= height - 1f
    }

    /**
     * La barra va abajo; si el cuadro de selección llega hasta ahí y hay espacio
     * arriba, se mueve arriba para no tapar lo que estás seleccionando.
     */
    private fun layoutToolbar() {
        if (width == 0) return
        val size = 44 * d
        val gap = 6 * d
        val pad = 6 * d
        val n = allButtons.size
        val barW = n * size + (n - 1) * gap + 2 * pad
        val barH = size + 2 * pad
        val left = (width - barW) / 2f
        val bottomTop = height - 88 * d - barH
        val topTop = 52 * d
        val s = sel
        val atTop = s != null &&
                s.bottom > bottomTop - 8 * d &&
                s.top > topTop + barH + 8 * d
        val top = if (atTop) topTop else bottomTop
        bar.set(left, top, left + barW, top + barH)
        allButtons.forEachIndexed { i, r ->
            val l = left + pad + i * (size + gap)
            r.set(l, top + pad, l + size, top + pad + size)
        }
    }

    override fun onDraw(c: Canvas) {
        layoutToolbar()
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

        // Barra de herramientas, con aparición suave
        val layer = c.saveLayerAlpha(0f, 0f, w, h, (255 * p).toInt())
        drawToolbar(c)
        c.restoreToCount(layer)
    }

    private fun drawToolbar(c: Canvas) {
        val radius = bar.height() / 2f
        c.drawRoundRect(bar, radius, radius, barPaint)
        c.drawCircle(saveBtn.centerX(), saveBtn.centerY(), saveBtn.width() / 2f, accentPaint)
        if (isFull()) {
            c.drawCircle(fullBtn.centerX(), fullBtn.centerY(), fullBtn.width() / 2f, activePaint)
        }
        drawCancelIcon(c, cancelBtn)
        drawFullIcon(c, fullBtn)
        drawCopyIcon(c, copyBtn)
        drawShareIcon(c, shareBtn)
        drawSaveIcon(c, saveBtn)
    }

    private val h9 get() = 9 * d

    private fun drawCancelIcon(c: Canvas, r: RectF) {
        val x = r.centerX()
        val y = r.centerY()
        val h = h9 - 1 * d
        c.drawLine(x - h, y - h, x + h, y + h, iconPaint)
        c.drawLine(x - h, y + h, x + h, y - h, iconPaint)
    }

    private fun drawFullIcon(c: Canvas, r: RectF) {
        val x = r.centerX()
        val y = r.centerY()
        val h = h9
        val len = 5 * d
        corner(c, x - h, y - h, 1, 1, len)
        corner(c, x + h, y - h, -1, 1, len)
        corner(c, x - h, y + h, 1, -1, len)
        corner(c, x + h, y + h, -1, -1, len)
    }

    private fun corner(c: Canvas, x: Float, y: Float, dx: Int, dy: Int, len: Float) {
        c.drawLine(x, y, x + dx * len, y, iconPaint)
        c.drawLine(x, y, x, y + dy * len, iconPaint)
    }

    private fun drawCopyIcon(c: Canvas, r: RectF) {
        val x = r.centerX()
        val y = r.centerY()
        val h = h9
        val o = 5 * d
        val front = RectF(x - h, y - h + o, x + h - o, y + h)
        c.drawRoundRect(front, 2 * d, 2 * d, iconPaint)
        val back = Path().apply {
            moveTo(front.left + o, front.top)
            lineTo(front.left + o, y - h)
            lineTo(x + h, y - h)
            lineTo(x + h, front.bottom - o)
            lineTo(front.right, front.bottom - o)
        }
        c.drawPath(back, iconPaint)
    }

    private fun drawShareIcon(c: Canvas, r: RectF) {
        val x = r.centerX()
        val y = r.centerY()
        val h = h9
        val ax = x + h - 2 * d
        val ay = y - h + 3 * d
        val bx = x - h + 2 * d
        val by = y
        val cx = x + h - 2 * d
        val cy = y + h - 3 * d
        c.drawLine(bx, by, ax, ay, iconPaint)
        c.drawLine(bx, by, cx, cy, iconPaint)
        val dot = 3 * d
        c.drawCircle(ax, ay, dot, dotPaint)
        c.drawCircle(bx, by, dot, dotPaint)
        c.drawCircle(cx, cy, dot, dotPaint)
    }

    private fun drawSaveIcon(c: Canvas, r: RectF) {
        val x = r.centerX()
        val y = r.centerY()
        val h = h9
        val tip = y + h - 6 * d
        c.drawLine(x, y - h + 1 * d, x, tip, iconPaint)
        c.drawLine(x - 5 * d, tip - 5 * d, x, tip, iconPaint)
        c.drawLine(x + 5 * d, tip - 5 * d, x, tip, iconPaint)
        c.drawLine(x - h, y + h, x + h, y + h, iconPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        layoutToolbar()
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
