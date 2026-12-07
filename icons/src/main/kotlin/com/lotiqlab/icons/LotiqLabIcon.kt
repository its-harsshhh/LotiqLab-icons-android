package com.lotiqlab.icons

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.Paint as GraphicsPaint
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlin.math.floor
import kotlin.math.min

enum class LotiqLabMotion { Light, Strong }

/**
 * - Auto: two-state icons follow `on` (or switch on tap), loaders loop, the rest play on tap and hover;
 * - Hover, Tap, Loop, Once (when it appears), None (play from [LotiqLabIconState.play]).
 */
enum class LotiqLabTrigger { Auto, Hover, Tap, Loop, Once, None }

/**
 * A LotiqLab animated icon.
 *
 * ```kotlin
 * LotiqLabIcon(name = "bell", modifier = Modifier.size(24.dp))           // plays on tap and hover
 * LotiqLabIcon(name = "bell", style = LotiqLabIconStyle.Duotone, weight = 1.5f, color = Color(0xFFF97316))
 * LotiqLabIcon(name = "check", on = done)                                 // two states: switches when `on` changes
 * ```
 *
 * Add icons with `npx lotiqlab add bell`: it writes `assets/lotiqlab/bell.lqi`.
 */
@Composable
fun LotiqLabIcon(
    name: String,
    modifier: Modifier = Modifier,
    on: Boolean? = null,
    style: LotiqLabIconStyle = LotiqLabIconStyle.Outline,
    weight: Float = 2f,
    color: Color = Color.Unspecified,
    motion: LotiqLabMotion = LotiqLabMotion.Light,
    trigger: LotiqLabTrigger = LotiqLabTrigger.Auto,
    contentDescription: String? = null,
    state: LotiqLabIconState = rememberLotiqLabIconState(),
) {
    val context = LocalContext.current
    val doc = remember(name) { LqiAssets.load(context, name) }
    LotiqLabIcon(doc, modifier, on, style, weight, color, motion, trigger, contentDescription, state)
}

/** An icon from a document you loaded yourself ([LqiDocument.parse]). */
@Composable
fun LotiqLabIcon(
    document: LqiDocument,
    modifier: Modifier = Modifier,
    on: Boolean? = null,
    style: LotiqLabIconStyle = LotiqLabIconStyle.Outline,
    weight: Float = 2f,
    color: Color = Color.Unspecified,
    motion: LotiqLabMotion = LotiqLabMotion.Light,
    trigger: LotiqLabTrigger = LotiqLabTrigger.Auto,
    contentDescription: String? = null,
    state: LotiqLabIconState = rememberLotiqLabIconState(),
) {
    val context = LocalContext.current
    val still = remember { reducedMotion(context) }
    val m = if (motion == LotiqLabMotion.Strong) document.strong else document.light
    val resolved = when {
        trigger != LotiqLabTrigger.Auto -> trigger
        document.isTwoState -> if (on == null) LotiqLabTrigger.Tap else LotiqLabTrigger.None
        m.play.loop -> LotiqLabTrigger.Loop
        else -> LotiqLabTrigger.Hover
    }
    state.bind(document, m, on ?: state.on, still)
    LaunchedEffect(on) { if (on != null) state.switchTo(on, animated = !still) }
    LaunchedEffect(document, motion, resolved) {
        if (resolved == LotiqLabTrigger.Loop && !still) state.loopForever()
        if (resolved == LotiqLabTrigger.Once && !still) state.playOnce()
    }
    // One frame per display refresh while something moves; nothing while it rests.
    LaunchedEffect(state.ticking) {
        while (state.ticking) {
            withFrameNanos { state.now = it / 1e9 }
            state.settleIfDone()
        }
    }
    val look = remember(style, weight) { LookValues(style, weight.toDouble()) }
    val paint = if (color == Color.Unspecified) Color.Black else color
    val label = contentDescription ?: document.label

    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics {
                this.contentDescription = label
                role = Role.Image
            }
            .pointerInput(resolved, still) {
                awaitEachGesture {
                    val e = awaitPointerEvent()
                    when (e.type) {
                        PointerEventType.Enter -> if (resolved == LotiqLabTrigger.Hover && !still) state.startHoverLoop()
                        PointerEventType.Exit -> if (resolved == LotiqLabTrigger.Hover) state.stopHoverLoop()
                        PointerEventType.Press -> when (resolved) {
                            // Not consumed: a clickable around the icon still gets the tap.
                            LotiqLabTrigger.Hover -> if (!still) state.playOnce()
                            LotiqLabTrigger.Tap -> state.tap(animated = !still)
                            else -> Unit
                        }
                        else -> Unit
                    }
                }
            },
    ) {
        val (anim, frame) = state.frame()
        LqiDraw.render(this, evaluate(anim, frame, look), document.size, paint)
    }
}

