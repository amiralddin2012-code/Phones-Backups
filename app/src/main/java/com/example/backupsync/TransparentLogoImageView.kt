package com.example.backupsync

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView
import java.util.ArrayDeque
import kotlin.math.abs

/**
 * Displays the supplied brand mark with a transparent edge-connected background.
 * The source artwork remains unchanged in resources; only the rendered bitmap is keyed.
 */
class TransparentLogoImageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {
    override fun onFinishInflate() {
        super.onFinishInflate()
        val source = BitmapFactory.decodeResource(resources, R.drawable.phones_backups_logo) ?: return
        val bitmap = source.copy(Bitmap.Config.ARGB_8888, true)
        val width = bitmap.width
        val height = bitmap.height
        if (width < 2 || height < 2) {
            setImageBitmap(bitmap)
            return
        }
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val samples = intArrayOf(pixels[0], pixels[width - 1], pixels[(height - 1) * width], pixels[height * width - 1])
        val bg = intArrayOf(
            samples.map { (it shr 16) and 255 }.average().toInt(),
            samples.map { (it shr 8) and 255 }.average().toInt(),
            samples.map { it and 255 }.average().toInt()
        )
        val seen = BooleanArray(pixels.size)
        val queue = ArrayDeque<Int>()
        fun add(index: Int) {
            if (index !in pixels.indices || seen[index]) return
            val color = pixels[index]
            val r = (color shr 16) and 255
            val g = (color shr 8) and 255
            val b = color and 255
            val distance = abs(r - bg[0]) + abs(g - bg[1]) + abs(b - bg[2])
            if (distance <= 105) {
                seen[index] = true
                queue.add(index)
            }
        }
        for (x in 0 until width) { add(x); add((height - 1) * width + x) }
        for (y in 0 until height) { add(y * width); add(y * width + width - 1) }
        while (queue.isNotEmpty()) {
            val index = queue.removeFirst()
            pixels[index] = pixels[index] and 0x00FFFFFF
            val x = index % width
            val y = index / width
            if (x > 0) add(index - 1)
            if (x + 1 < width) add(index + 1)
            if (y > 0) add(index - width)
            if (y + 1 < height) add(index + width)
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        setImageBitmap(bitmap)
    }
}
