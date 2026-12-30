package io.github.doradsoft.flipbook

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import kotlin.math.min
import kotlin.math.sqrt

/** Render the two live views in crease coordinates. No snapshots or per-frame bitmaps. */
internal class PageCurl(
    private val direction: Int,
    private val paintPage: (Canvas, View) -> Unit,
) {
    var grip = 0.85f
    private val crease = Matrix()
    private val page = Matrix()
    private val shadow = gradient(intArrayOf(0x63312215, 0x20312215, 0x00312215))
    private val edgeColors = intArrayOf(0x40312215, 0x12312215, 0x00312215)
    private val edgeShadow = gradient(edgeColors)
    private val sideShadow = Paint().apply {
        shader = LinearGradient(0f, 0f, 0f, 1f, edgeColors, null, Shader.TileMode.CLAMP)
    }
    private val cornerShadow = Paint().apply {
        shader = RadialGradient(0f, 0f, 1f, edgeColors, null, Shader.TileMode.CLAMP)
    }
    private val roll = gradient(
        intArrayOf(0x80513117.toInt(), 0x26a37e52, 0x99ffffff.toInt(), 0x50ffffff, 0x00ffffff),
    )

    fun draw(canvas: Canvas, leaf: View, underneath: View, progress: Float) {
        val w = leaf.width.toFloat()
        val h = leaf.height.toFloat()
        if (w == 0f || h == 0f) return
        val lift = 4f * progress * (1f - progress)
        // Tilt toward the gripped corner. Reduce the angle near both ends and on tall sheets.
        val corner = if (grip < 0.5f) -1f else 1f
        val tilt = corner * (0.16f + 0.32f * kotlin.math.abs(grip - 0.5f)) * lift * min(1f, w / h)
        val x = if (direction > 0) progress else 1f - progress
        crease.setSinCos(-tilt, sqrt(1f - tilt * tilt))
        crease.postScale(direction.toFloat(), 1f)
        crease.postTranslate(x * w, h / 2f)
        crease.invert(page)

        val saved = canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        canvas.concat(crease)
        val span = w + h
        val radius = min(w, h) * 0.15f * lift
        // Negative X exposes the next page. Positive X still holds the unturned front.
        face(canvas, underneath, -span, 0f, span)
        shade(canvas, shadow, -radius, span)
        face(canvas, leaf, 0f, span, span)
        if (radius > 0f) reverse(canvas, leaf, span, radius, lift)
        canvas.restoreToCount(saved)
    }

    private fun face(canvas: Canvas, view: View, left: Float, right: Float, span: Float) {
        val saved = canvas.save()
        if (canvas.clipRect(left, -span, right, span)) {
            canvas.concat(page)
            paintPage(canvas, view)
        }
        canvas.restoreToCount(saved)
    }

    private fun reverse(canvas: Canvas, leaf: View, span: Float, radius: Float, lift: Float) {
        val saved = canvas.save()
        canvas.clipRect(0f, -span, span, span)
        // Reflect about the crease and foreshorten the lifted paper. The loose edge casts
        // a shadow on the unturned front; a little of the original ink shows through.
        canvas.scale(-(1f - 0.42f * lift), 1f)
        canvas.concat(page)
        val w = leaf.width.toFloat()
        val h = leaf.height.toFloat()
        castShadow(canvas, w, h, radius)
        canvas.clipRect(0f, 0f, w, h)
        canvas.drawColor(0xfffff8e7.toInt())
        paintPage(canvas, leaf)
        canvas.drawColor(0xe6fff8e7.toInt())
        canvas.concat(crease)
        shade(canvas, roll, -radius * 2f, span)
        canvas.restoreToCount(saved)
    }

    // In reflected sheet coordinates the free edge is finite. Join its shadow to the
    // narrower side shadows with quarter ellipses that share the same falloff.
    private fun castShadow(canvas: Canvas, w: Float, h: Float, radius: Float) {
        val saved = canvas.save()
        if (direction < 0) {
            canvas.translate(w, 0f)
            canvas.scale(-1f, 1f)
        }
        val depth = radius * 0.72f
        val side = radius * 0.24f
        shadowEnd(canvas, w, depth, -side)
        canvas.translate(0f, h)
        shadowEnd(canvas, w, depth, side)
        canvas.scale(-depth, 1f)
        canvas.drawRect(0f, -h, 1f, 0f, edgeShadow)
        canvas.restoreToCount(saved)
    }

    private fun shadowEnd(canvas: Canvas, w: Float, depth: Float, side: Float) {
        val saved = canvas.save()
        canvas.scale(1f, side)
        canvas.drawRect(0f, 0f, w, 1f, sideShadow)
        canvas.scale(-depth, 1f)
        canvas.drawRect(0f, 0f, 1f, 1f, cornerShadow)
        canvas.restoreToCount(saved)
    }

    private fun shade(canvas: Canvas, paint: Paint, width: Float, span: Float) {
        if (width == 0f) return
        val saved = canvas.save()
        canvas.scale(width, 1f)
        canvas.drawRect(0f, -span, 1f, span, paint)
        canvas.restoreToCount(saved)
    }

    private fun gradient(colors: IntArray) = Paint().apply {
        shader = LinearGradient(0f, 0f, 1f, 0f, colors, null, Shader.TileMode.CLAMP)
    }
}