private fun reducedMotion(context: Context) =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

@Composable
fun rememberLotiqLabIconState() = remember { LotiqLabIconState() }

/** Which frame of which animation an icon shows, over time. Call [play] to play it from code. */
@Stable
class LotiqLabIconState internal constructor() {
    internal var ticking by mutableStateOf(false)
    internal var now by mutableDoubleStateOf(0.0)
    internal var on by mutableStateOf(false)
        private set

    private var doc: LqiDocument? = null
    private var motion: Motion? = null
    private var still = false

    private sealed class Mode {
        data object Rest : Mode()
        class Once(val anim: Anim, val start: Double) : Mode()
        class Hover(val start: Double, val until: Double?) : Mode()
        class Forever(val start: Double) : Mode()
    }
    private var mode: Mode by mutableStateOf(Mode.Rest)
    private val beat = 0.26

    internal fun bind(d: LqiDocument, m: Motion, initialOn: Boolean, reduce: Boolean) {
        if (doc !== d || motion !== m) {
            doc = d
            motion = m
            on = initialOn
            mode = Mode.Rest
            ticking = false
        }
        still = reduce
    }

    private val clock get() = System.nanoTime() / 1e9
    private val fps get() = doc?.fps ?: 60.0
    private val shown: Anim
        get() {
            val m = motion!!
            return if (doc?.isTwoState == true) (if (on) m.play else m.back ?: m.play) else m.play
        }

    internal fun frame(): Pair<Anim, Double> {
        val base = shown
        val t = if (ticking) now else clock
        return when (val md = mode) {
            Mode.Rest -> base to base.rest
            is Mode.Once -> {
                val f = (t - md.start) * fps
                if (f < md.anim.end) md.anim to maxOf(0.0, f) else md.anim to md.anim.rest
            }
            is Mode.Forever -> base to ((t - md.start) * fps) % base.frames
            is Mode.Hover -> {
                if (md.until != null && t >= md.until) base to base.rest else {
                    val cycle = base.end / fps + beat
                    val c = (t - md.start) % cycle
                    base to (if (c * fps < base.end) c * fps else base.rest)
                }
            }
        }
    }

    private fun settle() {
        mode = Mode.Rest
        ticking = false
    }

    /** Ends a run that has finished, so the frame loop stops (called between frames, never while drawing). */
    internal fun settleIfDone() {
        when (val md = mode) {
            is Mode.Once -> if ((now - md.start) * fps >= md.anim.end) settle()
            is Mode.Hover -> if (md.until != null && now >= md.until) settle()
            else -> Unit
        }
    }

    /** Plays the motion once; two-state icons switch. */
    fun play() = tap(animated = !still)

    internal fun playOnce() {
        if (doc?.isTwoState == true) return switchTo(!on, true)
        if (mode is Mode.Hover) return
        mode = Mode.Once(shown, clock)
        now = clock
        ticking = true
    }

    internal fun loopForever() {
        mode = Mode.Forever(clock)
        now = clock
        ticking = true
    }

    internal fun startHoverLoop() {
        val md = mode
        mode = if (md is Mode.Hover) Mode.Hover(md.start, null) else Mode.Hover(clock, null)
        now = clock
        ticking = true
    }

    internal fun stopHoverLoop() {
        val md = mode as? Mode.Hover ?: return
        if (md.until != null) return
        // Let the cycle in progress finish, so the icon settles instead of snapping.
        val cycle = shown.end / fps + beat
        val n = floor((clock - md.start) / cycle)
        mode = Mode.Hover(md.start, maxOf(clock, md.start + n * cycle + shown.end / fps))
    }

    internal fun tap(animated: Boolean) {
        if (doc?.isTwoState == true) switchTo(!on, animated) else if (animated) playOnce()
    }

    internal fun switchTo(next: Boolean, animated: Boolean) {
        val m = motion
        if (doc?.isTwoState != true || next == on || m == null) {
            on = next
            return
        }
        on = next
        val a = if (next) m.play else m.back
        if (!animated || a == null) return settle()
        mode = Mode.Once(a, clock)
        now = clock
        ticking = true
    }
}

/** Reads and caches icons from `assets/lotiqlab/<name>.lqi`. */
object LqiAssets {
    private val cache = HashMap<String, LqiDocument>()

