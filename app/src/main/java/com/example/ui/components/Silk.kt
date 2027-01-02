package com.example.ui.components

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * The one movement every page of the app opens with. The old page steps back and fades; the parts of the new
 * one ([silk]) settle one after another, from the top down. Only place, size and see-through change, so the
 * graphics chip does all of it. Phones with animations switched off see the page at once, weak ones a plain fade.
 */
object Silk {
    const val LEAVE = 165f
    private const val WAIT = 50f
    private const val TIME = 330f
    private const val DOWN = 170f
    private const val ACROSS = 50f
    const val END = WAIT + TIME + DOWN + ACROSS

    internal var turns = 0

    /** Android's own "remove animations" and battery saver count for the pages too. */
    fun allowed(): Boolean = android.os.Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()

    /** When a part starts, by where it stands on the screen (0..1). */
    fun waitOf(x: Float, y: Float) = WAIT + DOWN * y.coerceIn(0f, 1f) + ACROSS * x.coerceIn(0f, 1f)

    /** How far a part has come: fast at first, then it settles. */
    fun settle(ms: Float, wait: Float): Float { val v = 1f - ((ms - wait) / TIME).coerceIn(0f, 1f); return 1f - v * v * v * v }

    fun seen(ms: Float, wait: Float): Float { val v = ((ms - wait) / (TIME * 0.5f)).coerceIn(0f, 1f); return v * v * (3f - 2f * v) }
}

/** The clock of one place where pages change. */
class SilkStage(private val parent: SilkStage? = null) {
    var ms by mutableFloatStateOf(Silk.END); private set
    var running by mutableStateOf(false); private set
    var turn by mutableIntStateOf(0); private set
    var back = false; private set
    /** Titles came after the page did: only what is new settles in, what is already there stays. */
    internal var late = false
    internal var lateAt = 0f
    /** The page before is still going. */
    internal var leaving = false
    private var end = Silk.END
    /** Only the old page fades; nothing moves. */
    var plain = false
    internal var page: Any? = null
    internal var depth = 0
    /** Where the top bar ends, on the page now and on the one before: the same bar stands still. */
    internal var head = 0f
    internal var oldHead = 0f

    /** The clock that runs now: this one, or the one of the page this place is on. */
    fun now(): SilkStage? = if (running) this else parent?.now()

    internal fun begin(back: Boolean) {
        this.back = back
        oldHead = head
        late = false
        leaving = true
        start()
    }

    private fun start() {
        end = Silk.END
        if (!Silk.allowed()) return
        turn = ++Silk.turns
        ms = 0f
        running = true
    }

    /** What a page was waiting for has come. */
    internal fun arrive() {
        if (plain) return
        if (running) { end = ms + Silk.END; lateAt = ms; late = true }
        else { back = false; late = true; lateAt = 0f; leaving = false; start() }
    }

    internal suspend fun run() {
        var last = withFrameNanos { it }
        while (ms < end) {
            val t = withFrameNanos { it }
            // A slow frame while the page is being built makes it start later, not jump.
            ms = (ms + ((t - last) / 1_000_000f).coerceIn(0f, 25f)).coerceAtMost(end)
            last = t
        }
        running = false
    }
}

val LocalSilk = staticCompositionLocalOf<SilkStage?> { null }

@Composable
private fun rememberStage(): SilkStage {
    val parent = LocalSilk.current
    val context = LocalContext.current
    return remember(parent) {
        SilkStage(parent).apply {
            plain = runCatching { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice }.getOrDefault(false)
        }
    }
}

/**
 * A place where one page takes over from another. [page] says which one is open, [depth] which way it lies: to a
 * smaller number is going back. [over] = an own page above another, nothing under it when closed. [film] = the page
 * plays a video or a web page: that is never copied, the page just goes.
 */
