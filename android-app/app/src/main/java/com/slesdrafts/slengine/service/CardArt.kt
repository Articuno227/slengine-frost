package com.slesdrafts.slengine.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.BrawlerRole
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The pictures of the trading cards: a figure behind black glass, its class behind it: engraved, as splinters of
 * foil, as a gemstone or as gold ([CardLevel]).
 * Everything that does not change with the angle is worked out once per card, next to the main thread.
 * The same steps as in CardArt.swift.
 */
internal object CardArt {
    /** Size of a kind of card, height of its horizon, where the symbols of the classes stand (centre, size). */
    enum class Kind(val w: Float, val h: Float, val radius: Float, val horizon: Float, val e: Float, val symbols: List<FloatArray>) {
        BIG(122f, 184f, 9f, 107f, 1f, listOf(floatArrayOf(60f, 55f, 150f))),
        BIG_DUO(176f, 184f, 9f, 107f, 1f, listOf(floatArrayOf(34f, 52f, 128f), floatArrayOf(142f, 52f, 128f))),
        SMALL(57f, 88f, 6f, 61f, .55f, listOf(floatArrayOf(28.5f, 31f, 74f))),
        SMALL_DUO(68f, 63f, 6f, 41f, .55f, listOf(floatArrayOf(14f, 21f, 52f), floatArrayOf(54f, 21f, 52f)));

        /** Without the number the picture is higher. */
        fun horizon(bare: Boolean) = if (!bare) horizon else when (this) { BIG -> 124f; BIG_DUO -> 117f; SMALL -> 77f; SMALL_DUO -> 52f }
    }

    /** Figure with its light from the left and from the right, and its reflection. All with [EDGE] around them. */
    class Figure(val body: Bitmap, val left: Bitmap, val right: Bitmap, val under: Bitmap)

    const val EDGE = 8f
    /** One picture in a sheet; the symbol stands in its middle and is 150 wide there. */
    const val FOIL = 136f
    /** The light along a figure in front of gold. */
    const val GOLD = 0xFFD79A3C.toInt()

    /** Tests wait for the pictures. */
    var direct = false
    private val worker by lazy { Executors.newSingleThreadExecutor { Thread(it, "cards").apply { priority = Thread.MIN_PRIORITY + 1 } } }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    /** By memory: the game runs next to it. */
    private class Shelf<T : Any>(kb: Int, val parts: (T) -> List<Bitmap>) : LruCache<String, T>(kb) {
        override fun sizeOf(key: String, value: T) = parts(value).sumOf { it.byteCount } / 1024
    }
    private val figures = Shelf<Figure>(12 * 1024) { listOf(it.body, it.left, it.right, it.under) }
    private val foils = Shelf<List<Bitmap>>(8 * 1024) { it }
    private val rims = HashMap<String, Bitmap?>()
    private val busy = HashSet<String>()
    private var heads: JSONObject? = null

    /** What is there already; otherwise it is made and [ready] is called. Main thread. */
    private fun <T : Any> get(shelf: Shelf<T>, key: String, ready: () -> Unit, make: () -> T?): T? {
        shelf.get(key)?.let { return it }
        if (direct) return make()?.also { shelf.put(key, it) }
        if (!busy.add(key)) return null
        worker.execute {
            val made = runCatching(make).getOrNull()
            main.post { busy.remove(key); if (made != null) { shelf.put(key, made); ready() } }
        }
        return null
    }

    fun forget() {
        figures.evictAll()
        foils.evictAll()
    }

    /** The ground edge of the glass under two lamps ("a", "b"), white; "c", "d": the wide edge of a gold card. */
    fun rim(context: Context, kind: Kind, lamp: String): Bitmap? = rims.getOrPut("$kind $lamp") {
        runCatching { context.assets.open("karten/kante_${kind.name.lowercase()}_$lamp.webp").use { BitmapFactory.decodeStream(it) } }.getOrNull()
    }

