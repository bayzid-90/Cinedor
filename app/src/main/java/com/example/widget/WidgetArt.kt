package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.example.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What a widget shows for one title. [left] = "S1 E3 · 32 min left", or "No. 1 today" when nothing is half watched. */
data class WidgetFilm(val title: String, val left: String, val progress: Float, val minutesLeft: Int, val poster: Bitmap?)

/**
 * Draws the home screen widgets as pictures: Android's widgets can't tilt posters, light a stage or cut a
 * wave by themselves. Everything is in dp; the tap areas lie over the picture (see the widget_*.xml layouts).
 */
class WidgetArt(context: Context, private val accent: Int) {
    private val app = context.applicationContext
    private val face: Typeface = runCatching { ResourcesCompat.getFont(app, R.font.outfit) }.getOrNull() ?: Typeface.DEFAULT
    private val logo: Bitmap? by lazy { BitmapFactory.decodeResource(app.resources, R.drawable.cinedor_logo, BitmapFactory.Options().apply { inScaled = false; inSampleSize = 2 }) }
    private lateinit var c: Canvas

    /** A picture of [w]×[h] dp. Kept under [MAX_PIXELS]: Android refuses widgets with too much picture in them. */
    fun picture(w: Float, h: Float, draw: WidgetArt.(Float, Float) -> Unit): Bitmap {
        val scale = min(app.resources.displayMetrics.density, sqrt(MAX_PIXELS / (w * h)))
        val b = Bitmap.createBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        c = Canvas(b).apply { scale(scale, scale) }
        draw(w, h)
        return b
    }

    // ------------------------------------------------------------------ the five widgets

