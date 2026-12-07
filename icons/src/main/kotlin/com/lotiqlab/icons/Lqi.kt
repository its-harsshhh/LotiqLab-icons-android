package com.lotiqlab.icons

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The .lqi format (lqi/1) and its evaluator: a line-for-line port of the
 * reference player, src/engine/icons/lqi.ts (evalLqi), tested against the same
 * golden samples. Pure Kotlin, no Android types: Compose drawing is in LqiDraw.kt.
 */

/** A static value, keyframes, or a reference into the animation's pool. */
sealed class Track {
    class Value(val v: DoubleArray) : Track()
    class Keys(val keys: List<Key>) : Track()
    class Ref(val index: Int) : Track()

    /** `ease`: null = linear, empty = hold, one cubic, or one per dimension. */
    class Key(val t: Double, val v: DoubleArray, val ease: List<DoubleArray>?, val hold: Boolean)
}

class Paint(val stroke: Boolean, val style: String?, val opacity: Track?, val width: Double?, val widthIsWeight: Boolean)
class PathTrack(val d: Track, val closed: Boolean)
class Mask(val d: Track, val opacity: Track?)
class Trim(val s: Track, val e: Track, val o: Track)

class Layer(
    val parent: Int?, val ip: Double, val op: Double, val anchor: DoubleArray?,
    val p: Track?, val px: Track?, val py: Track?, val r: Track?, val scale: DoubleArray?, val o: Track?,
    val paths: List<PathTrack>, val paints: List<Paint>, val trim: Trim?, val masks: List<Mask>, val matte: Int?, val src: Boolean,
)

class Anim(val frames: Double, val end: Double, val rest: Double, val loop: Boolean, val layers: List<Layer>, val pool: List<Track>)

class Motion(val play: Anim, val back: Anim?)

/** A .lqi file: one LotiqLab icon, every motion, every look. */
class LqiDocument(val id: String, val label: String, val size: Double, val fps: Double, val states: List<String>?, val light: Motion, val strong: Motion) {
    val isTwoState get() = states != null

    companion object {
        /** Parses a .lqi file. Throws if it isn't lqi/1. */
        fun parse(json: String): LqiDocument {
            val o = JSONObject(json)
            val format = o.getString("format")
            require(format == "lqi/1") { "This .lqi file is format $format; this version of com.lotiqlab:icons reads lqi/1. Update the library." }
            val m = o.getJSONObject("motions")
            return LqiDocument(
                o.getString("id"), o.getString("label"), o.getDouble("size"), o.getDouble("fps"),
                o.optJSONArray("states")?.let { a -> List(a.length()) { a.getString(it) } },
                motion(m.getJSONObject("light")), motion(m.getJSONObject("strong")),
            )
        }

        private fun motion(o: JSONObject) = Motion(anim(o.getJSONObject("play")), o.optJSONObject("back")?.let(::anim))

        private fun anim(o: JSONObject): Anim {
            val layers = o.getJSONArray("layers")
            val pool = o.optJSONArray("pool")
            return Anim(
                o.getDouble("frames"), o.getDouble("end"), o.getDouble("rest"), o.optBoolean("loop", false),
                List(layers.length()) { layer(layers.getJSONObject(it)) },
                if (pool == null) emptyList() else List(pool.length()) { track(pool.get(it)) },
            )
        }

        private fun doubles(a: JSONArray) = DoubleArray(a.length()) { a.getDouble(it) }

        internal fun track(x: Any): Track = when (x) {
            is JSONArray -> Track.Value(doubles(x))
            is JSONObject -> if (x.has("r")) Track.Ref(x.getInt("r")) else {
                val k = x.getJSONArray("k")
                Track.Keys(List(k.length()) { i ->
                    val key = k.getJSONObject(i)
                    val e = key.opt("e")
                    val hold = e == "h"
                    val ease: List<DoubleArray>? = when {
                        e == null || hold -> null
                        e is JSONArray && e.length() > 0 && e.get(0) is JSONArray -> List(e.length()) { doubles(e.getJSONArray(it)) }
                        e is JSONArray -> listOf(doubles(e))
                        else -> null
                    }
                    Track.Key(key.getDouble("t"), doubles(key.getJSONArray("v")), ease, hold)
                })
            }
            else -> error("Bad track: $x")
        }

        private fun opt(o: JSONObject, k: String) = if (o.has(k)) track(o.get(k)) else null

        private fun layer(o: JSONObject) = Layer(
            parent = if (o.has("parent")) o.getInt("parent") else null,
            ip = o.getDouble("ip"), op = o.getDouble("op"),
            anchor = o.optJSONArray("a")?.let(::doubles),
            p = opt(o, "p"), px = opt(o, "px"), py = opt(o, "py"), r = opt(o, "r"),
            scale = o.optJSONArray("s")?.let(::doubles), o = opt(o, "o"),
            paths = o.optJSONArray("paths")?.let { a -> List(a.length()) { a.getJSONObject(it).let { p -> PathTrack(track(p.get("d")), p.getBoolean("c")) } } } ?: emptyList(),
            paints = o.optJSONArray("paints")?.let { a ->
                List(a.length()) {
                    val p = a.getJSONObject(it)
                    val w = p.opt("w")
                    Paint(p.getString("k") == "s", p.optString("style").ifEmpty { null }, opt(p, "o"), (w as? Number)?.toDouble(), w == "weight")
                }
            } ?: emptyList(),
            trim = o.optJSONObject("trim")?.let { Trim(track(it.get("s")), track(it.get("e")), track(it.get("o"))) },
            masks = o.optJSONArray("masks")?.let { a -> List(a.length()) { a.getJSONObject(it).let { m -> Mask(track(m.get("d")), opt(m, "o")) } } } ?: emptyList(),
            matte = if (o.has("matte")) o.getInt("matte") else null,
            src = o.optBoolean("src", false),
        )
    }
}

