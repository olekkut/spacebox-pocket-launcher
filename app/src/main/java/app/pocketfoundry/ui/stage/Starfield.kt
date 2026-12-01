package app.pocketfoundry.ui.stage

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pocket Launcher's backdrop, from no game art: stars in three depths drifting left and twinkling, and voxel asteroids
 * floating through. [Mode.WELCOME] assembles the big asteroid block by block over a few seconds; [Mode.IMPORT] builds it
 * as [percent] grows; [Mode.HOME] shows it whole.
 */
class Starfield(private val mode: Mode) : Drawing() {
    enum class Mode { WELCOME, IMPORT, HOME }

    override val fps = 30
    /** The import's progress, 0 to 100 ([Mode.IMPORT]). */
    @Volatile var percent = 0

    private class Star(val x: Float, val y: Float, val depth: Int, val size: Float, val phase: Float, val rate: Float)

    /**
     * One cube's visible faces, each four corners (x, y pairs) in the asteroid's own units, with the order it builds
     * in. Drawn in screen pixels each frame: tiny paths under a big canvas scale lost most of their fills on the GPU.
     */
    private class Voxel(val top: FloatArray?, val left: FloatArray?, val right: FloatArray?, val kind: Int, val order: Int)

    private class Asteroid(val voxels: List<Voxel>, val cx: Float, val cy: Float, val scale: Float,
                           val drift: Float, val bob: Float, val period: Float, val built: Boolean)

    private val random = Random(SEED)
    private val stars = List(STARS) {
        Star(random.nextFloat(), random.nextFloat(), random.nextInt(3), 0.6f + random.nextFloat() * 1.4f,
             random.nextFloat() * 2 * PI.toFloat(), 0.4f + random.nextFloat() * 1.6f)
    }
    private val asteroids = listOf(
        Asteroid(rock(5, 0x5EED), 0.70f, 0.48f, 1.00f, 0f, 0.010f, 9f, built = false),
        Asteroid(rock(3, 0xA11CE), 0.16f, 0.22f, 0.55f, 0.010f, 0.008f, 7f, built = true),
        Asteroid(rock(2, 0xB0B), 0.40f, 0.82f, 0.40f, 0.016f, 0.006f, 5.5f, built = true),
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x40000000
    }