    /** A poster on a dark stage under a spotlight, with its reflection on the floor. */
    fun stage(w: Float, h: Float, f: WidgetFilm) {
        card(RectF(0f, 0f, w, h), 0xFF0C0A0B.toInt(), 0xFF050404.toInt())
        c.save(); c.clipPath(round(RectF(0f, 0f, w, h), CORNER))
        val foot = 82f
        val ph = (h - foot - 44f).coerceIn(60f, (w - 60f) * 1.5f); val pw = ph / 1.5f
        val top = ((h - foot - 14f - ph) / 2f).coerceAtLeast(16f)
        val r = RectF((w - pw) / 2, top, (w + pw) / 2, top + ph)
        // The beam and the pool of light it leaves on the floor.
        val beam = Path().apply { moveTo(w / 2 - 10, -14f); lineTo(w / 2 + 10, -14f); lineTo(w / 2 + pw * 1.02f, r.bottom + 6); lineTo(w / 2 - pw * 1.02f, r.bottom + 6); close() }
        c.drawPath(beam, paint { shader = LinearGradient(0f, 0f, 0f, r.bottom, 0x66FFEBD6, 0x12FFEBD6, Shader.TileMode.CLAMP); maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL) })
        c.save(); c.translate(w / 2, r.bottom + 2); c.scale(1f, .17f)
        c.drawCircle(0f, 0f, pw * 1.05f, paint { shader = RadialGradient(0f, 0f, pw * 1.05f, 0x66FFE2C0, 0x00FFE2C0, Shader.TileMode.CLAMP) }); c.restore()
        // Reflection: the poster upside down, fading out.
        val n = c.saveLayer(RectF(r.left, r.bottom, r.right, r.bottom + ph * .3f), null)
        c.save(); c.clipRect(r.left, r.bottom, r.right, r.bottom + ph * .28f); c.translate(0f, 2 * r.bottom + 3); c.scale(1f, -1f); poster(f.poster, r, 11f, shadow = false); c.restore()
        c.drawRect(r.left - 2, r.bottom - 2, r.right + 2, r.bottom + ph * .3f + 2, paint { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN); shader = LinearGradient(0f, r.bottom, 0f, r.bottom + ph * .28f, 0x52000000, 0, Shader.TileMode.CLAMP) })
        c.restoreToCount(n)
        poster(f.poster, r, 11f)
        c.restore()
        logo(17f, 14f, 27f)
        caption(f, 20f, h - 18f, w - 98f, 18f)
        play(w - 43f, h - 43f, 25f)
        edge(RectF(0f, 0f, w, h))
    }

    /** A 3D case standing in front of a black glass card. */
    fun cover(w: Float, h: Float, f: WidgetFilm) {
        val up = 22f
        val box = RectF(0f, up, w, h)
        card(box); edge(box)
        val ph = h - 13f; val pw = ph / 1.5f; val x = 15f; val y = 3f
        val near = pw * .075f
        // Left edge nearer than the right one; the darker copies behind it are the case's thickness.
        fun quad(dx: Float, dy: Float) = floatArrayOf(x + dx, y + dy, x + pw * .95f + dx, y + near + dy, x + pw * .97f + dx, y + ph - near * 1.5f + dy, x + 3 + dx, y + ph + dy)
        val q = quad(0f, 0f)
        c.save(); c.clipPath(round(box, CORNER).apply { addRect(0f, 0f, w, up + 30f, Path.Direction.CW) })
        c.drawPath(shape(quad(12f, 12f)), paint { color = 0xB3000000.toInt(); maskFilter = BlurMaskFilter(13f, BlurMaskFilter.Blur.NORMAL) })
        c.restore()
        c.drawPath(shape(quad(-7f, 3f)), paint { color = 0xFF1E1A1C.toInt() })
        c.drawPath(shape(quad(-4f, 1.5f)), paint { color = 0xFF3B3437.toInt() })
        panel(f.poster, q, 0)
        val tx = x + pw + 21f; val tw = w - tx - 74f; val mid = up + (h - up) / 2
        val lines = lines(f.title, tw, 19f, 600)
        val two = if (lines.size > 1) 11f else 0f
        if (h - up > 118f || two == 0f) text(if (f.minutesLeft >= 0) "Continue" else "", tx, mid - 29f - two, tw, 12.5f, 500, 0xA8FFFFFF.toInt())
        lines.forEachIndexed { i, l -> text(l, tx, mid - 6f - two + i * 22f, tw, 19f, 600) }
        text(f.left, tx, mid + 14f + two, tw, 13f, 400, 0xC4FFFFFF.toInt())
        if (f.progress > 0f) bar(tx, mid + 28f + two, min(tw, 110f), f.progress)
        play(w - 40f, mid, 23f)
    }

    /** Five posters on a wall that bends round the viewer. */
    fun wall(w: Float, h: Float, films: List<Bitmap?>, label: String) {
        val box = RectF(0f, 0f, w, h)
        card(box)
        c.save(); c.clipPath(round(box, CORNER))
        val (pw, ph) = wallSize(w, h)
        val cy = (h - 46f) / 2f + 8f
        val quads = wallQuads(w, pw, ph, cy)
        // The floor under the wall.
        c.drawRect(0f, cy, w, h, paint { shader = LinearGradient(0f, cy, 0f, h, 0, 0x99000000.toInt(), Shader.TileMode.CLAMP) })
        for (i in listOf(0, 4, 1, 3, 2)) panel(films.getOrNull(i), quads[i], when (i) { 2 -> 0; 1, 3 -> 0x26000000; else -> 0x59000000 })
        c.restore()
        text(label, 0f, h - 18f, w, 16.5f, 600, centre = true)
        edge(box)
    }

    /** A watch dial: the red marks are the part already seen. */
    fun dial(w: Float, h: Float, f: WidgetFilm) {
        val r = min(w, h) / 2f - 3f; val cx = w / 2; val cy = h / 2
        c.drawCircle(cx, cy, r, paint { shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, intArrayOf(0xFF4A4548.toInt(), 0xFF0D0B0C.toInt(), 0xFF2D292B.toInt()), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP) })
        c.drawCircle(cx, cy, r - 5f, paint { color = 0xFF0C0A0B.toInt() })
        c.drawCircle(cx, cy, r - .5f, paint { style = Paint.Style.STROKE; strokeWidth = 1f; color = 0x5CFFFFFF })
        for (i in 0 until 60) {
            val a = Math.toRadians(i * 6.0 - 90); val on = f.progress > 0f && i / 60f < f.progress
            val from = r * .77f; val to = r * (if (i % 5 == 0) .91f else .865f)
            c.drawLine(cx + from * cos(a).toFloat(), cy + from * sin(a).toFloat(), cx + to * cos(a).toFloat(), cy + to * sin(a).toFloat(),
                paint { strokeCap = Paint.Cap.ROUND; strokeWidth = r * (if (on) .031f else .019f); color = if (on) accent else 0x45FFFFFF })
        }
        val pr = r * .685f; val face = RectF(cx - pr, cy - pr, cx + pr, cy + pr)
        c.save(); c.clipPath(Path().apply { addOval(face, Path.Direction.CW) }); fill(f.poster, face, .2f)
        if (f.poster != null) c.drawRect(face, paint { color = 0x99000000.toInt() }); c.restore()
        if (f.minutesLeft >= 0) {
            text(f.minutesLeft.toString(), cx - pr, cy + r * .1f, pr * 2, r * .56f, 300, centre = true)
            text("min left", cx - pr, cy + r * .3f, pr * 2, r * .145f, 500, 0xDEFFFFFF.toInt(), true)
        } else if (f.poster != null) play(cx, cy, r * .3f)
    }

    /** The app's own wave-cut menu under the picture of the title being watched. */
    fun wave(w: Float, h: Float, f: WidgetFilm, bottom: Int) {
        val box = RectF(0f, 0f, w, h); val y = h - WAVE
        c.save(); c.clipPath(round(box, CORNER))
        c.drawRect(box, paint { color = 0xFF0C0A0B.toInt() })
        fill(f.poster, RectF(0f, 0f, w, h - 34f), .12f, mark = false)
        c.drawRect(box, paint { shader = LinearGradient(0f, 0f, 0f, y, intArrayOf(0x1F000000, 0x2E000000, 0xB8000000.toInt(), 0xE6000000.toInt()), floatArrayOf(0f, .3f, ((y - 62f) / y).coerceIn(.45f, .8f), 1f), Shader.TileMode.CLAMP) })
        val cx = w / 2; val d = 38f
        fun top(p: Path) = p.apply { moveTo(0f, y); lineTo(cx - 66, y); cubicTo(cx - 44, y, cx - 44, y + d, cx, y + d); cubicTo(cx + 44, y + d, cx + 44, y, cx + 66, y); lineTo(w, y) }
        c.drawPath(top(Path()).apply { lineTo(w, h); lineTo(0f, h); close() }, paint { color = (bottom and 0xFFFFFF) or (0xEB shl 24) })
        c.drawPath(top(Path()), paint { style = Paint.Style.STROKE; strokeWidth = 1.2f; color = 0x70FFFFFF })
        c.restore()
        if (f.poster == null) { val s = min(90f, y - 92f); if (s > 24f) logo(cx - s / 2, 14f, s) } else logo(17f, 14f, 27f)
        caption(f, 20f, y - 32f, w - 40f, 20f)
        play(cx, y, 28f)
        // The same four places as the tap areas of widget_wave.xml.
        val cell = (w - WAVE_BALL) / 4f; val iy = y + WAVE / 2f + 3f
        icon(SEARCH, cell / 2, iy); icon(TV, cell * 1.5f, iy); icon(LIST, w - cell * 1.5f, iy); icon(DOWN, w - cell / 2, iy)
        edge(box)
    }

    // ------------------------------------------------------------------ pieces

    private fun paint(set: Paint.() -> Unit) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply(set)
    private fun round(r: RectF, rad: Float) = Path().apply { addRoundRect(r, rad, rad, Path.Direction.CW) }
    private fun shape(q: FloatArray) = Path().apply { moveTo(q[0], q[1]); lineTo(q[2], q[3]); lineTo(q[4], q[5]); lineTo(q[6], q[7]); close() }

    private fun card(r: RectF, from: Int = 0xFF1F1C1E.toInt(), to: Int = 0xFF0C0A0B.toInt()) =
        c.drawRoundRect(r, CORNER, CORNER, paint { shader = LinearGradient(r.left, r.top, r.right * .6f, r.bottom, from, to, Shader.TileMode.CLAMP) })

    /** The thin line of light round the glass, brighter at the top. */
    private fun edge(r: RectF) {
        val e = RectF(r).apply { inset(.6f, .6f) }
        c.drawRoundRect(e, CORNER, CORNER, paint { style = Paint.Style.STROKE; strokeWidth = 1.2f; shader = LinearGradient(0f, r.top, 0f, r.bottom, 0x73FFFFFF, 0x24FFFFFF, Shader.TileMode.CLAMP) })
    }

    /** [b] fills [r] (cropped); [focus] = which part of a tall picture stays, 0 = its top. */
    private fun fill(b: Bitmap?, r: RectF, focus: Float = .5f, mark: Boolean = true) {
        if (b == null) {
            c.drawRect(r, paint { shader = LinearGradient(r.left, r.top, r.right, r.bottom, 0xFF2A2426.toInt(), 0xFF120F10.toInt(), Shader.TileMode.CLAMP) })
            if (!mark) return
            val s = min(r.width(), r.height()) * .52f
            logo(r.centerX() - s / 2, r.centerY() - s / 2, s)
            return
        }
        val k = maxOf(r.width() / b.width, r.height() / b.height)
        val m = Matrix().apply { setScale(k, k); postTranslate(r.left + (r.width() - b.width * k) / 2, r.top + (r.height() - b.height * k) * focus) }
        c.save(); c.clipRect(r); c.drawBitmap(b, m, paint { }); c.restore()
    }

    private fun poster(b: Bitmap?, r: RectF, rad: Float, shadow: Boolean = true) {
        if (shadow) c.drawRoundRect(RectF(r).apply { offset(0f, 9f) }, rad, rad, paint { color = 0xB3000000.toInt(); maskFilter = BlurMaskFilter(16f, BlurMaskFilter.Blur.NORMAL) })
        c.save(); c.clipPath(round(r, rad)); fill(b, r); c.restore()
        c.drawRoundRect(r, rad, rad, paint { style = Paint.Style.STROKE; strokeWidth = 1f; color = 0x38FFFFFF })
    }

    /** A poster turned in space: [q] = its four corners, [shade] = how far from the light it is. */
    private fun panel(b: Bitmap?, q: FloatArray, shade: Int) {
        val pw = 200f; val ph = 300f; val r = RectF(0f, 0f, pw, ph)
        val m = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, pw, 0f, pw, ph, 0f, ph), 0, q, 0, 4) }
        c.save(); c.concat(m)
        c.clipPath(round(r, 13f)); fill(b, r)
        if (shade != 0) c.drawRect(r, paint { color = shade })
        c.drawRoundRect(r, 13f, 13f, paint { style = Paint.Style.STROKE; strokeWidth = 3f; color = 0x40FFFFFF })
        c.restore()
    }

    private fun play(x: Float, y: Float, r: Float) {
        c.drawCircle(x, y + 4, r, paint { color = 0x73000000; maskFilter = BlurMaskFilter(8f, BlurMaskFilter.Blur.NORMAL) })
        c.drawCircle(x, y, r, paint { color = accent })
        c.drawCircle(x, y, r - .6f, paint { style = Paint.Style.STROKE; strokeWidth = 1.2f; shader = LinearGradient(0f, y - r, 0f, y, 0x8CFFFFFF.toInt(), 0, Shader.TileMode.CLAMP) })
        val s = r * .4f
        c.drawPath(Path().apply { moveTo(x - s * .72f, y - s); lineTo(x + s * 1.05f, y); lineTo(x - s * .72f, y + s); close() },
            paint { color = Color.WHITE; style = Paint.Style.FILL_AND_STROKE; strokeWidth = s * .35f; strokeJoin = Paint.Join.ROUND })
    }

    private fun bar(x: Float, y: Float, w: Float, p: Float) {
        c.drawRoundRect(RectF(x, y, x + w, y + 4), 2f, 2f, paint { color = 0x40FFFFFF })
        c.drawRoundRect(RectF(x, y, x + (w * p).coerceAtLeast(4f), y + 4), 2f, 2f, paint { color = accent })
    }

    private fun logo(x: Float, y: Float, s: Float) { logo?.let { c.drawBitmap(it, null, RectF(x, y, x + s, y + s), paint { }) } }

    /** Title over its "58 min left" line, the last line ending at [base]. */
    private fun caption(f: WidgetFilm, x: Float, base: Float, w: Float, size: Float) {
        text(f.title, x, base - (if (f.left.isEmpty()) 8f else 20f), w, size, 600)
        text(f.left, x, base, w, 13f, 400, 0xC4FFFFFF.toInt())
    }

    /** The app's font has one weight; like the app's own titles, a heavier one is thickened by Android. */
    private fun pen(size: Float, weight: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        textSize = size; typeface = face; isFakeBoldText = weight >= 600
    }

    /** [s] on one line if it fits, else on two (the second takes what is left). */
    private fun lines(s: String, w: Float, size: Float, weight: Int): List<String> {
        val p = pen(size, weight)
        if (p.measureText(s) * .86f <= w) return listOf(s)
        var first = ""
        for (word in s.split(' ')) { val more = if (first.isEmpty()) word else "$first $word"; if (p.measureText(more) > w) break; first = more }
        return if (first.isEmpty()) listOf(s) else listOf(first, s.removePrefix(first).trim())
    }

    /** One line of text with its feet on [base]; a long one gets a little smaller, then "…". */
    private fun text(s: String, x: Float, base: Float, w: Float, size: Float, weight: Int, color: Int = Color.WHITE, centre: Boolean = false) {
        if (s.isBlank() || w <= 0f) return
        val p = pen(size, weight).apply { this.color = color }
        val need = p.measureText(s)
        if (need > w) p.textSize = size * (w / need).coerceAtLeast(.86f)
        val line = TextUtils.ellipsize(s, p, w, TextUtils.TruncateAt.END).toString()
        c.drawText(line, if (centre) x + (w - p.measureText(line)) / 2 else x, base, p)
    }

    private fun icon(d: Path, x: Float, y: Float) {
        c.save(); c.translate(x - 12f, y - 12f)
        c.drawPath(d, paint { style = Paint.Style.STROKE; strokeWidth = 1.9f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0xE0FFFFFF.toInt() })
        c.restore()
    }

    companion object {
        const val CORNER = 28f
        /** Height of the wave menu, and the width of the ball's place in it. */
        const val WAVE = 86f
        const val WAVE_BALL = 92f
        private const val MAX_PIXELS = 1_100_000f

        private val SEARCH = Path().apply { addCircle(11f, 11f, 6.5f, Path.Direction.CW); moveTo(16f, 16f); lineTo(20.5f, 20.5f) }
        private val TV = Path().apply { addRoundRect(RectF(3f, 7f, 21f, 19.5f), 2.5f, 2.5f, Path.Direction.CW); moveTo(8f, 3f); lineTo(12f, 7f); lineTo(16f, 3f) }
        private val LIST = Path().apply { moveTo(7f, 4f); lineTo(17f, 4f); lineTo(17f, 20f); lineTo(12f, 16f); lineTo(7f, 20f); close() }
        private val DOWN = Path().apply { moveTo(12f, 4f); lineTo(12f, 15f); moveTo(7.5f, 11f); lineTo(12f, 15.5f); lineTo(16.5f, 11f); moveTo(5f, 20f); lineTo(19f, 20f) }

        /** Panels as wide as they can be with the outer ones still inside the card. */
        internal fun wallSize(w: Float, h: Float): Pair<Float, Float> {
            var pw = w * .24f
            while (pw > 20f && wallQuads(w, pw, 100f, 0f)[0][0] < 11f) pw -= .5f
            return pw to min((h - 46f) / 1.42f, pw * 1.72f).coerceAtLeast(40f)
        }

        /** The corners of the five panels, left to right, each joined to the one beside it. */
        internal fun wallQuads(w: Float, pw: Float, ph: Float, cy: Float): List<FloatArray> {
            val eye = w * 1.2f; val gap = pw * .035f
            // One edge of a panel on the screen: x, top, bottom.
            fun edge(x: Float, z: Float): FloatArray { val k = eye / (eye - z); return floatArrayOf(w / 2 + x * k, cy - ph / 2 * k, cy + ph / 2 * k) }
            fun quad(l: FloatArray, r: FloatArray) = floatArrayOf(l[0], l[1], r[0], r[1], r[0], r[2], l[0], l[2])
            val a1 = Math.toRadians(30.0); val a2 = Math.toRadians(56.0)
            val x0 = pw / 2 + gap; val x1 = x0 + pw * cos(a1).toFloat(); val z1 = pw * sin(a1).toFloat()
            val x2 = x1 + gap; val x3 = x2 + pw * cos(a2).toFloat(); val z3 = z1 + pw * sin(a2).toFloat()
            val right = quad(edge(x0, 0f), edge(x1, z1)); val far = quad(edge(x2, z1), edge(x3, z3))
            fun mirror(q: FloatArray) = floatArrayOf(w - q[2], q[3], w - q[0], q[1], w - q[0], q[7], w - q[2], q[5])
            return listOf(mirror(far), mirror(right), quad(edge(-pw / 2, 0f), edge(pw / 2, 0f)), right, far)
        }
    }
}