// ── Look ──────────────────────────────────────────────────────────────────────

enum class LotiqLabIconStyle { Outline, Solid, Duotone }

/** Paint opacity per style, and the width "weight" strokes use. Same rules as the web. */
class LookValues(style: LotiqLabIconStyle, weight: Double) {
    val opacity: Map<String, Double>
    val width: Double

    init {
        val w = (min(3.0, max(1.0, if (weight.isFinite()) weight else 2.0)) * 100).roundToInt() / 100.0
        val authored = w == 1.5 || w == 2.0 || w == 2.5
        val outline = style != LotiqLabIconStyle.Solid
        fun on(named: Double, regular: Boolean) = if (outline && (if (authored) w == named else regular)) 1.0 else 0.0
        opacity = mapOf(
            "outline.light" to on(1.5, false),
            "outline.regular" to on(2.0, true),
            "outline.bold" to on(2.5, false),
            "solid" to if (style == LotiqLabIconStyle.Solid) 1.0 else 0.0,
            "tint" to if (style == LotiqLabIconStyle.Duotone) 0.18 else 0.0,
        )
        width = if (authored) 2.0 else w
    }
}

// ── Easing and tracks ─────────────────────────────────────────────────────────

private fun bez(a: Double, b: Double, u: Double) = 3 * a * u * (1 - u) * (1 - u) + 3 * b * u * u * (1 - u) + u * u * u
private fun dbez(a: Double, b: Double, u: Double) = 3 * a * (1 - u) * (1 - u) + 6 * (b - a) * u * (1 - u) + 3 * (1 - b) * u * u

/** The cubic's y where its x is [x] (Newton, then bisection), like CSS cubic-bezier. */
fun ease(e: DoubleArray, x: Double): Double {
    val (x1, y1) = e[0] to e[1]
    val (x2, y2) = e[2] to e[3]
    if (x <= 0) return 0.0
    if (x >= 1) return 1.0
    if (x1 == y1 && x2 == y2) return x
    var u = x
    for (i in 0 until 8) {
        val d = dbez(x1, x2, u)
        if (abs(d) < 1e-9) break
        val nu = u - (bez(x1, x2, u) - x) / d
        if (nu < 0 || nu > 1) break
        u = nu
        if (abs(bez(x1, x2, u) - x) < 1e-12) return bez(y1, y2, u)
    }
    var lo = 0.0
    var hi = 1.0
    u = x
    for (i in 0 until 60) {
        val v = bez(x1, x2, u)
        if (abs(v - x) < 1e-12) break
        if (v < x) lo = u else hi = u
        u = (lo + hi) / 2
    }
    return bez(y1, y2, u)
}

private val LINEAR = doubleArrayOf(0.0, 0.0, 1.0, 1.0)

fun valueAt(t: Track, frame: Double, pool: List<Track>): DoubleArray = when (t) {
    is Track.Value -> t.v
    is Track.Ref -> valueAt(pool[t.index], frame, pool)
    is Track.Keys -> {
        val k = t.keys
        when {
            frame <= k[0].t -> k[0].v
            frame >= k.last().t -> k.last().v
            else -> {
                var i = 0
                while (i < k.size - 2 && frame >= k[i + 1].t) i++
                val a = k[i]
                val b = k[i + 1]
                if (a.hold) a.v else {
                    val span = b.t - a.t
                    val x = (frame - a.t) / (if (span == 0.0) 1.0 else span)
                    val eases = a.ease ?: listOf(LINEAR)
                    DoubleArray(a.v.size) { d ->
                        val p = ease(eases[min(d, eases.size - 1)], x)
                        val to = if (d < b.v.size) b.v[d] else a.v[d]
                        a.v[d] + (to - a.v[d]) * p
                    }
                }
            }
        }
    }
}

