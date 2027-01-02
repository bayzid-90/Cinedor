package com.example.ui.card

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.example.R
import com.example.ui.components.Plan
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/** What stands on a Fan Card. [id] = "CD 635 253"; [ends] = "25 Jan 2027", "Always free" or "Never ends". */
data class FanCard(val name: String, val id: String, val plan: Plan, val watched: Int, val ends: String, val photo: Bitmap? = null, val poster: Bitmap? = null)

/**
 * Draws the Fan Card as a cinema ticket. One drawing for the screen, the gallery and sharing, so all three
 * are the same. Sizes are the card's own units: [TALL] and [WIDE].
 */
class FanCardArt(context: Context, private val accent: Int) {
    private val app = context.applicationContext
    private val outfit = font(R.font.outfit)
    private val jakarta = font(R.font.plus_jakarta_sans)
    private val logo: Bitmap? by lazy { BitmapFactory.decodeResource(app.resources, R.drawable.cinedor_logo, BitmapFactory.Options().apply { inScaled = false }) }
    private lateinit var c: Canvas
    private lateinit var look: Look

    private fun font(id: Int): Typeface = runCatching { ResourcesCompat.getFont(app, id) }.getOrNull() ?: Typeface.DEFAULT

    /** One metal: its colours from corner to corner, words, big words (top, bottom), thin lines and the QR's paper. */
    private class Look(val metal: IntArray, val at: FloatArray, val ink: Int, val soft: Int, val foil: IntArray, val line: Int, val shine: Int, val paper: IntArray, val qr: Int, val holo: Boolean = false)

    private fun l(vararg v: Long) = IntArray(v.size) { v[it].toInt() }

    private fun lookOf(plan: Plan): Look = when (plan) {
        Plan.FREE -> {
            // The app's own theme colour.
            fun mix(other: Int, by: Float) = ColorUtils.blendARGB(accent, other, by)
            Look(
                intArrayOf(mix(Color.BLACK, .22f), mix(Color.BLACK, .66f), mix(Color.BLACK, .45f), mix(Color.BLACK, .78f)), floatArrayOf(0f, .38f, .62f, 1f),
                Color.WHITE, mix(Color.WHITE, .78f), intArrayOf(Color.WHITE, mix(Color.WHITE, .68f)), mix(Color.WHITE, .35f), 0x26FFFFFF, l(0xFFFFFFFF, 0xFFFFFFFF), mix(Color.BLACK, .82f)
            )
        }
        Plan.BASIC -> Look(l(0xFFF7F9FC, 0xFFB9C0CB, 0xFFE9EDF3, 0xFF98A0AD, 0xFFCCD2DA), floatArrayOf(0f, .32f, .52f, .8f, 1f),
            0xFF1D2129.toInt(), 0xFF3F4653.toInt(), l(0xFF3A404B, 0xFF14171D), 0xFF5B6370.toInt(), 0xB0FFFFFF.toInt(), l(0xFFFFFFFF, 0xFFFFFFFF), 0xFF14171D.toInt())
        Plan.PRO -> Look(l(0xFF36343A, 0xFF131316, 0xFF29282D, 0xFF09090B), floatArrayOf(0f, .36f, .6f, 1f),
            0xFFF3DCA4.toInt(), 0xFFD8C390.toInt(), l(0xFFFFF3C9, 0xFFD9A233), 0xFFD9A441.toInt(), 0x24FFFFFF, l(0xFFFFF3C9, 0xFFF0C75E), 0xFF17130A.toInt())
        Plan.PRO_MAX -> Look(l(0xFFDFF3FF, 0xFF9FB6FF, 0xFFE9DCFF, 0xFFB7ECFF, 0xFF8F9BF5, 0xFFF3F7FF, 0xFFA5C8FF, 0xFFDFF3FF), floatArrayOf(0f, .14f, .28f, .43f, .57f, .71f, .86f, 1f),
            0xFF161A48.toInt(), 0xFF2F3570.toInt(), l(0xFF3B3FAE, 0xFF14174D), 0xFFFFFFFF.toInt(), 0xB0FFFFFF.toInt(), l(0xFFFFFFFF, 0xFFFFFFFF), 0xFF14174D.toInt(), holo = true)
        Plan.LIFETIME -> Look(l(0xFFFFF1BE, 0xFFE3A92F, 0xFFFFE08A, 0xFFB67A17, 0xFFEFC257), floatArrayOf(0f, .3f, .52f, .82f, 1f),
            0xFF38240A.toInt(), 0xFF573A10.toInt(), l(0xFF5D3C0C, 0xFF2A1903), 0xFF7C5312.toInt(), 0xA0FFFBE6.toInt(), l(0xFFFFF6DA, 0xFFFFF6DA), 0xFF2A1903.toInt())
    }

