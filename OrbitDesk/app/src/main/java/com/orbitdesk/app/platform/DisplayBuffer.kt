package com.orbitdesk.app.platform

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

class DisplayBuffer(private val ready: (Int, Int) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dirty = Rect()
    private var frame: Bitmap? = null
    private var canvas: Canvas? = null
    private var pending = false
    private var closed = false
    private var revision by mutableIntStateOf(0)

    fun publish(bitmap: Bitmap) = publish(bitmap, 0, 0, bitmap.width, bitmap.height)

    @Synchronized
    fun publish(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int) {
        if (closed) return
        if (frame?.width != bitmap.width || frame?.height != bitmap.height) {
            frame = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            canvas = Canvas(frame!!)
            dirty.set(0, 0, bitmap.width, bitmap.height)
        } else {
            dirty.set(left, top, right, bottom)
        }
        canvas?.drawBitmap(bitmap, dirty, dirty, null)
        if (!pending) {
            pending = true
            main.post { notifyDisplay() }
        }
    }

    @Synchronized
    private fun notifyDisplay() {
        pending = false
        frame?.let {
            ready(it.width, it.height)
            revision++
        }
    }

    @Synchronized
    fun draw(destination: Canvas) {
        if (revision > 0) frame?.let { destination.drawBitmap(it, 0f, 0f, paint) }
    }

    @Synchronized
    fun close() {
        closed = true
        canvas = null
        frame?.eraseColor(android.graphics.Color.BLACK)
        frame = null
    }
}