@Composable
fun SilkPages(page: Any?, depth: Int, modifier: Modifier = Modifier, over: Boolean = false, film: Boolean = false, content: @Composable () -> Unit) {
    val stage = rememberStage()
    val inside = LocalSilk.current != null
    val layers = remember { arrayOfNulls<GraphicsLayer>(2) }
    val a = rememberGraphicsLayer()
    val b = rememberGraphicsLayer()
    val drawn = remember { booleanArrayOf(false, false) }
    // Which of the two layers holds the page that is open.
    val live = remember { mutableIntStateOf(0) }
    layers[0] = a; layers[1] = b
    val first = remember { booleanArrayOf(true) }
    if (first[0]) { first[0] = false; stage.page = page; stage.depth = depth }
    else if (stage.page != page) {
        val back = depth < stage.depth
        stage.page = page; stage.depth = depth
        stage.begin(back)
        if (stage.running) live.intValue = 1 - live.intValue
        stage.head = 0f
    }
    LaunchedEffect(stage.turn) {
        if (stage.running) stage.run()
        // The old page's pictures are let go.
        val old = 1 - live.intValue
        if (drawn[old]) { drawn[old] = false; layers[old]?.record(androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.unit.IntSize(1, 1)) {} }
    }
    CompositionLocalProvider(LocalSilk provides stage) {
        Box(
            modifier
                .drawWithContent {
                    drawContent()
                    val old = 1 - live.intValue
                    // A picture taken of the screen (not the screen itself) can't replay the old page.
                    if (stage.running && stage.ms < Silk.LEAVE && drawn[old] && stage.leaving && drawContext.canvas.nativeCanvas.isHardwareAccelerated) layers[old]?.let { leaving(it, stage) }
                }
                .then(if (!over) Modifier else Modifier.graphicsLayer { if (stage.running && !stage.back && stage.leaving) alpha = (stage.ms / Silk.LEAVE).coerceIn(0f, 1f) })
                .drawWithContent {
                    val at = live.intValue
                    val l = layers[at]
                    if (film || l == null) { drawn[at] = false; drawContent() }
                    else {
                        l.record { this@drawWithContent.drawContent() }
                        l.alpha = 1f; l.scaleX = 1f; l.scaleY = 1f; l.translationY = 0f
                        drawn[at] = true
                        // Inside another page: its own picture goes away with it, so the page outside must not lean on it.
                        if (inside) drawContent() else drawLayer(l)
                    }
                }
        ) { content() }
    }
}

/** The page that goes: a little smaller, fainter. The top bar it shares with the new one stays where it is. */
private fun DrawScope.leaving(l: GraphicsLayer, s: SilkStage) {
    val v = (s.ms / Silk.LEAVE).coerceIn(0f, 1f)
    val q = 1f - v * v * (3f - 2f * v)
    val head = if (s.head > 0f && abs(s.head - s.oldHead) < 12.dp.toPx()) s.head else 0f
    l.alpha = q
    if (s.plain) { drawLayer(l); return }
    if (head > 0f) clipRect(bottom = head) { drawLayer(l) }
    clipRect(top = head) {
        val z = 1f - 0.045f * (1f - q)
        translateScaled(z, if (s.back) 18.dp.toPx() * (1f - q) else 0f) { drawLayer(l) }
    }
}

private inline fun DrawScope.translateScaled(z: Float, down: Float, crossinline draw: DrawScope.() -> Unit) {
    drawContext.canvas.save()
    drawContext.canvas.translate(size.width * (1f - z) / 2f, size.height * (1f - z) / 2f + down)
    drawContext.canvas.scale(z, z)
    draw()
    drawContext.canvas.restore()
}

/** The parts inside settle in when it opens, and again for every new [page]. For windows and the title's page. */
@Composable
fun SilkIn(page: Any? = Unit, content: @Composable () -> Unit) {
    val stage = rememberStage()
    val first = remember { booleanArrayOf(true) }
    if (first[0] || stage.page != page) { first[0] = false; stage.page = page; if (!stage.plain) stage.begin(back = false) }
    LaunchedEffect(stage.turn) { if (stage.running) stage.run() }
    CompositionLocalProvider(LocalSilk provides stage, content = content)
}

/** A full-page window: comes and goes with a soft fade, its parts settle in. Call it first inside the Dialog. */
@Composable
fun SilkWindow(page: Any? = Unit, content: @Composable () -> Unit) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setWindowAnimations(com.example.R.style.SilkWindow) }
    SilkIn(page, content)
}