    /** The class behind the figure, under several lights. Two pictures for the engraving, one for each side of its light. */
    fun symbol(context: Context, level: CardLevel, role: BrawlerRole, tint: Int, small: Boolean, ready: () -> Unit): List<Bitmap>? {
        val name = if (role == BrawlerRole.ANTI_TANK) "antitank" else role.name.lowercase()
        return when (level) {
            CardLevel.WEAK -> sheet(context, "rauch_$name", 2, small, null, ready)
            CardLevel.SOLID -> sheet(context, name, 7, small, tint, ready)
            CardLevel.STRONG -> sheet(context, "stein_$name", 5, small, tint, ready)
            CardLevel.TOP -> sheet(context, "gold_$name", 5, small, null, ready)
        }
    }

    /** Splinters of foil over the whole card, behind the gold. */
    fun splinters(context: Context, tint: Int, small: Boolean, ready: () -> Unit) = sheet(context, "voll", 5, small, tint, ready)

    private fun sheet(context: Context, name: String, frames: Int, small: Boolean, tint: Int?, ready: () -> Unit): List<Bitmap>? = get(foils, "$name $tint $small", ready) {
        val sheet = context.assets.open("karten/$name.webp").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = if (small) 2 else 1 }) } ?: return@get null
        val w = sheet.width / frames
        val h = sheet.height
        val stone = name.startsWith("stein")
        val foil = if (tint == null || stone) null else ramp(tint)
        val px = IntArray(w * h)
        List(frames) { n ->
            if (tint == null) return@List Bitmap.createBitmap(sheet, n * w, 0, w, h)
            val colors = foil ?: gem(tint, if (n % 2 == 0) 13f else -13f)
            sheet.getPixels(px, 0, w, n * w, 0, w, h)
            for (i in px.indices) px[i] = colors[Color.green(px[i])]
            Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }
    }

    /** [pictures]: the brawlers of the card with their full-body figures. [k]: pixels per layout unit. */
    fun figure(context: Context, kind: Kind, pictures: List<Triple<String, Bitmap, Int>>, k: Float, level: CardLevel = CardLevel.SOLID, bare: Boolean = false, ready: () -> Unit): Figure? =
        get(figures, "$kind $k $level $bare " + pictures.joinToString { "${it.first} ${it.third} ${it.second.width}" }, ready) {
            val w = ((kind.w + 2 * EDGE) * k).roundToInt()
            val hz = kind.horizon(bare)
            val h = ((hz + EDGE) * k).roundToInt()
            var all: Layers? = null
            pictures.forEachIndexed { i, (key, bmp, tint) ->
                val at = place(context, kind, key, i, bmp.width.toFloat() / bmp.height, hz, if (level == CardLevel.TOP) .86f else if (level == CardLevel.STRONG) .88f else 1f)
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(b).apply { scale(k, k); translate(EDGE, EDGE) }.drawBitmap(smaller(bmp, at.width() * k), null, at, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
                val one = carve(px, w, h, k, kind.e, if (level == CardLevel.TOP) GOLD else tint, if (i == 0) null else (kind.w * .45f + EDGE) * k to (kind.w * .51f + EDGE) * k)
                all = all?.also { stack(it, one) } ?: one
            }
            val a = all ?: return@get null
            val deep = ((kind.h - hz) * .62f * k).toInt()
            fun picture(px: IntArray, high: Int) = Bitmap.createBitmap(px, w, high, Bitmap.Config.ARGB_8888)
            Figure(picture(a.body, h), picture(a.left, h), picture(a.right, h), picture(mirror(a.body, w, h, deep), deep))
        }

    /** Halves a large picture first, otherwise its edges become jagged. */
    private fun smaller(b: Bitmap, w: Float): Bitmap {
        var out = b
        while (out.width > w * 2) out = Bitmap.createScaledBitmap(out, out.width / 2, out.height / 2, true)
        return out
    }

    /** The head as large as its field allows, the chin just above the horizon [hz]; [zoom] makes it smaller. */
    private fun place(context: Context, kind: Kind, key: String, n: Int, ratio: Float, hz: Float, zoom: Float): RectF {
        val table = heads ?: JSONObject(context.assets.open("karten/koepfe.json").use { it.readBytes().toString(Charsets.UTF_8) }).also { heads = it }
        val id = BrawlerCatalog.info(key)?.brawlifyId?.toString() ?: ""
        val duo = kind == Kind.BIG_DUO || kind == Kind.SMALL_DUO
        val a = (if (duo) table.getJSONObject("g").optJSONArray(id) else null) ?: table.getJSONObject("k").optJSONArray(id)
        val b = if (a == null) floatArrayOf(.12f, 0f, .88f, .5f) else FloatArray(4) { a.getDouble(it).toFloat() }
        // Middle, top, bottom, width of the field.
        val f = when (kind) {
            Kind.BIG -> floatArrayOf(61f, 6.5f, hz - 7, 97f)
            Kind.SMALL -> floatArrayOf(28.5f, 4f, hz - 3, 49f)
            Kind.BIG_DUO -> if (n == 0) floatArrayOf(45f, 14f, hz - 7, 76f) else floatArrayOf(128f, 9f, hz - 13, 80f)
            Kind.SMALL_DUO -> floatArrayOf(if (n == 0) 18.5f else 49.5f, 4f, hz - 1, 33f)
        }
        val full = min((f[2] - f[1]) / (b[3] - b[1]), f[3] / ((b[2] - b[0]) * ratio))
        val free = f[2] - f[1] - (b[3] - b[1]) * full
        val h = full * zoom
        val w = h * ratio
        val x = f[0] - (b[0] + b[2]) / 2 * w
        val y = f[2] - free * .38f - b[3] * h
        return RectF(x, y, x + w, y + h)
    }

    // ── Pixels ──

    private class Layers(val body: IntArray, val left: IntArray, val right: IntArray)

    /** Cleans the edge of a cut-out figure, lets its body sink into the dark and finds the light along its edges. */
    private fun carve(px: IntArray, w: Int, h: Int, k: Float, e: Float, tint: Int, fade: Pair<Float, Float>?): Layers {
        val n = w * h
        val a = FloatArray(n) { val v = (px[it] ushr 24) / 255f; if (v < .463f) v * max(0f, (v - .275f) / .188f) else v }
        val near = blur(a, w, h, max(1, (1.1f * k * e).roundToInt()))
        // Loose threads around the figure: hardly anything beside them.
        for (i in 0 until n) a[i] *= ((near[i] - .24f) / .12f).coerceIn(0f, 1f)
        val wide = blur(a, w, h, max(1, (2.6f * k * e).roundToInt()))
        val body = IntArray(n)
        val lights = Array(2) { IntArray(n) }
        val hz = h.toFloat() // the picture ends at the horizon
        val top = EDGE * k
        val (_, c0, h0) = lch(tint)
        val pale = c0 < .09f
        val c = if (pale) .05f else c0.coerceIn(.11f, .19f)
        val glow = rgb(if (pale) .80f else .70f, c, h0)
        val rim = rgb(.90f, min(c * .75f, .12f), h0)
        val bright = rgb(.975f, .012f, h0)
        fun at(m: FloatArray, x: Int, y: Int) = if (x < 0 || y < 0 || x >= w || y >= h) 0f else m[y * w + x]
        fun off(v: Float) = v.roundToInt()
        for (y in 0 until h) {
            val t = ((y - top) / (hz - top)).coerceIn(0f, 1f)
            val deep = ((t - .66f) / .34f).coerceIn(0f, 1f)
            val dark = if (deep < .6f) deep / .6f * .22f else .22f + (deep - .6f) / .4f * .40f
            val on = 1f - .75f * ((t - .5f) * 2f).coerceIn(0f, 1f)
            for (x in 0 until w) {
                val i = y * w + x
                if (a[i] <= 0f) continue
                val side = if (fade == null) 1f else ((x - fade.first) / (fade.second - fade.first)).coerceIn(0f, 1f)
                if (side <= 0f) continue
                val m = (1f - .62f * (1f - wide[i])) * (1f - dark)
                val p = px[i]
                body[i] = ((a[i] * side * 255).toInt() shl 24) or ((Color.red(p) * m).toInt() shl 16) or ((Color.green(p) * m).toInt() shl 8) or (Color.blue(p) * m).toInt()
                for (s in 0..1) {
                    val d = if (s == 0) .9f else -.9f
                    fun gone(f: FloatArray, o: Float) = 1f - at(f, x - off(d * o * e * k), y - off(.5f * o * e * k))
                    val g = gone(wide, 5.5f)
                    val r = gone(near, 1.9f)
                    val soft = .62f * g * g
                    val edge = .75f * r * r
                    val sharp = .95f * gone(a, .62f)
                    // One over the other, as one colour with one opacity.
                    val rest2 = 1f - sharp
                    val rest1 = rest2 * (1f - edge)
                    val o = sharp + rest2 * edge + rest1 * soft
                    if (o <= .004f) continue
                    fun part(j: Int) = ((bright[j] * sharp + rim[j] * rest2 * edge + glow[j] * rest1 * soft) / o).toInt().coerceIn(0, 255)
                    lights[s][i] = ((o * a[i] * on * side * 255).toInt().coerceIn(0, 255) shl 24) or (part(0) shl 16) or (part(1) shl 8) or part(2)
                }
            }
        }
        return Layers(body, lights[0], lights[1])
    }

    /** [b] stands in front of [a]. */
    private fun stack(a: Layers, b: Layers) {
        for (i in a.body.indices) {
            val f = (b.body[i] ushr 24) / 255f
            a.left[i] = over(fainter(a.left[i], 1f - f), b.left[i])
            a.right[i] = over(fainter(a.right[i], 1f - f), b.right[i])
            a.body[i] = over(a.body[i], b.body[i])
        }
    }

    private fun fainter(c: Int, f: Float) = (((c ushr 24) * f).toInt() shl 24) or (c and 0xFFFFFF)

    private fun over(a: Int, b: Int): Int {
        val fb = (b ushr 24) / 255f
        if (fb <= 0f) return a
        val fa = (a ushr 24) / 255f * (1f - fb)
        val o = fa + fb
        fun part(s: Int) = (((a shr s and 255) * fa + (b shr s and 255) * fb) / o).toInt()
        return ((o * 255).toInt() shl 24) or (part(16) shl 16) or (part(8) shl 8) or part(0)
    }

    /** The figure upside down on the glass under it, gone after a short way. */
    private fun mirror(px: IntArray, w: Int, h: Int, deep: Int) = IntArray(w * deep) { i ->
        val y = i / w
        val t = y.toFloat() / deep
        val on = if (t < .3f) .30f - t / .3f * .21f else .09f * (1f - (t - .3f) / .7f)
        if (h - 1 - y < 0) 0 else fainter(px[(h - 1 - y) * w + i % w], on)
    }

    /** Twice the mean of the neighbours, which is soft enough. */
    private fun blur(m: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        var a = m
        repeat(2) { a = lines(lines(a, w, h, r, 1, w), h, w, r, w, 1) }
        return a
    }

    private fun lines(m: FloatArray, len: Int, count: Int, r: Int, step: Int, next: Int): FloatArray {
        val out = FloatArray(m.size)
        val f = 1f / (2 * r + 1)
        for (j in 0 until count) {
            val o = j * next
            var sum = 0f
            for (i in 0 until min(r, len)) sum += m[o + i * step]
            for (i in 0 until len) {
                if (i + r < len) sum += m[o + (i + r) * step]
                if (i - r - 1 >= 0) sum -= m[o + (i - r - 1) * step]
                out[o + i * step] = sum * f
            }
        }
        return out
    }

    // ── Colours (OKLCH), so that all brawlers look equally bright ──

    private fun linear(v: Int) = (v / 255f).let { if (it <= .04045f) it / 12.92f else ((it + .055f) / 1.055f).pow(2.4f) }

    fun lch(c: Int): Triple<Float, Float, Float> {
        val r = linear(Color.red(c)); val g = linear(Color.green(c)); val b = linear(Color.blue(c))
        val l = cbrt(.41222147f * r + .53633254f * g + .05144599f * b)
        val m = cbrt(.2119035f * r + .6806995f * g + .10739696f * b)
        val s = cbrt(.08830246f * r + .28171884f * g + .6299787f * b)
        val x = 1.9779985f * l - 2.4285922f * m + .4505937f * s
        val y = .02590404f * l + .7827718f * m - .80867577f * s
        return Triple(.21045426f * l + .7936178f * m - .00407205f * s, hypot(x, y), atan2(y, x) * 180f / PI.toFloat())
    }

    /** Less colourful until the screen can show it. */
    fun rgb(l: Float, chroma: Float, hue: Float): IntArray {
        var c = chroma
        val a = hue * PI.toFloat() / 180f
        for (n in 0 until 30) {
            val x = c * cos(a); val y = c * sin(a)
            val p = (l + .39633778f * x + .21580376f * y).pow(3)
            val q = (l - .10556135f * x - .06385417f * y).pow(3)
            val s = (l - .08948418f * x - 1.2914855f * y).pow(3)
            val v = floatArrayOf(4.0767417f * p - 3.3077116f * q + .23096994f * s, -1.268438f * p + 2.6097574f * q - .3413194f * s, -.00419609f * p - .7034186f * q + 1.7076147f * s)
            if (n == 29 || v.all { it > -.002f && it < 1.002f }) return IntArray(3) { val u = v[it].coerceIn(0f, 1f); ((if (u <= .0031308f) 12.92f * u else 1.055f * u.pow(1 / 2.4f) - .055f) * 255).roundToInt().coerceIn(0, 255) }
            c *= .92f
        }
        return IntArray(3)
    }

    fun color(l: Float, c: Float, h: Float): Int = rgb(l, c, h).let { Color.rgb(it[0], it[1], it[2]) }

    /** A little brighter than in the sheet; the hue turns a little with it. A pale brawler gets silver. */
    private fun ramp(tint: Int): IntArray {
        val (_, c0, h) = lch(tint)
        val c = if (c0 < .09f) .014f else c0.coerceIn(.11f, .19f)
        return IntArray(256) {
            val l = min(.97f, cbrt(linear(it)) * 1.28f)
            color(l, c * min(1f, l / .4f) * ((1f - l) / .15f).coerceIn(0f, 1f), h + (l - .5f) * 55f)
        }
    }

    /** Colour for every brightness of a gemstone; [swing] turns the hue from light to light, that is its fire. */
    private fun gem(tint: Int, swing: Float): IntArray {
        val (_, c0, h0) = lch(tint)
        val pale = c0 < .09f
        val c = if (pale) .020f else c0.coerceIn(.12f, .20f)
        val h = if (pale) 82f else h0
        val at = floatArrayOf(0f, .10f, .28f, .54f, .78f, .93f, 1f)
        val white = intArrayOf(255, 255, 255)
        val steps = listOf(IntArray(3), rgb(.17f, c * .7f, h - 6f), rgb(.46f, c * 1.15f, h - swing * .6f), rgb(.72f, c * 1.05f, h + swing), rgb(.91f, c * .42f, h + swing), white, white)
        return IntArray(256) {
            val v = it / 255f
            var k = 1
            while (k < at.size - 1 && v > at[k]) k++
            val f = ((v - at[k - 1]) / (at[k] - at[k - 1])).coerceIn(0f, 1f)
            fun part(j: Int) = (steps[k - 1][j] + (steps[k][j] - steps[k - 1][j]) * f).toInt()
            Color.rgb(part(0), part(1), part(2))
        }
    }
}