// ── Transforms and the draw list ──────────────────────────────────────────────

/** [a, b, c, d, e, f]: x' = a x + c y + e, y' = b x + d y + f. */
private fun mul(m: DoubleArray, n: DoubleArray) = doubleArrayOf(
    m[0] * n[0] + m[2] * n[1], m[1] * n[0] + m[3] * n[1], m[0] * n[2] + m[2] * n[3], m[1] * n[2] + m[3] * n[3],
    m[0] * n[4] + m[2] * n[5] + m[4], m[1] * n[4] + m[3] * n[5] + m[5],
)

private fun local(l: Layer, f: Double, pool: List<Track>): DoubleArray {
    val p = l.p?.let { valueAt(it, f, pool) } ?: doubleArrayOf(l.px?.let { valueAt(it, f, pool)[0] } ?: 0.0, l.py?.let { valueAt(it, f, pool)[0] } ?: 0.0)
    val r = (l.r?.let { valueAt(it, f, pool)[0] } ?: 0.0) * Math.PI / 180
    val sx = (l.scale?.get(0) ?: 100.0) / 100
    val sy = (l.scale?.get(1) ?: 100.0) / 100
    val ax = l.anchor?.get(0) ?: 0.0
    val ay = l.anchor?.get(1) ?: 0.0
    val c = cos(r)
    val s = sin(r)
    return mul(doubleArrayOf(c * sx, s * sx, -s * sy, c * sy, p.getOrElse(0) { 0.0 }, p.getOrElse(1) { 0.0 }), doubleArrayOf(1.0, 0.0, 0.0, 1.0, -ax, -ay))
}

fun layerMatrix(layers: List<Layer>, i: Int, f: Double, pool: List<Track>): DoubleArray {
    var m = local(layers[i], f, pool)
    var p = layers[i].parent
    var guard = 0
    while (p != null && guard < 64) {
        m = mul(local(layers[p], f, pool), m)
        p = layers[p].parent
        guard++
    }
    return m
}

class DrawPaint(val stroke: Boolean, val opacity: Double, val width: Double?)
class DrawPath(val v: DoubleArray, val closed: Boolean)
class DrawMask(val v: DoubleArray, val opacity: Double)
class TrimSpan(val from: Double, val to: Double)

class DrawLayer(
    val index: Int, val matrix: DoubleArray, val paths: List<DrawPath>, val paints: List<DrawPaint>,
    /** Visible part of every path as fractions of its length (may run past 1). Null: whole path. */
    val trim: TrimSpan?, val masks: List<DrawMask>, val matte: DrawLayer?,
)

fun trimSpan(l: Layer, f: Double, pool: List<Track>): TrimSpan? {
    val t = l.trim ?: return null
    var s = valueAt(t.s, f, pool)[0] / 100
    var e = valueAt(t.e, f, pool)[0] / 100
    if (s > e) s = e.also { e = s }
    val o = valueAt(t.o, f, pool)[0] / 360
    return TrimSpan(s + o, e + o)
}

private fun drawLayer(a: Anim, i: Int, f: Double, look: LookValues): DrawLayer? {
    val l = a.layers[i]
    val pool = a.pool
    if (f < l.ip || f >= l.op) return null
    val lo = (l.o?.let { valueAt(it, f, pool)[0] } ?: 100.0) / 100
    val paints = l.paints.mapNotNull { p ->
        val own = if (p.style != null) look.opacity[p.style] ?: 0.0 else (p.opacity?.let { valueAt(it, f, pool)[0] } ?: 100.0) / 100
        val width = if (!p.stroke) null else if (p.widthIsWeight) look.width else p.width ?: 1.0
        val paint = DrawPaint(p.stroke, lo * own, width)
        if (paint.opacity > 0 && (!p.stroke || width!! > 0)) paint else null
    }
    if (paints.isEmpty() && !l.src) return null
    return DrawLayer(
        index = i,
        matrix = layerMatrix(a.layers, i, f, pool),
        paths = l.paths.map { DrawPath(valueAt(it.d, f, pool), it.closed) },
        paints = paints,
        trim = trimSpan(l, f, pool),
        masks = l.masks.map { m -> DrawMask(valueAt(m.d, f, pool), (m.opacity?.let { valueAt(it, f, pool)[0] } ?: 100.0) / 100) },
        matte = l.matte?.let { drawLayer(a, it, f, look) },
    )
}

/** What to draw at a frame, bottom first. */
fun evaluate(a: Anim, frame: Double, look: LookValues): List<DrawLayer> {
    val f = max(0.0, min(frame, a.frames - 0.001))
    val out = ArrayList<DrawLayer>()
    for (i in a.layers.indices.reversed()) {
        if (a.layers[i].src) continue
        val d = drawLayer(a, i, f, look)
        if (d != null && d.paints.isNotEmpty()) out.add(d)
    }
    return out
}
