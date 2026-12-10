package com.example.mockwalker

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import kotlin.math.max
import kotlin.math.roundToInt

private val LANDMARK_COLOR = Color.rgb(142, 36, 170)

/** Drawables for the map's markers: waypoints, the walker, the GPS dot and landmarks. */
class MarkerIcons(private val res: Resources) {
    private fun dp(v: Int) = (v * res.displayMetrics.density).toInt()

    fun dot(color: Int, sizeDp: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(dp(2), Color.WHITE)
        setSize(dp(sizeDp), dp(sizeDp))
    }

    private val numberedDots = HashMap<Pair<Int, Int>, BitmapDrawable>()

    /** Waypoint dot with its 1-based number inside, cached since long text routes have hundreds. */
    fun numberedDot(n: Int, color: Int): BitmapDrawable = numberedDots.getOrPut(n to color) {
        val label = n.toString()
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            textSize = dp(10).toFloat()
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val size = max(dp(18), (text.measureText(label) + dp(8)).roundToInt())
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = size / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        c.drawCircle(r, r, r, paint)
        paint.color = color
        c.drawCircle(r, r, r - dp(2), paint)
        c.drawText(label, r, r - (text.ascent() + text.descent()) / 2, text)
        BitmapDrawable(res, bmp)
    }

    /** Red dot with a white arrowhead pointing up (north); rotated to the walking heading. */
    fun walkerArrow(color: Int, sizeDp: Int): BitmapDrawable {
        val size = dp(sizeDp)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = size / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        c.drawCircle(r, r, r, paint)
        paint.color = color
        c.drawCircle(r, r, r - dp(2), paint)
        paint.color = Color.WHITE
        val arrow = Path().apply {
            moveTo(r, size * 0.18f)
            lineTo(size * 0.74f, size * 0.74f)
            lineTo(r, size * 0.6f)
            lineTo(size * 0.26f, size * 0.74f)
            close()
        }
        c.drawPath(arrow, paint)
        return BitmapDrawable(res, bmp)
    }

    /**
     * Badge with the name underneath: a purple star, or a favorite's own symbol and color
     * (drawn larger); returns the icon and the badge center as anchor.
     */
    fun landmarkIcon(name: String, category: FavCategory?): Pair<BitmapDrawable, Float> {
        val favorite = category != null
        val badge = category?.color ?: LANDMARK_COLOR
        val d = res.displayMetrics.density
        val r = (if (favorite) 14 else 12) * d
        val label = if (name.length > 20) name.take(19) + "…" else name
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13 * d
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val halo = 3 * d
        val w = max(2 * r + 4 * d, text.measureText(label) + 2 * halo)
        val cy = r + 2 * d
        val labelTop = 2 * cy + 2 * d
        val h = labelTop + text.descent() - text.ascent() + halo
        val bmp = Bitmap.createBitmap(w.toInt() + 1, h.toInt() + 1, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = w / 2
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.color = Color.WHITE
        c.drawCircle(cx, cy, r + 2 * d, fill)
        fill.color = badge
        c.drawCircle(cx, cy, r, fill)
        val star = Paint(text).apply {
            color = Color.WHITE
            textSize = 15 * d
        }
        c.drawText(category?.symbol ?: "★", cx, cy - (star.ascent() + star.descent()) / 2, star)
        val baseline = labelTop - text.ascent()
        text.style = Paint.Style.STROKE
        text.strokeWidth = halo
        text.color = Color.WHITE
        c.drawText(label, cx, baseline, text)
        text.style = Paint.Style.FILL
        text.color = badge
        c.drawText(label, cx, baseline, text)
        return BitmapDrawable(res, bmp) to cy / bmp.height
    }
}