    @Synchronized
    fun load(context: Context, name: String): LqiDocument = cache.getOrPut(name) {
        val text = try {
            context.assets.open("lotiqlab/$name.lqi").bufferedReader().use { it.readText() }
        } catch (e: java.io.IOException) {
            throw IllegalArgumentException("No icon called \"$name\" in assets/lotiqlab. Add it with: npx lotiqlab add $name", e)
        }
        LqiDocument.parse(text)
    }
}

/** Draws a frame into a Compose DrawScope, in one color. */
internal object LqiDraw {
    fun path(v: DoubleArray, closed: Boolean): Path {
        val p = Path()
        val n = v.size / 6
        if (n == 0) return p
        p.moveTo(v[0].toFloat(), v[1].toFloat())
        fun seg(a: Int, b: Int) = p.cubicTo(
            (v[6 * a] + v[6 * a + 4]).toFloat(), (v[6 * a + 1] + v[6 * a + 5]).toFloat(),
            (v[6 * b] + v[6 * b + 2]).toFloat(), (v[6 * b + 1] + v[6 * b + 3]).toFloat(),
            v[6 * b].toFloat(), v[6 * b + 1].toFloat(),
        )
        for (k in 1 until n) seg(k - 1, k)
        if (closed) {
            seg(n - 1, 0)
            p.close()
        }
        return p
    }

    /** The visible part of a path for a trim; past the end it wraps to the start (two pieces). */
    fun trimmed(d: DrawPath, trim: TrimSpan?): Path {
        val base = path(d.v, d.closed)
        if (trim == null) return base
        val len = min(1.0, trim.to - trim.from)
        if (len <= 1e-6) return Path()
        if (len >= 1 - 1e-6) return base
        val measure = PathMeasure().apply { setPath(base, false) }
        val total = measure.length
        val a = trim.from - floor(trim.from)
        val b = a + len
        val out = Path()
        if (b <= 1) measure.getSegment((a * total).toFloat(), (b * total).toFloat(), out, true)
        else {
            measure.getSegment((a * total).toFloat(), total, out, true)
            measure.getSegment(0f, ((b - 1) * total).toFloat(), out, true)
        }
        return out
    }

    private fun matrix(m: DoubleArray) = Matrix().apply {
        values[Matrix.ScaleX] = m[0].toFloat(); values[Matrix.SkewY] = m[1].toFloat()
        values[Matrix.SkewX] = m[2].toFloat(); values[Matrix.ScaleY] = m[3].toFloat()
        values[Matrix.TranslateX] = m[4].toFloat(); values[Matrix.TranslateY] = m[5].toFloat()
    }

    private fun layer(scope: DrawScope, d: DrawLayer, color: Color, blend: BlendMode = BlendMode.SrcOver) = with(scope) {
        withTransform({ transform(matrix(d.matrix)) }) {
            fun body() {
                val all = Path()
                for (p in d.paths) all.addPath(trimmed(p, d.trim))
                for (p in d.paints) {
                    val style = if (p.stroke) Stroke(width = (p.width ?: 1.0).toFloat(), cap = StrokeCap.Round, join = StrokeJoin.Round) else Fill
                    drawPath(all, color, alpha = p.opacity.toFloat(), style = style, blendMode = blend)
                }
            }
            // Subtract each mask on its own: together they remove their union.
            fun masked(i: Int) {
                if (i == d.masks.size) return body()
                val m = d.masks[i]
                if (m.opacity <= 0) return masked(i + 1)
                val clip = Path().apply {
                    addRect(Rect(-1e4f, -1e4f, 1e4f, 1e4f))
                    addPath(path(m.v, true))
                    fillType = PathFillType.EvenOdd
                }
                clipPath(clip) { masked(i + 1) }
            }
            masked(0)
        }
    }

    fun render(scope: DrawScope, layers: List<DrawLayer>, artboard: Double, color: Color) = with(scope) {
        val side = min(size.width, size.height)
        translate((size.width - side) / 2, (size.height - side) / 2) {
            scale(side / artboard.toFloat(), pivot = Offset.Zero) {
                for (d in layers) {
                    val matte = d.matte
                    if (matte == null) {
                        layer(this, d, color)
                        continue
                    }
                    // Inverted alpha matte: the layer, with the matte's shape cut out of it.
                    drawIntoCanvas { canvas ->
                        canvas.saveLayer(Rect(-1e4f, -1e4f, 1e4f, 1e4f), GraphicsPaint())
                        layer(this, d, color)
                        val cut = if (matte.paints.isEmpty()) DrawLayer(matte.index, matte.matrix, matte.paths, listOf(DrawPaint(false, 1.0, null)), matte.trim, matte.masks, null) else matte
                        layer(this, cut, Color.Black, BlendMode.DstOut)
                        canvas.restore()
                    }
                }
            }
        }
    }
}