    /** [px] = the picture's width in pixels. */
    fun draw(card: FanCard, wide: Boolean, px: Int): Bitmap {
        val size = if (wide) WIDE else TALL
        val b = Bitmap.createBitmap(px, (px * size.height() / size.width()).toInt(), Bitmap.Config.ARGB_8888)
        val k = px / size.width()
        c = Canvas(b).apply { scale(k, k) }
        look = lookOf(card.plan)
        val r = RectF(size)
        val ticket = Path().apply {
            addRoundRect(r, 24f, 24f, Path.Direction.CW)
            val bite = Path()
            if (wide) { bite.addCircle(WIDE_CUT, 0f, 9f, Path.Direction.CW); bite.addCircle(WIDE_CUT, r.bottom, 9f, Path.Direction.CW) }
            else { bite.addCircle(0f, TALL_CUT, 15f, Path.Direction.CW); bite.addCircle(r.right, TALL_CUT, 15f, Path.Direction.CW) }
            op(bite, Path.Op.DIFFERENCE)
        }
        c.save(); c.clipPath(ticket)
        metal(r)
        if (wide) wide(card) else tall(card)
        c.restore()
        // A clip leaves rough edges; the same shape drawn once more makes them smooth.
        val smooth = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(smooth).apply { scale(k, k); drawPath(ticket, paint { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(1 / k, 1 / k) }) } }) }
        b.recycle()
        return smooth
    }

    // ------------------------------------------------------------------ the two shapes

    private fun tall(f: FanCard) {
        brand(24f, 24f, 28f, 15f)
        text("FAN CARD", 292f, 43f, 11f, look.soft, jakarta, Paint.Align.RIGHT, spacing = .13f)
        photo(f, 159f, 146f, 58f, 4f)
        text(f.name, 159f, 238f, 21f, look.ink, align = Paint.Align.CENTER, max = 262f)
        text(f.plan.label, 159f, 300f, 50f, 0, align = Paint.Align.CENTER, foil = true)
        cut(24f, TALL_CUT, 294f, TALL_CUT)
        text("${f.watched}", 32f, 407f, 40f, look.ink, max = 118f)
        text(if (f.watched == 1) "movie watched" else "movies watched", 32f, 427f, 13f, look.soft, jakarta)
        text(f.ends, 32f, 465f, 17f, look.ink, max = 122f)
        text(if (f.plan == Plan.FREE || f.plan == Plan.LIFETIME) "your plan" else "valid until", 32f, 484f, 13f, look.soft, jakarta)
        qr(f.id, RectF(162f, 374f, 290f, 502f), 14f)
        text(f.id, 159f, 535f, 19f, look.ink, align = Paint.Align.CENTER, spacing = .2f)
        rim(TALL)
    }

    private fun wide(f: FanCard) {
        val pic = RectF(116f, 0f, WIDE_CUT, WIDE.bottom)
        f.poster?.let { p ->
            val n = c.saveLayer(pic, null)
            c.drawRect(pic, paint { shader = fit(p, pic, .22f) })
            c.drawRect(pic, paint { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN); shader = LinearGradient(pic.left, 0f, pic.left + 112f, 0f, 0, Color.BLACK, Shader.TileMode.CLAMP) })
            c.restoreToCount(n)
        }
        shine(WIDE)
        brand(17f, 15f, 20f, 11.5f)
        // Words that reach over the poster keep a soft edge of the card's own colour.
        val glow = if (f.poster == null) 0 else look.metal[if (f.plan == Plan.PRO || f.plan == Plan.FREE) 1 else 0]
        text(f.plan.label, 17f, 93f, 40f, 0, foil = true, glow = glow)
        if (f.poster == null) {
            text(f.name, 67f, 151f, 15f, look.ink, max = 122f)
            text(f.id, 67f, 169f, 13f, look.soft, spacing = .1f)
        } else {
            // Name and number on dark glass: they can be read on any film's picture.
            val right = 67f + maxOf(text(f.name, 67f, 151f, 15f, 0, max = 122f), text(f.id, 67f, 169f, 13f, 0, spacing = .1f)) + 13f
            val glass = Path().apply { addRoundRect(RectF(0f, 124f, right, WIDE.bottom), floatArrayOf(0f, 0f, 14f, 14f, 0f, 0f, 0f, 0f), Path.Direction.CW) }
            c.drawPath(glass, paint { shader = LinearGradient(0f, 124f, 0f, WIDE.bottom, ColorUtils.setAlphaComponent(look.qr, 158), ColorUtils.setAlphaComponent(look.qr, 200), Shader.TileMode.CLAMP) })
            c.drawPath(glass, paint { style = Paint.Style.STROKE; strokeWidth = .8f; color = 0x33FFFFFF })
            text(f.name, 67f, 151f, 15f, Color.WHITE, max = 122f)
            text(f.id, 67f, 169f, 13f, if (f.plan == Plan.PRO || f.plan == Plan.LIFETIME) 0xFFF6DFA0.toInt() else 0xFFE3E7F2.toInt(), spacing = .1f)
        }
        photo(f, 38f, 154f, 21f, 2f)
        cut(WIDE_CUT, 14f, WIDE_CUT, WIDE.bottom - 14f)
        val x = (WIDE_CUT + WIDE.right) / 2
        text("${f.watched}", x, 44f, 30f, look.ink, align = Paint.Align.CENTER, max = 80f)
        text(if (f.watched == 1) "movie watched" else "movies watched", x, 58f, 10f, look.soft, jakarta, Paint.Align.CENTER)
        qr(f.id, RectF(x - 39f, 68f, x + 39f, 146f), 9f)
        text(f.ends, x, 168f, 12f, look.ink, align = Paint.Align.CENTER, max = 88f)
        rim(WIDE)
    }

    // ------------------------------------------------------------------ parts

    private fun metal(r: RectF) {
        c.drawRect(r, paint {
            shader = if (look.holo) SweepGradient(r.width() * .62f, r.height() * .34f, look.metal, look.at)
            else LinearGradient(0f, 0f, r.width(), r.height(), look.metal, look.at, Shader.TileMode.CLAMP)
        })
        // Brushed: hair-thin lines.
        val hair = paint { color = 0x0DFFFFFF; strokeWidth = 1f }
        var x = 0f
        while (x < r.right) { c.drawLine(x, 0f, x, r.bottom, hair); x += 3f }
        if (r == TALL) shine(r)
    }

    /** Light falling across the card. */
    private fun shine(r: RectF) = c.drawRect(r, paint {
        val clear = look.shine and 0xFFFFFF
        shader = LinearGradient(0f, r.height() * .1f, r.width(), r.height() * .9f, intArrayOf(clear, clear, look.shine, clear, clear, ColorUtils.setAlphaComponent(look.shine, Color.alpha(look.shine) / 2), clear),
            floatArrayOf(0f, .3f, .44f, .54f, .66f, .72f, .8f), Shader.TileMode.CLAMP)
    })

    private fun rim(r: RectF) {
        val i = if (r == TALL) 9f else 6f
        c.drawRoundRect(RectF(r.left + i, r.top + i, r.right - i, r.bottom - i), 24f - i, 24f - i, paint { style = Paint.Style.STROKE; strokeWidth = 1f; color = ColorUtils.setAlphaComponent(look.line, 140) })
    }

    private fun cut(x1: Float, y1: Float, x2: Float, y2: Float) =
        c.drawLine(x1, y1, x2, y2, paint { color = ColorUtils.setAlphaComponent(look.line, 210); strokeWidth = 2.4f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; pathEffect = DashPathEffect(floatArrayOf(.1f, 5.4f), 0f) })

    private fun brand(x: Float, y: Float, size: Float, letters: Float) {
        logo?.let { c.drawBitmap(it, null, RectF(x, y, x + size * it.width / it.height, y + size), paint { }) }
        text("CINEDOR", x + size + size * .3f, y + size / 2 + letters * .36f, letters, look.ink, spacing = .19f)
    }

    private fun photo(f: FanCard, x: Float, y: Float, r: Float, ring: Float) {
        c.drawCircle(x, y, r + ring * .5f, paint { shader = LinearGradient(0f, y - r, 0f, y + r, look.foil[0], look.foil[1], Shader.TileMode.CLAMP) })
        val inner = r - ring * .5f
        val box = RectF(x - inner, y - inner, x + inner, y + inner)
        if (f.photo != null) c.drawCircle(x, y, inner, paint { shader = fit(f.photo, box, .5f) })
        else {
            c.drawCircle(x, y, inner, paint { shader = LinearGradient(0f, box.top, 0f, box.bottom, ColorUtils.blendARGB(accent, Color.WHITE, .12f), ColorUtils.blendARGB(accent, Color.BLACK, .45f), Shader.TileMode.CLAMP) })
            text(f.name.trim().firstOrNull()?.uppercase() ?: "C", x, y + inner * .34f, inner * .95f, Color.WHITE, align = Paint.Align.CENTER)
        }
    }

    /** Fills [r] with the picture; [y] = which part of a tall one stays, from the top (0) to the bottom (1). */
    private fun fit(b: Bitmap, r: RectF, y: Float): BitmapShader {
        val k = maxOf(r.width() / b.width, r.height() / b.height)
        return BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate(r.left + (r.width() - b.width * k) / 2, r.top + (r.height() - b.height * k) * y) })
        }
    }

    private fun qr(id: String, r: RectF, corner: Float) {
        c.drawRoundRect(r, corner, corner, paint { shader = LinearGradient(r.left, r.top, r.right, r.bottom, look.paper[0], look.paper[1], Shader.TileMode.CLAMP) })
        val m = Encoder.encode(link(id), ErrorCorrectionLevel.M, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).matrix
        // Two empty cells around it, as scanners like it.
        val cell = r.width() / (m.width + 5f)
        val dark = Path()
        for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y).toInt() == 1) {
            val l = r.left + (x + 2.5f) * cell; val t = r.top + (y + 2.5f) * cell
            dark.addRect(l, t, l + cell * 1.03f, t + cell * 1.03f, Path.Direction.CW)
        }
        c.drawPath(dark, paint { color = look.qr })
    }

    /** Gives the width of the words; without a colour they are only measured. */
    private fun text(s: String, x: Float, y: Float, size: Float, ink: Int, face: Typeface = outfit, align: Paint.Align = Paint.Align.LEFT, spacing: Float = 0f, max: Float = 0f, foil: Boolean = false, glow: Int = 0): Float {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = face; textSize = size; textAlign = align; letterSpacing = spacing; color = if (foil) Color.BLACK else ink
        }
        // A long name gets smaller first and is cut only when that isn't enough.
        if (max > 0) while (p.textSize > size * .7f && p.measureText(s) > max) p.textSize -= .5f
        val line = if (max > 0) TextUtils.ellipsize(s, p, max, TextUtils.TruncateAt.END).toString() else s
        if (glow != 0) c.drawText(line, x, y, TextPaint(p).apply { color = ColorUtils.setAlphaComponent(glow, 200); setShadowLayer(size * .3f, 0f, 0f, glow); style = Paint.Style.FILL })
        if (foil) p.shader = LinearGradient(0f, y - size * .75f, 0f, y + size * .1f, look.foil[0], look.foil[1], Shader.TileMode.CLAMP)
        if (ink != 0 || foil) c.drawText(line, x, y, p)
        return p.measureText(line)
    }

    private fun paint(set: Paint.() -> Unit) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply(set)

    companion object {
        val TALL = RectF(0f, 0f, 318f, 560f)
        val WIDE = RectF(0f, 0f, 360f, 188f)
        private const val TALL_CUT = 352f
        private const val WIDE_CUT = 262f

        /** What the QR code opens. Saved and printed cards keep it for good, so it must never change. */
        fun link(id: String) = "https://cinedor.vercel.app/?card=" + id.filter { it.isDigit() }
    }
}