/** The page is open but its titles are still on their way: when they come, they settle in too. */
@Composable
fun SilkWhen(ready: Boolean) {
    val stage = LocalSilk.current ?: return
    val was = remember(stage) { booleanArrayOf(ready) }
    if (ready && !was[0]) { was[0] = true; stage.arrive() }
}

/** The top bar: pages that have the same one keep it still. */
@Composable
fun Modifier.silkHead(): Modifier {
    val stage = LocalSilk.current ?: return this
    return onPlaced { stage.head = it.positionInRoot().y + it.size.height }
}

enum class SilkWay { RISE, SIDE, HERO, FADE }

/** A part of a page: it takes its turn by where it stands. RISE from under, SIDE from the right, HERO the big picture. */
fun Modifier.silk(way: SilkWay = SilkWay.RISE): Modifier = this then SilkElement(way)

private data class SilkElement(val way: SilkWay) : ModifierNodeElement<SilkNode>() {
    override fun create() = SilkNode(way)
    override fun update(node: SilkNode) { node.way = way }
}

private class SilkNode(var way: SilkWay) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
    private var turn = 0
    private var wait = 0f
    /** It has stood on the page before. */
    private var old = false
    /** Below the screen: nobody sees it come. */
    private var out = false

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(constraints)
        return layout(p.width, p.height) {
            val s = currentValueOf(LocalSilk)?.now()
            if (s == null || s.plain) { old = true; p.place(0, 0); return@layout }
            if (turn != s.turn) { turn = s.turn; coordinates?.let { find(it, s) } }
            old = true
            if (out) p.place(0, 0) else p.placeWithLayer(0, 0) { move(s) }
        }
    }

    override fun onReset() { old = false; turn = 0 }
    override fun onDetach() { old = false; turn = 0 }

    private fun find(at: LayoutCoordinates, s: SilkStage) {
        val root = at.findRootCoordinates().size
        val pos = at.positionInRoot()
        val x = pos.x / root.width.coerceAtLeast(1)
        val y = pos.y / root.height.coerceAtLeast(1)
        out = y > 1.05f || x > 1.3f || s.late && (old || s.ms - s.lateAt > 60f)
        // It came after the page: its turn counts from when it came. What comes later still just stands there.
        wait = if (s.late) s.lateAt + (Silk.waitOf(x, y) - Silk.waitOf(0f, 0f)) else Silk.waitOf(x, y)
    }

    private fun GraphicsLayerScope.move(s: SilkStage) {
        val e = Silk.settle(s.ms, wait)
        val left = (1f - e) * if (s.back) -1f else 1f
        alpha = Silk.seen(s.ms, wait)
        when (way) {
            SilkWay.RISE -> translationY = 22.dp.toPx() * left
            SilkWay.SIDE -> translationX = 36.dp.toPx() * left
            SilkWay.HERO -> {
                translationY = 20.dp.toPx() * (1f - e)
                scaleX = 0.93f + 0.07f * e; scaleY = scaleX
            }
            SilkWay.FADE -> Unit
        }
    }
}

/** One quiet light over the big picture while its page opens. */
fun Modifier.silkSheen(): Modifier = this then SheenElement

private object SheenElement : ModifierNodeElement<SheenNode>() {
    override fun create() = SheenNode()
    override fun update(node: SheenNode) = Unit
    override fun hashCode() = 7
    override fun equals(other: Any?) = other === this
}

private class SheenNode : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    override fun ContentDrawScope.draw() {
        drawContent()
        val s = currentValueOf(LocalSilk)?.now() ?: return
        if (s.plain) return
        if (s.late && !s.leaving) return
        val v = ((s.ms - 150f) / 420f).coerceIn(0f, 1f)
        if (v <= 0f || v >= 1f) return
        val x = size.width * (-0.4f + 1.8f * v)
        val light = Color.White.copy(alpha = 0.13f * sin(PI.toFloat() * v))
        drawRect(Brush.linearGradient(listOf(Color.Transparent, light, Color.Transparent), Offset(x - size.width * 0.3f, 0f), Offset(x + size.width * 0.3f, size.height * 0.2f)))
    }
}
