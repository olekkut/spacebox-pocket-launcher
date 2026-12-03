package app.pocketfoundry.ui.kit

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * A small pixel-art heart, drawn square by square so it stays crisp at any size: 7 × 6 pixels, red with a light
 * corner where light would catch it. For "Made with ♥ by".
 */
class PixelHeart(private val color: Int = RED, private val shine: Int = SHINE) : Drawable() {
    private val paint = Paint()

    override fun draw(canvas: Canvas) {
        val box = bounds
        val cell = minOf(box.width() / COLUMNS.toFloat(), box.height() / ROWS.toFloat())
        val left = box.left + (box.width() - cell * COLUMNS) / 2
        val top = box.top + (box.height() - cell * ROWS) / 2
        PIXELS.forEachIndexed { y, line ->
            line.forEachIndexed { x, c ->
                if (c == '.') return@forEachIndexed
                paint.color = if (c == 'o') shine else color
                canvas.drawRect(left + x * cell, top + y * cell, left + (x + 1) * cell, top + (y + 1) * cell, paint)
            }
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        const val RED = 0xFFE5484D.toInt()
        const val SHINE = 0xFFFFB3B0.toInt()
        /** '#' red, 'o' the shine, '.' nothing. */
        internal val PIXELS = listOf(
            ".##.##.",
            "#o#####",
            "#######",
            ".#####.",
            "..###..",
            "...#...",
        )
        val COLUMNS = PIXELS[0].length
        val ROWS = PIXELS.size
    }
}