    override fun draw(canvas: Canvas, width: Int, height: Int, time: Double) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.shader = elliptical(w * 0.62f, h * 0.45f, w * 0.85f, h * 0.9f,
                                  intArrayOf(0xFF111A2E.toInt(), 0xFF0A0F1C.toInt(), Stage.BACKGROUND), floatArrayOf(0f, 0.55f, 1f))
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        drawStars(canvas, w, h, time)
        val unit = minOf(w, h) / 26f
        for (a in asteroids) drawAsteroid(canvas, a, w, h, unit, time)
    }

    private fun drawStars(canvas: Canvas, w: Float, h: Float, time: Double) {
        val density = h / 900f
        for (s in stars) {
            val speed = DEPTH_SPEED[s.depth]
            val x = frac(s.x - time * speed).toFloat() * w
            val twinkle = 0.55f + 0.45f * sin(s.phase + time.toFloat() * s.rate)
            paint.color = DEPTH_COLOR[s.depth]
            paint.alpha = (255 * twinkle * DEPTH_ALPHA[s.depth]).toInt()
            val r = s.size * density * (1 + s.depth * 0.5f)
            canvas.drawRect(x - r, s.y * h - r, x + r, s.y * h + r, paint)
        }
        paint.alpha = 255
    }

    private fun drawAsteroid(canvas: Canvas, a: Asteroid, w: Float, h: Float, unit: Float, time: Double) {
        val shown = when {
            a.built || mode == Mode.HOME -> a.voxels.size
            mode == Mode.IMPORT -> a.voxels.size * percent / 100
            else -> (a.voxels.size * ((time - 0.3) / BUILD_SECONDS)).toInt().coerceIn(0, a.voxels.size)
        }
        if (shown == 0) return
        val x = frac(a.cx - time * a.drift).toFloat() * (w + 6 * unit) - 3 * unit
        val y = a.cy * h + sin(time.toFloat() * 2 * PI.toFloat() / a.period) * a.bob * h
        val s = unit * a.scale
        edge.strokeWidth = maxOf(1f, 0.06f * s)
        for (v in a.voxels) {
            if (v.order >= shown) continue
            val colors = KINDS[v.kind]
            v.left?.let { drawFace(canvas, it, x, y, s, colors[1]) }
            v.right?.let { drawFace(canvas, it, x, y, s, colors[2]) }
            v.top?.let { drawFace(canvas, it, x, y, s, colors[0]) }
        }
    }

    private val facePath = Path()

    private fun drawFace(canvas: Canvas, corners: FloatArray, x: Float, y: Float, s: Float, color: Int) {
        facePath.rewind()
        facePath.moveTo(x + corners[0] * s, y + corners[1] * s)
        facePath.lineTo(x + corners[2] * s, y + corners[3] * s)
        facePath.lineTo(x + corners[4] * s, y + corners[5] * s)
        facePath.lineTo(x + corners[6] * s, y + corners[7] * s)
        facePath.close()
        paint.color = color
        canvas.drawPath(facePath, paint)
        canvas.drawPath(facePath, edge)
    }

    /**
     * A lumpy ball of cubes, [radius] blocks across, drawn isometrically: x runs down-right, z down-left, y up. Only
     * faces with no block beside them are kept, back to front. Blocks build from the middle out.
     */
    private fun rock(radius: Int, seed: Int): List<Voxel> {
        val r = Random(seed)
        val bumps = FloatArray(16) { 0.75f + r.nextFloat() * 0.5f }
        val solid = HashSet<Triple<Int, Int, Int>>()
        for (x in -radius..radius) for (y in -radius..radius) for (z in -radius..radius) {
            val d = kotlin.math.sqrt((x * x + y * y + z * z).toFloat())
            val bump = bumps[((x + 2 * y + 3 * z) and 15)]
            if (d <= radius * bump + 0.3f) solid += Triple(x, y, z)
        }
        // Build order: nearest the middle first, a little shuffled. Numbered among the blocks drawn, below.
        val jitter = solid.associateWith { r.nextFloat() }
        val distance = { p: Triple<Int, Int, Int> -> p.first * p.first + p.second * p.second + p.third * p.third + jitter.getValue(p) }
        val drawn = solid.sortedWith(compareBy({ it.first + it.third }, { it.second })).mapNotNull { (x, y, z) ->
            val top = if (Triple(x, y + 1, z) !in solid) face(x, y + 1, z, 1, 0, 0, 0, 0, 1) else null
            val right = if (Triple(x + 1, y, z) !in solid) face(x + 1, y, z, 0, 1, 0, 0, 0, 1) else null
            val left = if (Triple(x, y, z + 1) !in solid) face(x, y, z + 1, 1, 0, 0, 0, 1, 0) else null
            if (top == null && left == null && right == null) return@mapNotNull null
            val kind = when ((r.nextFloat() * 100).toInt()) {
                in 0..5 -> 2     // gold ore
                in 6..13 -> 1    // ice
                else -> 0        // rock
            }
            Triple(x, y, z) to Voxel(top, left, right, kind, 0)
        }
        // Only the blocks with a face to draw count: hidden ones numbered among them left the outer half unbuilt.
        val rank = drawn.map { it.first }.sortedBy(distance).withIndex().associate { it.value to it.index }
        return drawn.map { (p, v) -> Voxel(v.top, v.left, v.right, v.kind, rank.getValue(p)) }
    }

    /** The square at ([x], [y], [z]) spanned by (a1, a2, a3) and (b1, b2, b3), projected: four corners, x then y. */
    private fun face(x: Int, y: Int, z: Int, a1: Int, a2: Int, a3: Int, b1: Int, b2: Int, b3: Int): FloatArray {
        val corners = FloatArray(8)
        fun put(i: Int, px: Int, py: Int, pz: Int) {
            corners[2 * i] = (px - pz) * ISO_X
            corners[2 * i + 1] = (px + pz) * ISO_Y - py
        }
        put(0, x, y, z)
        put(1, x + a1, y + a2, z + a3)
        put(2, x + a1 + b1, y + a2 + b2, z + a3 + b3)
        put(3, x + b1, y + b2, z + b3)
        return corners
    }

    private companion object {
        const val SEED = 0x5BA7E
        const val STARS = 240
        const val BUILD_SECONDS = 4.0
        const val ISO_X = 0.866f
        const val ISO_Y = 0.5f
        val DEPTH_SPEED = doubleArrayOf(0.004, 0.009, 0.018)
        val DEPTH_ALPHA = floatArrayOf(0.45f, 0.7f, 1f)
        val DEPTH_COLOR = intArrayOf(0xFF8C9BC4.toInt(), 0xFFC9D3EE.toInt(), 0xFFFFFFFF.toInt())
        /** Top, left, right faces: rock, ice, gold ore. */
        val KINDS = arrayOf(
            intArrayOf(0xFF7C6E62.toInt(), 0xFF594E45.toInt(), 0xFF433A33.toInt()),
            intArrayOf(0xFFA9CFE3.toInt(), 0xFF7FA6BD.toInt(), 0xFF5D8199.toInt()),
            intArrayOf(0xFFE8B83C.toInt(), 0xFFB88B22.toInt(), 0xFF8C6815.toInt()),
        )
    }
}
