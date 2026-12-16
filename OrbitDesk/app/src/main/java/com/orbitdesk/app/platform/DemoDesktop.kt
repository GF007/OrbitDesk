package com.orbitdesk.app.platform

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DESIGN_WIDTH = 1920f
private const val DESIGN_HEIGHT = 1080f
private const val TASKBAR_TOP = 986f
private const val TASKBAR_BOTTOM = 1064f
private const val NOTE_WIDTH = 940f
private const val NOTE_HEIGHT = 570f
private const val ANIMATION_DELAY_MS = 450L
private const val MAX_DEMO_SCREENS = 3

class DemoDesktop(
    val width: Int,
    val height: Int,
    private val present: (android.graphics.Bitmap) -> Unit
) : com.orbitdesk.app.domain.InputTarget {

    private val singleRenderWidth = width.coerceAtLeast(1)
    private var renderWidth = singleRenderWidth
    private val renderHeight = height.coerceAtLeast(1)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val regularTypeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val mediumTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val monoTypeface = Typeface.create("monospace", Typeface.NORMAL)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)

    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val distantPeaks = floatArrayOf(
        0f, 720f, 130f, 630f, 250f, 710f, 390f, 575f,
        560f, 690f, 730f, 555f, 890f, 680f, 1030f, 600f,
        1190f, 720f, 1350f, 585f, 1510f, 690f, 1690f, 550f,
        1810f, 690f, 1920f, 625f
    )
    private val middlePeaks = floatArrayOf(
        0f, 840f, 170f, 715f, 350f, 810f, 530f, 650f,
        700f, 835f, 860f, 700f, 1030f, 815f, 1190f, 675f,
        1380f, 820f, 1550f, 690f, 1710f, 805f, 1870f, 675f,
        1920f, 760f
    )
    private val nearPeaks = floatArrayOf(
        0f, 950f, 160f, 830f, 310f, 930f, 500f, 770f,
        680f, 925f, 850f, 805f, 1040f, 920f, 1240f, 765f,
        1440f, 930f, 1620f, 790f, 1780f, 915f, 1920f, 820f
    )
    private var bitmap: Bitmap? = null
    private var running = false
    private var dirty = true
    private var lastRenderKey = Long.MIN_VALUE
    private var activityFlash = 0
    private var clockMinute = System.currentTimeMillis() / 60000

    private var noteX = (DESIGN_WIDTH - NOTE_WIDTH) / 2
    private var noteY = (TASKBAR_TOP - NOTE_HEIGHT) / 2
    private var noteWidth = NOTE_WIDTH
    private var noteHeight = NOTE_HEIGHT
    private var windowRestoreFrame: DemoWindowFrame? = null
    private var noteVisible = true
    private var noteCollapsed = false
    private var noteScroll = 0f

    private var launcherVisible = false
    private var launcherScreen = 0
    private var contextMenuVisible = false
    private var contextX = 0f
    private var contextY = 0f

    private var pointerX = 0f
    private var pointerY = 0f
    private var leftPressed = false
    private var rightPressed = false
    private var draggingNote = false
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f

    private var lastInput = "可使用鼠标和键盘"
    private var inputPreview = ""

    private var screenCount = 1
    private var currentWorkspace = 0
    private var taskViewVisible = false
    private var renderOriginX = 0f
    private val heldKeys = mutableSetOf<Int>()
    private var suppressTextUntilModifiersRelease = false

    private data class WorkspaceState(
        var noteX: Float,
        var noteY: Float,
        var noteWidth: Float,
        var noteHeight: Float,
        var windowRestoreFrame: DemoWindowFrame?,
        var noteVisible: Boolean,
        var noteCollapsed: Boolean,
        var noteScroll: Float,
        var launcherVisible: Boolean,
        var launcherScreen: Int,
        var contextMenuVisible: Boolean,
        var contextX: Float,
        var contextY: Float,
        var inputPreview: String,
        var lastInput: String
    )

    private val workspaces = mutableListOf(captureWorkspace())

    private val animation = object : Runnable {
        override fun run() {
            if (!running) return
            val minute = System.currentTimeMillis() / 60000
            if (activityFlash > 0 || clockMinute != minute) {
                clockMinute = minute
                if (activityFlash > 0) activityFlash -= 1
                invalidateDesktop()
            }
            mainHandler.postDelayed(this, ANIMATION_DELAY_MS)
        }
    }

    private val repaint = Runnable { renderIfNeeded() }

    fun start() {
        if (running) return
        if (bitmap == null || bitmap?.isRecycled == true) {
            bitmap = createBitmap(renderWidth, renderHeight)
        }
        running = true
        dirty = true
        lastRenderKey = Long.MIN_VALUE
        renderIfNeeded()
        mainHandler.removeCallbacks(animation)
        mainHandler.postDelayed(animation, ANIMATION_DELAY_MS)
    }

    fun setScreens(count: Int) {
        if (count !in 1..MAX_DEMO_SCREENS) return
        if (count == screenCount) return

        saveCurrentWorkspace()
        screenCount = count
        renderWidth = singleRenderWidth * screenCount
        launcherScreen = launcherScreen.coerceIn(0, screenCount - 1)
        clampNoteToScreens()

        if (running) {
            val previous = bitmap
            bitmap = createBitmap(renderWidth, renderHeight)
            previous?.let { if (!it.isRecycled) it.recycle() }
        }
        dirty = true
        lastRenderKey = Long.MIN_VALUE
        if (running) renderIfNeeded()
    }

    fun close() {
        running = false
        mainHandler.removeCallbacks(animation)
        mainHandler.removeCallbacks(repaint)
        leftPressed = false
        rightPressed = false
        draggingNote = false
        heldKeys.clear()
        suppressTextUntilModifiersRelease = false
        taskViewVisible = false
        bitmap?.let { if (!it.isRecycled) it.recycle() }
        bitmap = null
        dirty = true
        lastRenderKey = Long.MIN_VALUE
    }

    override fun pointer(flags: Int, horizontal: Int, vertical: Int) {
        val x = toDesignX(horizontal)
        val y = toDesignY(vertical)
        pointerX = x
        pointerY = y

        val isMove = flags and POINTER_MOVE != 0
        val isDown = flags and POINTER_DOWN != 0
        val isWheel = flags and POINTER_WHEEL != 0
        val hasLeft = flags and POINTER_LEFT != 0
        val hasRight = flags and POINTER_RIGHT != 0
        val hasMiddle = flags and POINTER_MIDDLE != 0

        if (isMove) {
            if (draggingNote && leftPressed && noteVisible && !noteCollapsed) {
                val nextX = (x - dragOffsetX).coerceIn(40f, desktopDesignWidth() - noteWidth - 40f)
                val nextY = (y - dragOffsetY).coerceIn(100f, TASKBAR_TOP - noteHeight - 18f)
                if (nextX != noteX || nextY != noteY) {
                    noteX = nextX
                    noteY = nextY
                    setInput("拖动记事本窗口")
                }
            } else {
                setInput("指针移动")
            }
        }

        if (flags and 0x0400 != 0) {
            setInput(if (flags and 0x0100 == 0) "向右滚动" else "向左滚动")
        }
        if (isWheel) {
            val upward = flags and 0x0100 == 0
            val direction = if (upward) "上" else "下"
            if (noteVisible && !noteCollapsed && noteBodyBounds().contains(x, y)) {
                val delta = if (upward) -36f else 36f
                noteScroll = (noteScroll + delta).coerceIn(0f, 72f)
                setInput("滚轮$direction · 记事本内容已滚动")
            } else {
                setInput("滚轮$direction · 桌面回显")
            }
        }

        if (hasLeft) {
            if (isDown) {
                leftPressed = true
                handleLeftDown(x, y)
            } else {
                val wasDragging = draggingNote
                draggingNote = false
                leftPressed = false
                if (wasDragging) {
                    setInput("左键释放 · 记事本位置已更新")
                } else {
                    setInput("左键释放")
                }
            }
        }

        if (hasRight) {
            if (isDown) {
                rightPressed = true
                contextX = x
                contextY = y
                contextMenuVisible = true
                setInput("右键打开本地上下文菜单")
            } else {
                rightPressed = false
                setInput("右键释放 · 菜单保留")
            }
        }

        if (hasMiddle) {
            setInput(if (isDown) "中键按下 · 仅作输入回显" else "中键释放 · 仅作输入回显")
        }

        invalidateDesktop()
    }

    override fun key(scanCode: Int, down: Boolean) {
        val wasHeld = heldKeys.contains(scanCode)
        if (down) {
            heldKeys.add(scanCode)
        } else {
            heldKeys.remove(scanCode)
        }

        if (down && !wasHeld && handleShortcut(scanCode)) {
            suppressTextUntilModifiersRelease = true
            invalidateDesktop()
            return
        }

        if (!down && suppressTextUntilModifiersRelease) {
            if (heldKeys.none { isShortcutModifier(it) }) {
                suppressTextUntilModifiersRelease = false
            }
            invalidateDesktop()
            return
        }
        if (!down && heldKeys.none { isShortcutModifier(it) }) {
            suppressTextUntilModifiersRelease = false
        }
        val action = if (down) "按下" else "释放"
        setInput("键盘$action · " + keyName(scanCode))
        invalidateDesktop()
    }

    override fun unicode(unit: Int, down: Boolean) {
        val metaHeld = heldKeys.any { isMetaKey(it) }
        val ctrlHeld = heldKeys.any { isCtrlKey(it) }
        if (suppressTextUntilModifiersRelease || (metaHeld && ctrlHeld)) {
            if (down) setInput("快捷键已处理 · 未输入文字")
            if (!metaHeld && !ctrlHeld) suppressTextUntilModifiersRelease = false
            invalidateDesktop()
            return
        }
        if (down) {
            val character = unit.toChar()
            val fragment = when {
                character == '\n' || character == '\r' -> "↵"
                character == '\t' -> "⇥"
                !Character.isISOControl(character) -> character.toString()
                else -> "·"
            }
            inputPreview = (inputPreview + fragment).takeLast(32)
        }
        setInput("已输入文字")
        invalidateDesktop()
    }

    private fun invalidateDesktop() {
        if (!running || dirty) return
        dirty = true
        mainHandler.postDelayed(repaint, 16L)
    }

    private fun renderIfNeeded() {
        if (!running || !dirty) return
        val target = bitmap ?: return
        if (target.isRecycled) return

        val renderKey = visualKey()
        if (renderKey == lastRenderKey) {
            dirty = false
            return
        }

        val canvas = Canvas(target)
        canvas.drawColor(Color.BLACK)
        canvas.save()
        canvas.scale(target.width / desktopDesignWidth(), target.height / DESIGN_HEIGHT)
        drawDesktop(canvas)
        canvas.restore()

        lastRenderKey = renderKey
        dirty = false
        present(target)
    }

    private fun visualKey(): Long {
        var key = 17L
        fun add(value: Long) {
            key = key * 31L + value
        }
        add(screenCount.toLong())
        add(currentWorkspace.toLong())
        add(workspaces.size.toLong())
        add(if (taskViewVisible) 1L else 0L)
        add(if (activityFlash > 0) 1L else 0L)
        add(noteX.toBits().toLong())
        add(noteY.toBits().toLong())
        add(noteScroll.toBits().toLong())
        add(if (noteVisible) 1L else 0L)
        add(if (noteCollapsed) 1L else 0L)
        add(noteWidth.toBits().toLong())
        add(noteHeight.toBits().toLong())
        add(if (launcherVisible) 1L else 0L)
        add(if (contextMenuVisible) 1L else 0L)
        add(contextX.toBits().toLong())
        add(contextY.toBits().toLong())
        add(pointerX.toBits().toLong())
        add(pointerY.toBits().toLong())
        add(if (leftPressed) 1L else 0L)
        add(if (rightPressed) 1L else 0L)
        add(if (draggingNote) 1L else 0L)
        add(lastInput.hashCode().toLong())
        add(inputPreview.hashCode().toLong())
        add(clockFormat.format(Date()).hashCode().toLong())
        return key
    }

    private fun drawWallpaper(canvas: Canvas) {
        fillPaint.style = Paint.Style.FILL
        fillPaint.alpha = 255
        fillPaint.shader = LinearGradient(
            0f, 0f, DESIGN_WIDTH, DESIGN_HEIGHT,
            intArrayOf(
                Color.rgb(18, 35, 57),
                Color.rgb(46, 77, 106),
                Color.rgb(126, 164, 181),
                Color.rgb(25, 54, 70)
            ),
            floatArrayOf(0f, 0.32f, 0.64f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, DESIGN_WIDTH, DESIGN_HEIGHT, fillPaint)
        fillPaint.shader = null

        drawGlow(
            canvas,
            270f,
            185f,
            600f,
            Color.argb(128, 183, 222, 238),
            Color.argb(34, 96, 157, 204)
        )
        drawGlow(
            canvas,
            1550f,
            290f,
            540f,
            Color.argb(82, 164, 204, 224),
            Color.argb(22, 57, 121, 171)
        )
        drawGlow(
            canvas,
            980f,
            820f,
            680f,
            Color.argb(45, 136, 201, 211),
            Color.argb(16, 39, 104, 137)
        )

        drawSilkRibbon(
            canvas,
            290f,
            intArrayOf(Color.argb(48, 176, 216, 233), Color.argb(16, 96, 154, 190)),
            Color.argb(62, 206, 231, 239)
        )
        drawSilkRibbon(
            canvas,
            520f,
            intArrayOf(Color.argb(30, 130, 183, 215), Color.argb(12, 50, 111, 150)),
            Color.argb(38, 174, 215, 228)
        )

        fillPaint.alpha = 255
        fillPaint.shader = LinearGradient(
            0f,
            720f,
            0f,
            TASKBAR_TOP,
            Color.argb(8, 218, 240, 244),
            Color.argb(52, 9, 34, 49),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 720f, DESIGN_WIDTH, TASKBAR_TOP, fillPaint)
        fillPaint.shader = null

        drawMountainLayer(canvas, 810f, Color.argb(145, 93, 137, 153), Color.rgb(35, 67, 82), distantPeaks)
        drawMountainLayer(canvas, 930f, Color.argb(192, 62, 105, 120), Color.rgb(24, 56, 70), middlePeaks)
        drawMountainLayer(canvas, 1004f, Color.argb(232, 35, 71, 81), Color.rgb(11, 36, 49), nearPeaks)

        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = 1.5f
        strokePaint.color = Color.argb(42, 178, 219, 226)
        val horizon = Path()
        horizon.moveTo(0f, 812f)
        horizon.cubicTo(260f, 782f, 455f, 828f, 720f, 803f)
        horizon.cubicTo(1000f, 775f, 1280f, 829f, 1560f, 798f)
        horizon.cubicTo(1740f, 780f, 1840f, 798f, DESIGN_WIDTH, 786f)
        canvas.drawPath(horizon, strokePaint)

        strokePaint.strokeWidth = 1f
        strokePaint.color = Color.argb(28, 183, 222, 226)
        for (index in 0 until 6) {
            val y = 834f + index * 24f
            val inset = 120f + index * 54f
            canvas.drawLine(inset, y, DESIGN_WIDTH - inset * 0.72f, y, strokePaint)
        }
    }

    private fun drawGlow(canvas: Canvas, x: Float, y: Float, radius: Float, inner: Int, middle: Int) {
        fillPaint.alpha = 255
        fillPaint.shader = RadialGradient(
            x,
            y,
            radius,
            intArrayOf(inner, middle, Color.TRANSPARENT),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, radius, fillPaint)
        fillPaint.shader = null
    }

    private fun drawSilkRibbon(canvas: Canvas, centerY: Float, colors: IntArray, edgeColor: Int) {
        val ribbon = Path()
        ribbon.moveTo(-120f, centerY)
        ribbon.cubicTo(160f, centerY - 118f, 470f, centerY - 148f, 790f, centerY - 42f)
        ribbon.cubicTo(1110f, centerY + 62f, 1480f, centerY + 18f, 2040f, centerY - 128f)
        ribbon.lineTo(2040f, centerY - 20f)
        ribbon.cubicTo(1510f, centerY + 96f, 1110f, centerY + 140f, 770f, centerY + 34f)
        ribbon.cubicTo(430f, centerY - 70f, 150f, centerY - 28f, -120f, centerY + 112f)
        ribbon.close()

        fillPaint.alpha = 255
        fillPaint.shader = LinearGradient(
            0f,
            centerY - 170f,
            DESIGN_WIDTH,
            centerY + 120f,
            colors[0],
            colors[1],
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(ribbon, fillPaint)
        fillPaint.shader = null

        val edge = Path()
        edge.moveTo(-60f, centerY + 2f)
        edge.cubicTo(220f, centerY - 105f, 480f, centerY - 124f, 790f, centerY - 34f)
        edge.cubicTo(1110f, centerY + 54f, 1490f, centerY + 4f, 2010f, centerY - 116f)
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = 3f
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.color = edgeColor
        canvas.drawPath(edge, strokePaint)
    }

    private fun drawMountainLayer(
        canvas: Canvas,
        baseY: Float,
        topColor: Int,
        bottomColor: Int,
        peaks: FloatArray
    ) {
        val path = Path()
        path.moveTo(peaks[0], peaks[1])
        var index = 2
        while (index < peaks.size) {
            val previousX = peaks[index - 2]
            val previousY = peaks[index - 1]
            val currentX = peaks[index]
            val currentY = peaks[index + 1]
            val nextX = if (index + 2 < peaks.size) peaks[index + 2] else currentX + 120f
            val nextY = if (index + 3 < peaks.size) peaks[index + 3] else currentY
            path.cubicTo(
                previousX + (currentX - previousX) * 0.68f,
                previousY + (currentY - previousY) * 0.68f,
                currentX - (nextX - previousX) * 0.18f,
                currentY - (nextY - previousY) * 0.18f,
                currentX,
                currentY
            )
            index += 2
        }
        path.lineTo(DESIGN_WIDTH, DESIGN_HEIGHT)
        path.lineTo(0f, DESIGN_HEIGHT)
        path.close()

        fillPaint.alpha = 255
        fillPaint.shader = LinearGradient(
            0f,
            baseY - 250f,
            0f,
            DESIGN_HEIGHT,
            topColor,
            bottomColor,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, fillPaint)
        fillPaint.shader = null
    }

    private fun drawDesktop(canvas: Canvas) {
        for (screenIndex in 0 until screenCount) {
            val origin = screenOrigin(screenIndex)
            canvas.withTranslation(origin, 0f) {
                clipRect(0f, 0f, DESIGN_WIDTH, DESIGN_HEIGHT)
                renderOriginX = origin
                drawWallpaper(canvas)
                drawTaskbar(canvas, screenIndex)
                drawScreenLabel(canvas, screenIndex)
            }
        }
        renderOriginX = 0f

        if (noteVisible) drawNote(canvas)
        if (launcherVisible) {
            val origin = screenOrigin(launcherScreen)
            canvas.withTranslation(origin, 0f) {
                renderOriginX = origin
                drawLauncher(canvas)
            }
            renderOriginX = 0f
        }
        if (contextMenuVisible) drawContextMenu(canvas)
        if (taskViewVisible) drawTaskView(canvas)
    }

    private fun drawTaskbar(canvas: Canvas, screenIndex: Int) {
        val bar = taskbarBounds()
        fillRoundRect(
            canvas,
            RectF(bar.left + 8f, bar.top + 10f, bar.right + 8f, bar.bottom + 12f),
            24f,
            Color.argb(82, 7, 14, 20)
        )
        fillPaint.alpha = 255
        fillPaint.shader = LinearGradient(
            bar.left,
            bar.top,
            bar.right,
            bar.bottom,
            Color.argb(244, 38, 48, 58),
            Color.argb(248, 19, 26, 33),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(bar, 24f, 24f, fillPaint)
        fillPaint.shader = null
        strokeRoundRect(canvas, bar, 24f, Color.argb(118, 158, 184, 200), 1.5f)

        drawLauncherButton(canvas, launcherButtonBounds())
        drawButton(canvas, taskbarNoteBounds(), "记事本", noteVisible, Color.rgb(53, 65, 76))
        drawButton(canvas, taskbarClearBounds(), "清空文字", false, Color.rgb(43, 54, 64))

        val status = taskbarStatusBounds()
        fillPaint.color = if (activityFlash > 0) Color.rgb(109, 177, 236) else Color.rgb(104, 137, 158)
        canvas.drawCircle(status.left + 10f, status.centerY(), 6f, fillPaint)
        val screenLabel = if (screenCount == 1) "" else " · ${screenName(screenIndex)}"
        text(
            canvas,
            shorten("离线体验$screenLabel · 工作区 ${currentWorkspace + 1} · ${shorten(lastInput, 22)}", 42),
            status.left + 28f,
            status.centerY() + 7f,
            18f,
            Color.rgb(211, 222, 226),
            mono = false
        )
        text(
            canvas,
            clockFormat.format(Date()),
            bar.right - 32f,
            bar.centerY() + 9f,
            24f,
            Color.rgb(241, 244, 242),
            align = Paint.Align.RIGHT,
            bold = true
        )
    }

    private fun drawScreenLabel(canvas: Canvas, screenIndex: Int) {
        if (screenCount == 1) return
        val label = screenName(screenIndex)
        val badge = RectF(DESIGN_WIDTH - 154f, 28f, DESIGN_WIDTH - 28f, 70f)
        fillRoundRect(canvas, badge, 16f, Color.argb(128, 27, 40, 50))
        strokeRoundRect(canvas, badge, 16f, Color.argb(128, 164, 194, 205), 1.5f)
        text(canvas, label, badge.centerX(), badge.centerY() + 7f, 17f,
            Color.rgb(226, 238, 238), align = Paint.Align.CENTER, bold = true)
    }

    private fun drawNote(canvas: Canvas) {
        val windowHeight = if (noteCollapsed) 72f else noteHeight
        val shadow = RectF(noteX + 14f, noteY + 18f, noteX + noteWidth + 18f, noteY + windowHeight + 22f)
        fillRoundRect(canvas, shadow, 28f, Color.argb(72, 7, 14, 20))
        fillRoundRect(canvas, RectF(noteX + 4f, noteY + 6f, noteX + noteWidth + 6f, noteY + windowHeight + 8f), 26f, Color.argb(34, 123, 169, 204))
        val window = RectF(noteX, noteY, noteX + noteWidth, noteY + windowHeight)
        fillPaint.alpha = 255
        fillPaint.shader = LinearGradient(
            noteX,
            noteY,
            noteX,
            noteY + windowHeight,
            Color.rgb(255, 254, 249),
            Color.rgb(244, 243, 237),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(window, 28f, 28f, fillPaint)
        fillPaint.shader = null
        strokeRoundRect(canvas, window, 28f, Color.argb(128, 195, 199, 198), 1.5f)
        val barColor = if (draggingNote) Color.rgb(49, 72, 96) else Color.rgb(42, 49, 58)
        fillRoundRect(canvas, RectF(noteX, noteY, noteX + noteWidth, noteY + 72f), 28f, barColor)
        if (!noteCollapsed) {
            fillPaint.color = barColor
            canvas.drawRect(noteX, noteY + 32f, noteX + noteWidth, noteY + 72f, fillPaint)
            fillPaint.color = Color.rgb(86, 154, 224)
            canvas.drawRect(noteX + 34f, noteY + 70f, noteX + 192f, noteY + 72f, fillPaint)
        }
        fillRoundRect(canvas, RectF(noteX + 22f, noteY + 25f, noteX + 32f, noteY + 47f), 4f, Color.rgb(91, 163, 228))
        text(canvas, "记事本", noteX + 46f, noteY + 40f, 26f, Color.WHITE, bold = true)
        text(canvas, "本地草稿", noteX + 46f, noteY + 60f, 14f, Color.rgb(190, 205, 214))
        drawWindowControl(canvas, minimizeButtonBounds(), false)
        drawWindowControl(canvas, closeButtonBounds(), true)

        if (noteCollapsed) return
        val contentLeft = noteX + 54f
        val offset = -noteScroll
        canvas.save()
        canvas.clipRect(contentLeft, noteY + 88f, noteX + noteWidth - 48f, noteY + noteHeight - 112f)
        text(canvas, "试试桌面操作", contentLeft, noteY + 142f + offset, 36f, Color.rgb(35, 47, 56), bold = true)
        text(canvas, "拖动标题栏移动窗口，用滚轮浏览这页笔记。", contentLeft,
            noteY + 204f + offset, 24f, Color.rgb(76, 88, 94))
        text(canvas, "点上方的键盘图标，写一句话并发送。", contentLeft,
            noteY + 250f + offset, 24f, Color.rgb(76, 88, 94))
        val inputCard = RectF(contentLeft, noteY + 294f + offset, noteX + noteWidth - 56f, noteY + 398f + offset)
        fillRoundRect(canvas, inputCard, 18f, Color.rgb(241, 244, 242))
        strokeRoundRect(canvas, inputCard, 18f,
            if (inputPreview.isEmpty()) Color.rgb(214, 221, 220) else Color.rgb(99, 157, 218),
            2f)
        textPaint.textSize = 28f
        textPaint.typeface = regularTypeface
        val shown = if (inputPreview.isEmpty()) "发送的文字会显示在这里" else
            android.text.TextUtils.ellipsize(inputPreview, textPaint,
                inputCard.width() - 52f, android.text.TextUtils.TruncateAt.START).toString()
        text(canvas, shown, contentLeft + 26f,
            noteY + 356f + offset, 28f, if (inputPreview.isEmpty()) Color.rgb(111, 123, 125) else Color.rgb(38, 88, 139))
        text(canvas, "本地草稿在体验结束时清空。", contentLeft,
            noteY + 441f + offset, 21f, Color.rgb(98, 108, 108))
        canvas.restore()

        val scrollTrack = RectF(noteX + noteWidth - 30f, noteY + 124f, noteX + noteWidth - 18f, noteY + noteHeight - 132f)
        fillRoundRect(canvas, scrollTrack, 6f, Color.rgb(220, 225, 222))
        val thumbTop = scrollTrack.top + noteScroll / 72f * (scrollTrack.height() - 58f)
        fillRoundRect(canvas, RectF(scrollTrack.left, thumbTop, scrollTrack.right, thumbTop + 58f), 6f, Color.rgb(71, 139, 211))

        drawButton(canvas, clearButtonBounds(), "清空文字", false, Color.rgb(57, 126, 207))
        drawButton(canvas, resetButtonBounds(), "窗口归位", false, Color.rgb(57, 68, 76))
    }

    private fun drawLauncher(canvas: Canvas) {
        val panel = launcherBounds()
        fillRoundRect(canvas, RectF(panel.left + 10f, panel.top + 14f, panel.right + 12f, panel.bottom + 16f), 26f, Color.argb(78, 7, 14, 20))
        fillPaint.alpha = 255
        fillPaint.shader = LinearGradient(panel.left, panel.top, panel.right, panel.bottom, Color.argb(248, 43, 53, 63), Color.argb(250, 19, 26, 33), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(panel, 24f, 24f, fillPaint)
        fillPaint.shader = null
        strokeRoundRect(canvas, panel, 24f, Color.argb(138, 158, 184, 200), 1.5f)
        text(canvas, "Orbit Desk", panel.left + 28f, panel.top + 44f, 26f, Color.rgb(247, 249, 247), bold = true)
        text(canvas, "本地工作区", panel.left + 28f, panel.top + 70f, 15f, Color.rgb(192, 207, 210))
        drawButton(canvas, launcherOpenBounds(), "打开记事本", false, Color.rgb(57, 126, 207))
        drawButton(canvas, launcherClearBounds(), "清空文字", false, Color.rgb(48, 60, 70))
        drawButton(canvas, launcherResetBounds(), "重置桌面状态", false, Color.rgb(48, 60, 70))
        text(canvas, "只改变本地演示画面", panel.left + 28f, panel.bottom - 14f, 14f, Color.rgb(164, 181, 185))
    }

    private fun drawContextMenu(canvas: Canvas) {
        val menu = contextMenuBounds()
        fillRoundRect(canvas, RectF(menu.left + 10f, menu.top + 14f, menu.right + 10f, menu.bottom + 16f), 22f, Color.argb(78, 7, 14, 20))
        fillPaint.alpha = 255
        fillPaint.shader = LinearGradient(menu.left, menu.top, menu.right, menu.bottom, Color.argb(248, 43, 53, 63), Color.argb(250, 19, 26, 33), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(menu, 22f, 22f, fillPaint)
        fillPaint.shader = null
        strokeRoundRect(canvas, menu, 22f, Color.argb(138, 158, 184, 200), 1.5f)
        text(canvas, "快捷操作", menu.left + 26f, menu.top + 36f, 24f, Color.rgb(247, 249, 247), bold = true)
        text(canvas, "右键打开 · 本地桌面", menu.left + 26f, menu.top + 58f, 14f, Color.rgb(192, 207, 210))
        menuItem(canvas, contextMenuItemBounds(menu, 0), "打开记事本")
        menuItem(canvas, contextMenuItemBounds(menu, 1), "清空文字")
        menuItem(canvas, contextMenuItemBounds(menu, 2), "关闭菜单")
    }

    private fun drawTaskView(canvas: Canvas) {
        fillPaint.style = Paint.Style.FILL
        fillPaint.shader = null
        fillPaint.color = Color.argb(198, 8, 16, 24)
        canvas.drawRect(0f, 0f, desktopDesignWidth(), DESIGN_HEIGHT, fillPaint)

        for (screenIndex in 0 until screenCount) {
            val panel = taskViewBounds(screenIndex)
            fillRoundRect(
                canvas,
                RectF(panel.left + 10f, panel.top + 14f, panel.right + 10f, panel.bottom + 16f),
                28f,
                Color.argb(76, 7, 14, 20)
            )
            fillPaint.alpha = 255
            fillPaint.shader = LinearGradient(
                panel.left,
                panel.top,
                panel.right,
                panel.bottom,
                Color.argb(248, 44, 57, 69),
                Color.argb(250, 21, 29, 36),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(panel, 28f, 28f, fillPaint)
            fillPaint.shader = null
            val panelActive = workspaceScreen(currentWorkspace) == screenIndex
            strokeRoundRect(
                canvas,
                panel,
                28f,
                if (panelActive) Color.argb(192, 100, 166, 228) else Color.argb(126, 158, 184, 194),
                if (panelActive) 2f else 1.5f
            )
            val screenLabel = if (screenCount == 1) "任务视图" else
                "任务视图 · ${screenName(screenIndex)}"
            text(canvas, screenLabel, panel.left + 30f, panel.top + 40f, 25f,
                Color.rgb(246, 249, 247), bold = true)
            val countOnScreen = workspaces.indices.count { workspaceScreen(it) == screenIndex }
            text(canvas, "$countOnScreen 个工作区", panel.left + 30f, panel.top + 68f, 15f,
                Color.rgb(190, 207, 210))
            text(canvas, "Win+Tab 关闭", panel.right - 30f, panel.top + 40f, 15f,
                Color.rgb(190, 207, 210), align = Paint.Align.RIGHT)
            if (countOnScreen == 0) {
                text(canvas, "暂无工作区", panel.centerX(), panel.centerY() + 4f, 22f,
                    Color.rgb(177, 195, 200), align = Paint.Align.CENTER, bold = true)
                text(canvas, "可在主屏创建新的工作区", panel.centerX(), panel.centerY() + 34f, 15f,
                    Color.rgb(136, 158, 164), align = Paint.Align.CENTER)
            }
        }

        for (index in workspaces.indices) {
            drawWorkspaceCard(canvas, index)
        }
    }

    private fun drawWorkspaceCard(canvas: Canvas, index: Int) {
        val card = workspaceCardBounds(index)
        val active = index == currentWorkspace
        val hovered = card.contains(pointerX, pointerY)
        val pressed = hovered && leftPressed
        val state = workspaceState(index)
        fillRoundRect(
            canvas,
            card,
            20f,
            when {
                active -> Color.rgb(38, 59, 82)
                hovered -> Color.rgb(47, 66, 78)
                else -> Color.rgb(29, 41, 51)
            }
        )
        if (hovered) {
            fillRoundRect(canvas, card, 20f, Color.argb(if (pressed) 48 else 24, 103, 167, 232))
        }
        strokeRoundRect(
            canvas,
            card,
            20f,
            when {
                active -> Color.rgb(107, 174, 235)
                hovered -> Color.rgb(157, 203, 231)
                else -> Color.argb(118, 143, 168, 178)
            },
            if (active || hovered) 2.5f else 1.5f
        )
        text(canvas, "工作区 ${index + 1}", card.left + 22f, card.top + 32f, 22f,
            Color.rgb(246, 249, 247), bold = true)
        val statusWidth = if (active) 92f else 104f
        val status = if (active) "当前" else "点击切换"
        fillRoundRect(
            canvas,
            RectF(card.right - statusWidth - 20f, card.top + 14f, card.right - 20f, card.top + 42f),
            12f,
            if (active) Color.rgb(70, 137, 210) else Color.argb(72, 149, 178, 190)
        )
        text(canvas, status, card.right - statusWidth / 2f - 20f, card.top + 33f, 14f,
            Color.rgb(241, 247, 246), align = Paint.Align.CENTER, bold = active)
        text(
            canvas,
            "记事本 ${noteStatus(state)} · ${noteLocation(state)} · " +
                if (state.inputPreview.isEmpty()) "待输入" else "有文字",
            card.left + 22f,
            card.top + 61f,
            15f,
            Color.rgb(190, 207, 210)
        )
        val preview = RectF(card.left + 20f, card.top + 78f, card.right - 20f, card.bottom - 20f)
        drawWorkspaceThumbnail(canvas, preview, state)
    }

    private fun drawWorkspaceThumbnail(canvas: Canvas, rect: RectF, state: WorkspaceState) {
        fillRoundRect(canvas, RectF(rect.left + 5f, rect.top + 7f, rect.right + 6f, rect.bottom + 9f), 14f,
            Color.argb(76, 5, 12, 18))
        fillPaint.alpha = 255
        fillPaint.shader = LinearGradient(
            rect.left,
            rect.top,
            rect.left,
            rect.bottom,
            Color.rgb(118, 158, 177),
            Color.rgb(47, 75, 91),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, 14f, 14f, fillPaint)
        fillPaint.shader = null
        fillPaint.alpha = 255
        fillPaint.shader = RadialGradient(
            rect.left + rect.width() * 0.22f,
            rect.top + rect.height() * 0.25f,
            rect.width() * 0.42f,
            Color.argb(105, 218, 241, 244),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(rect.left + rect.width() * 0.22f, rect.top + rect.height() * 0.25f,
            rect.width() * 0.42f, fillPaint)
        fillPaint.shader = null

        val farMountain = Path()
        farMountain.moveTo(rect.left, rect.top + rect.height() * 0.66f)
        farMountain.lineTo(rect.left + rect.width() * 0.18f, rect.top + rect.height() * 0.40f)
        farMountain.lineTo(rect.left + rect.width() * 0.33f, rect.top + rect.height() * 0.62f)
        farMountain.lineTo(rect.left + rect.width() * 0.53f, rect.top + rect.height() * 0.34f)
        farMountain.lineTo(rect.left + rect.width() * 0.72f, rect.top + rect.height() * 0.60f)
        farMountain.lineTo(rect.right, rect.top + rect.height() * 0.45f)
        farMountain.lineTo(rect.right, rect.bottom)
        farMountain.lineTo(rect.left, rect.bottom)
        farMountain.close()
        fillPaint.color = Color.argb(155, 49, 83, 99)
        canvas.drawPath(farMountain, fillPaint)

        val nearMountain = Path()
        nearMountain.moveTo(rect.left, rect.top + rect.height() * 0.80f)
        nearMountain.lineTo(rect.left + rect.width() * 0.24f, rect.top + rect.height() * 0.56f)
        nearMountain.lineTo(rect.left + rect.width() * 0.45f, rect.top + rect.height() * 0.75f)
        nearMountain.lineTo(rect.left + rect.width() * 0.67f, rect.top + rect.height() * 0.54f)
        nearMountain.lineTo(rect.right, rect.top + rect.height() * 0.74f)
        nearMountain.lineTo(rect.right, rect.bottom)
        nearMountain.lineTo(rect.left, rect.bottom)
        nearMountain.close()
        fillPaint.color = Color.argb(218, 25, 57, 70)
        canvas.drawPath(nearMountain, fillPaint)

        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = 1f
        strokePaint.color = Color.argb(50, 195, 228, 230)
        for (index in 0 until 3) {
            val y = rect.top + rect.height() * (0.82f + index * 0.045f)
            canvas.drawLine(rect.left + 18f + index * 28f, y, rect.right - 22f - index * 18f, y, strokePaint)
        }

        val miniTaskbar = RectF(rect.left + 14f, rect.bottom - 34f, rect.right - 14f, rect.bottom - 14f)
        fillRoundRect(canvas, miniTaskbar, 7f, Color.argb(224, 25, 34, 41))
        fillRoundRect(canvas, RectF(miniTaskbar.left + 10f, miniTaskbar.top + 5f, miniTaskbar.left + 28f, miniTaskbar.bottom - 5f),
            4f, Color.rgb(75, 143, 213))
        fillRoundRect(canvas, RectF(miniTaskbar.left + 38f, miniTaskbar.top + 6f, miniTaskbar.left + 92f, miniTaskbar.bottom - 6f),
            4f, Color.argb(132, 170, 190, 194))

        if (state.noteVisible) {
            val miniNoteWidth = rect.width() * 0.56f
            val miniNoteHeight = if (state.noteCollapsed) 28f else (rect.height() * 0.48f).coerceAtLeast(64f)
            val noteLeft = when (noteLocation(state)) {
                "跨屏" -> rect.centerX() - miniNoteWidth / 2f
                "主屏" -> rect.left + 22f
                else -> rect.right - miniNoteWidth - 22f
            }
            val noteTop = rect.top + if (state.noteCollapsed) 22f else rect.height() * 0.22f
            val miniNote = RectF(noteLeft, noteTop, noteLeft + miniNoteWidth, noteTop + miniNoteHeight)
            fillRoundRect(canvas, RectF(miniNote.left + 3f, miniNote.top + 4f, miniNote.right + 4f, miniNote.bottom + 5f),
                8f, Color.argb(70, 5, 12, 18))
            fillRoundRect(canvas, miniNote, 8f, Color.rgb(249, 248, 242))
            fillRoundRect(canvas, RectF(miniNote.left, miniNote.top, miniNote.right, miniNote.top + 17f), 8f,
                Color.rgb(43, 51, 58))
            fillPaint.color = Color.rgb(82, 151, 219)
            canvas.drawRect(miniNote.left + 8f, miniNote.top + 15f, miniNote.left + 36f, miniNote.top + 17f, fillPaint)
            if (!state.noteCollapsed) {
                text(canvas, "记事本", miniNote.left + 10f, miniNote.top + 34f, 13f,
                    Color.rgb(46, 61, 68), bold = true)
                fillRoundRect(canvas, RectF(miniNote.left + 10f, miniNote.top + 45f, miniNote.right - 10f, miniNote.top + 51f),
                    3f, Color.rgb(211, 220, 218))
                fillRoundRect(canvas, RectF(miniNote.left + 10f, miniNote.top + 59f, miniNote.right - 34f, miniNote.top + 65f),
                    3f, Color.rgb(223, 228, 224))
            }
        } else {
            text(canvas, "暂无窗口", rect.centerX(), rect.centerY() + 8f, 16f,
                Color.rgb(205, 224, 225), align = Paint.Align.CENTER, bold = true)
        }
    }

    private fun taskViewBounds(screenIndex: Int = 0): RectF {
        val origin = screenOrigin(screenIndex)
        return RectF(origin + 72f, 72f, origin + DESIGN_WIDTH - 72f, 950f)
    }

    private fun workspaceCardBounds(index: Int): RectF {
        val screenIndex = workspaceScreen(index)
        val panel = taskViewBounds(screenIndex)
        val screenCards = workspaces.indices.filter { workspaceScreen(it) == screenIndex }
        val slot = screenCards.indexOf(index).coerceAtLeast(0)
        val columns = if (screenCount == 1) minOf(2, screenCards.size) else 1
        val rows = (screenCards.size + columns - 1) / columns
        val gap = 18f
        val availableWidth = (panel.width() - 48f).coerceAtLeast(1f)
        val cardWidth = ((availableWidth - gap * (columns - 1)) / columns)
            .coerceAtMost(if (screenCount == 1) 860f else 820f)
        val totalWidth = cardWidth * columns + gap * (columns - 1)
        val left = panel.centerX() - totalWidth / 2f + (slot % columns) * (cardWidth + gap)
        val contentTop = panel.top + 112f
        val contentBottom = panel.bottom - 28f
        val cardHeight = (contentBottom - contentTop - gap * (rows - 1)) / rows
        val row = slot / columns
        val top = contentTop + row * (cardHeight + gap)
        return RectF(left, top, left + cardWidth, top + cardHeight)
    }

    private fun workspaceScreen(index: Int): Int {
        return if (screenCount == 1) 0 else index % screenCount
    }

    private fun workspaceState(index: Int): WorkspaceState {
        return if (index == currentWorkspace) captureWorkspace() else workspaces[index]
    }

    private fun noteStatus(state: WorkspaceState): String {
        return when {
            !state.noteVisible -> "已关闭"
            state.noteCollapsed -> "已折叠"
            else -> "已打开"
        }
    }

    private fun noteLocation(state: WorkspaceState): String {
        val firstScreen = screenIndexAt(state.noteX)
        val lastScreen = screenIndexAt((state.noteX + state.noteWidth - 0.01f).coerceAtLeast(state.noteX))
        return if (firstScreen == lastScreen) screenName(firstScreen) else "跨屏"
    }

    private fun handleTaskViewClick(x: Float, y: Float) {
        val selected = workspaces.indices.firstOrNull { workspaceCardBounds(it).contains(x, y) }
        if (selected == null) {
            taskViewVisible = false
            setInput("任务视图 · 已关闭")
        } else if (selected == currentWorkspace) {
            taskViewVisible = false
            setInput("任务视图 · 当前工作区")
        } else {
            switchWorkspaceTo(selected)
        }
    }

    private fun menuItem(canvas: Canvas, rect: RectF, label: String) {
        val hovered = isHovered(rect)
        fillRoundRect(canvas, rect, 14f,
            if (hovered) Color.argb(if (leftPressed) 84 else 56, 79, 139, 202) else Color.argb(26, 169, 190, 195))
        strokeRoundRect(canvas, rect, 14f,
            if (hovered) Color.argb(178, 139, 198, 230) else Color.argb(48, 169, 190, 195),
            if (hovered) 1.5f else 1f)
        text(canvas, label, rect.left + 18f, rect.centerY() + 8f, 21f, Color.rgb(241, 246, 244))
    }

    private fun drawButton(canvas: Canvas, rect: RectF, label: String, active: Boolean, accent: Int) {
        val hovered = isHovered(rect)
        val color = if (active) Color.rgb(61, 126, 207) else accent
        fillRoundRect(canvas, rect, 16f, color)
        if (hovered) {
            fillRoundRect(canvas, rect, 16f, Color.argb(if (leftPressed) 54 else 30, 255, 255, 255))
            strokeRoundRect(canvas, rect, 16f, Color.argb(190, 171, 211, 231), 1.8f)
        } else {
            strokeRoundRect(canvas, rect, 16f,
                if (active) Color.argb(214, 171, 211, 231) else Color.argb(70, 165, 188, 194),
                if (active) 1.8f else 1f)
        }
        text(canvas, label, rect.centerX(), rect.centerY() + 7f, 20f, Color.rgb(243, 248, 246),
            align = Paint.Align.CENTER, bold = active)
    }

    private fun drawLauncherButton(canvas: Canvas, rect: RectF) {
        val hovered = isHovered(rect)
        fillRoundRect(canvas, rect, 18f, if (hovered) Color.rgb(75, 146, 224) else Color.rgb(57, 126, 207))
        strokeRoundRect(canvas, rect, 18f, Color.argb(214, 185, 219, 232), 1.8f)
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = 2.5f
        strokePaint.color = Color.rgb(245, 250, 248)
        canvas.drawCircle(rect.centerX(), rect.centerY(), 16f, strokePaint)
        text(canvas, "O", rect.centerX(), rect.centerY() + 8f, 22f, Color.rgb(245, 250, 248),
            align = Paint.Align.CENTER, bold = true)
    }

    private fun drawWindowControl(canvas: Canvas, rect: RectF, close: Boolean) {
        val hovered = isHovered(rect)
        if (hovered) fillRoundRect(canvas, rect, 18f, Color.argb(if (leftPressed) 70 else 42, 255, 255, 255))
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = 3f
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.color = if (hovered) Color.WHITE else Color.rgb(206, 216, 244)
        if (close) {
            canvas.drawLine(rect.centerX() - 9f, rect.centerY() - 9f, rect.centerX() + 9f, rect.centerY() + 9f, strokePaint)
            canvas.drawLine(rect.centerX() + 9f, rect.centerY() - 9f, rect.centerX() - 9f, rect.centerY() + 9f, strokePaint)
        } else {
            canvas.drawLine(rect.centerX() - 10f, rect.centerY(), rect.centerX() + 10f, rect.centerY(), strokePaint)
        }
    }

    private fun fillRoundRect(canvas: Canvas, rect: RectF, radius: Float, color: Int) {
        fillPaint.style = Paint.Style.FILL
        fillPaint.shader = null
        fillPaint.color = color
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
    }

    private fun strokeRoundRect(canvas: Canvas, rect: RectF, radius: Float, color: Int, width: Float) {
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = width
        strokePaint.color = color
        canvas.drawRoundRect(rect, radius, radius, strokePaint)
    }

    private fun text(
        canvas: Canvas,
        value: String,
        x: Float,
        baseline: Float,
        size: Float,
        color: Int,
        align: Paint.Align = Paint.Align.LEFT,
        bold: Boolean = false,
        mono: Boolean = false
    ) {
        textPaint.style = Paint.Style.FILL
        textPaint.shader = null
        textPaint.color = color
        textPaint.textSize = size
        textPaint.textAlign = align
        textPaint.typeface = when {
            mono -> monoTypeface
            bold -> mediumTypeface
            else -> regularTypeface
        }
        canvas.drawText(value, x, baseline, textPaint)
    }

    private fun setInput(value: String) {
        lastInput = value
        activityFlash = 4
    }

    private fun resetNoteFrame() {
        noteWidth = NOTE_WIDTH
        noteHeight = NOTE_HEIGHT
        noteX = (DESIGN_WIDTH - noteWidth) / 2f
        noteY = (TASKBAR_TOP - noteHeight) / 2f
        windowRestoreFrame = null
        clampNoteToScreens()
    }

    private fun desktopDesignWidth(): Float = DESIGN_WIDTH * screenCount

    private fun screenOrigin(index: Int): Float {
        return DESIGN_WIDTH * index.coerceIn(0, screenCount - 1)
    }

    private fun screenIndexAt(x: Float): Int {
        return (x / DESIGN_WIDTH).toInt().coerceIn(0, screenCount - 1)
    }

    private fun screenName(screenIndex: Int): String {
        return when {
            screenIndex == 0 -> "主屏"
            screenCount == 2 -> "副屏"
            screenIndex == 1 -> "中屏"
            else -> "右屏"
        }
    }

    private fun clampNoteToScreens() {
        val frame = DemoDesktopWindowLogic.clamp(
            DemoWindowFrame(noteX, noteY, noteWidth, noteHeight), screenCount
        )
        noteX = frame.left
        noteY = frame.top
        noteWidth = frame.width
        noteHeight = frame.height
        windowRestoreFrame = windowRestoreFrame?.let {
            DemoDesktopWindowLogic.clamp(it, screenCount)
        }
    }

    private fun captureWorkspace(): WorkspaceState {
        return WorkspaceState(
            noteX = noteX,
            noteY = noteY,
            noteWidth = noteWidth,
            noteHeight = noteHeight,
            windowRestoreFrame = windowRestoreFrame,
            noteVisible = noteVisible,
            noteCollapsed = noteCollapsed,
            noteScroll = noteScroll,
            launcherVisible = launcherVisible,
            launcherScreen = launcherScreen,
            contextMenuVisible = contextMenuVisible,
            contextX = contextX,
            contextY = contextY,
            inputPreview = inputPreview,
            lastInput = lastInput
        )
    }

    private fun newWorkspace(): WorkspaceState {
        return WorkspaceState(
            noteX = (DESIGN_WIDTH - NOTE_WIDTH) / 2,
            noteY = (TASKBAR_TOP - NOTE_HEIGHT) / 2,
            noteWidth = NOTE_WIDTH,
            noteHeight = NOTE_HEIGHT,
            windowRestoreFrame = null,
            noteVisible = true,
            noteCollapsed = false,
            noteScroll = 0f,
            launcherVisible = false,
            launcherScreen = 0,
            contextMenuVisible = false,
            contextX = 0f,
            contextY = 0f,
            inputPreview = "",
            lastInput = "可使用鼠标和键盘"
        )
    }

    private fun saveCurrentWorkspace() {
        workspaces[currentWorkspace] = captureWorkspace()
    }

    private fun restoreWorkspace(index: Int) {
        val state = workspaces[index]
        noteX = state.noteX
        noteY = state.noteY
        noteWidth = state.noteWidth
        noteHeight = state.noteHeight
        windowRestoreFrame = state.windowRestoreFrame
        noteVisible = state.noteVisible
        noteCollapsed = state.noteCollapsed
        noteScroll = state.noteScroll
        launcherVisible = state.launcherVisible
        launcherScreen = state.launcherScreen.coerceIn(0, screenCount - 1)
        contextMenuVisible = state.contextMenuVisible
        contextX = state.contextX
        contextY = state.contextY
        inputPreview = state.inputPreview
        lastInput = state.lastInput
        clampNoteToScreens()
    }

    private fun createWorkspace() {
        if (workspaces.size >= 6) {
            setInput("本地体验最多支持六个工作区")
            return
        }
        saveCurrentWorkspace()
        workspaces += newWorkspace()
        currentWorkspace = workspaces.lastIndex
        restoreWorkspace(currentWorkspace)
        taskViewVisible = false
        setInput("已新建工作区 ${currentWorkspace + 1}")
    }

    private fun switchWorkspace(delta: Int) {
        if (workspaces.size == 1) {
            setInput("当前只有一个工作区")
            return
        }
        val next = (currentWorkspace + delta).coerceIn(workspaces.indices)
        switchWorkspaceTo(next)
    }

    private fun switchWorkspaceTo(index: Int) {
        if (index !in workspaces.indices) return
        saveCurrentWorkspace()
        currentWorkspace = index
        restoreWorkspace(currentWorkspace)
        taskViewVisible = false
        setInput("已切换到工作区 ${currentWorkspace + 1}")
    }

    private fun handleShortcut(scanCode: Int): Boolean {
        val metaHeld = heldKeys.any { isMetaKey(it) }
        val ctrlHeld = heldKeys.any { isCtrlKey(it) }
        val altHeld = heldKeys.any { isAltKey(it) }
        val shiftHeld = heldKeys.any { isShiftKey(it) }
        return when {
            taskViewVisible && scanCode == KEY_ESCAPE -> {
                taskViewVisible = false
                setInput("任务视图 · 已关闭")
                true
            }
            metaHeld && ctrlHeld && scanCode == KEY_D -> {
                createWorkspace()
                true
            }
            metaHeld && ctrlHeld && scanCode == KEY_LEFT -> {
                switchWorkspace(-1)
                true
            }
            metaHeld && ctrlHeld && scanCode == KEY_RIGHT -> {
                switchWorkspace(1)
                true
            }
            metaHeld && shiftHeld && scanCode == KEY_LEFT -> {
                applyWindowAction(DemoWindowAction.MOVE_LEFT)
                true
            }
            metaHeld && shiftHeld && scanCode == KEY_RIGHT -> {
                applyWindowAction(DemoWindowAction.MOVE_RIGHT)
                true
            }
            metaHeld && scanCode == KEY_LEFT -> {
                applyWindowAction(DemoWindowAction.SNAP_LEFT)
                true
            }
            metaHeld && scanCode == KEY_RIGHT -> {
                applyWindowAction(DemoWindowAction.SNAP_RIGHT)
                true
            }
            metaHeld && scanCode == KEY_UP -> {
                applyWindowAction(DemoWindowAction.MAXIMIZE)
                true
            }
            metaHeld && scanCode == KEY_DOWN -> {
                applyWindowAction(DemoWindowAction.RESTORE)
                true
            }
            altHeld && scanCode == KEY_TAB -> {
                setInput("Alt+Tab · 本地仅有记事本窗口")
                true
            }
            metaHeld && scanCode == KEY_Z -> {
                setInput("Win+Z · 本地未模拟贴靠布局面板")
                true
            }
            metaHeld && scanCode == KEY_TAB -> {
                taskViewVisible = !taskViewVisible
                setInput(if (taskViewVisible) "任务视图 · 已打开" else "任务视图 · 已关闭")
                true
            }
            else -> false
        }
    }

    private fun applyWindowAction(action: DemoWindowAction) {
        val actionLabel = when (action) {
            DemoWindowAction.SNAP_LEFT -> "Win+←"
            DemoWindowAction.SNAP_RIGHT -> "Win+→"
            DemoWindowAction.MAXIMIZE -> "Win+↑"
            DemoWindowAction.RESTORE -> "Win+↓"
            DemoWindowAction.MOVE_LEFT -> "Win+Shift+←"
            DemoWindowAction.MOVE_RIGHT -> "Win+Shift+→"
        }
        if (!noteVisible) {
            setInput("$actionLabel · 没有可操作的窗口")
            return
        }
        if (action == DemoWindowAction.RESTORE && windowRestoreFrame == null) {
            noteCollapsed = !noteCollapsed
            setInput("$actionLabel · 记事本已${if (noteCollapsed) "折叠" else "展开"}")
            return
        }

        noteCollapsed = false
        val transition = DemoDesktopWindowLogic.apply(
            action = action,
            frame = DemoWindowFrame(noteX, noteY, noteWidth, noteHeight),
            restoreFrame = windowRestoreFrame,
            screenCount = screenCount
        )
        noteX = transition.frame.left
        noteY = transition.frame.top
        noteWidth = transition.frame.width
        noteHeight = transition.frame.height
        windowRestoreFrame = transition.restoreFrame

        val message = when (action) {
            DemoWindowAction.SNAP_LEFT -> "$actionLabel · 已贴靠左半屏"
            DemoWindowAction.SNAP_RIGHT -> "$actionLabel · 已贴靠右半屏"
            DemoWindowAction.MAXIMIZE -> "$actionLabel · 记事本已最大化"
            DemoWindowAction.RESTORE -> if (transition.changed) "$actionLabel · 记事本已还原" else "$actionLabel · 已是还原状态"
            DemoWindowAction.MOVE_LEFT, DemoWindowAction.MOVE_RIGHT -> if (transition.changed) {
                "$actionLabel · 已移到${screenName(screenIndexAt(noteX + noteWidth / 2f))}"
            } else {
                val edge = if (action == DemoWindowAction.MOVE_LEFT) "最左" else "最右"
                "$actionLabel · 已在${edge}屏"
            }
        }
        setInput(message)
    }

    private fun isMetaKey(scanCode: Int): Boolean {
        return scanCode == KEY_META_LEFT || scanCode == KEY_META_RIGHT
    }

    private fun isCtrlKey(scanCode: Int): Boolean {
        return scanCode == KEY_CTRL_LEFT || scanCode == KEY_CTRL_RIGHT
    }

    private fun isAltKey(scanCode: Int): Boolean {
        return scanCode == KEY_ALT_LEFT || scanCode == KEY_ALT_RIGHT
    }

    private fun isShiftKey(scanCode: Int): Boolean {
        return scanCode == KEY_SHIFT_LEFT || scanCode == KEY_SHIFT_RIGHT
    }

    private fun isShortcutModifier(scanCode: Int): Boolean {
        return isMetaKey(scanCode) || isCtrlKey(scanCode) || isAltKey(scanCode) || isShiftKey(scanCode)
    }

    private fun toDesignX(value: Int): Float {
        return (value.toFloat() * desktopDesignWidth() / renderWidth).coerceIn(0f, desktopDesignWidth())
    }

    private fun toDesignY(value: Int): Float {
        return (value.toFloat() * DESIGN_HEIGHT / renderHeight).coerceIn(0f, DESIGN_HEIGHT)
    }

    private fun noteBodyBounds(): RectF {
        return RectF(noteX + 18f, noteY + 84f, noteX + noteWidth - 42f, noteY + noteHeight - 104f)
    }

    private fun clearButtonBounds(): RectF {
        return RectF(noteX + 54f, noteY + noteHeight - 82f, noteX + 252f, noteY + noteHeight - 26f)
    }

    private fun resetButtonBounds(): RectF {
        return RectF(noteX + 272f, noteY + noteHeight - 82f, noteX + 480f, noteY + noteHeight - 26f)
    }

    private fun taskbarBounds(): RectF = RectF(72f, TASKBAR_TOP, 1848f, TASKBAR_BOTTOM)

    private fun launcherButtonBounds(): RectF = RectF(98f, TASKBAR_TOP + 11f, 162f, TASKBAR_TOP + 67f)

    private fun taskbarNoteBounds(): RectF = RectF(188f, TASKBAR_TOP + 11f, 416f, TASKBAR_TOP + 67f)

    private fun taskbarClearBounds(): RectF = RectF(432f, TASKBAR_TOP + 11f, 648f, TASKBAR_TOP + 67f)

    private fun taskbarStatusBounds(): RectF = RectF(672f, TASKBAR_TOP + 11f, 1518f, TASKBAR_TOP + 67f)

    private fun closeButtonBounds(): RectF = RectF(noteX + noteWidth - 64f, noteY + 8f, noteX + noteWidth - 8f, noteY + 64f)

    private fun minimizeButtonBounds(): RectF = RectF(noteX + noteWidth - 128f, noteY + 8f, noteX + noteWidth - 72f, noteY + 64f)

    private fun launcherOpenBounds(): RectF {
        val panel = launcherBounds()
        return RectF(panel.left + 24f, panel.top + 92f, panel.right - 24f, panel.top + 148f)
    }

    private fun launcherClearBounds(): RectF {
        val panel = launcherBounds()
        return RectF(panel.left + 24f, panel.top + 156f, panel.right - 24f, panel.top + 212f)
    }

    private fun launcherResetBounds(): RectF {
        val panel = launcherBounds()
        return RectF(panel.left + 24f, panel.top + 220f, panel.right - 24f, panel.top + 276f)
    }

    private fun contextMenuItemBounds(menu: RectF, index: Int): RectF {
        val top = menu.top + 72f + index * 60f
        return RectF(menu.left + 18f, top, menu.right - 18f, top + 56f)
    }

    private fun isHovered(rect: RectF): Boolean = rect.contains(pointerX - renderOriginX, pointerY)

    private fun launcherBounds(): RectF {
        return RectF(72f, 636f, 500f, 950f)
    }

    private fun contextMenuBounds(): RectF {
        val menuWidth = 360f
        val menuHeight = 248f
        val left = contextX.coerceIn(18f, desktopDesignWidth() - menuWidth - 18f)
        val top = if (contextY + menuHeight + 18f <= TASKBAR_TOP) {
            contextY + 18f
        } else {
            (contextY - menuHeight - 18f).coerceAtLeast(18f)
        }
        return RectF(left, top, left + menuWidth, top + menuHeight)
    }

    private fun handleLeftDown(x: Float, y: Float) {
        if (taskViewVisible) {
            handleTaskViewClick(x, y)
            return
        }

        if (contextMenuVisible) {
            val menu = contextMenuBounds()
            if (menu.contains(x, y)) {
                when {
                    contextMenuItemBounds(menu, 0).contains(x, y) -> {
                        noteVisible = true
                        noteCollapsed = false
                        setInput("右键菜单 · 已显示记事本")
                    }
                    contextMenuItemBounds(menu, 1).contains(x, y) -> {
                        inputPreview = ""
                        setInput("右键菜单 · 已清空文字")
                    }
                    else -> setInput("右键菜单 · 已关闭")
                }
                contextMenuVisible = false
                return
            }
            contextMenuVisible = false
            setInput("已关闭右键菜单")
            return
        }

        if (launcherVisible) {
            val panel = launcherBounds()
            val launcherX = x - screenOrigin(launcherScreen)
            if (panel.contains(launcherX, y)) {
                when {
                    launcherOpenBounds().contains(launcherX, y) -> {
                        noteVisible = true
                        noteCollapsed = false
                        setInput("启动菜单 · 已打开记事本")
                    }
                    launcherClearBounds().contains(launcherX, y) -> {
                        inputPreview = ""
                        setInput("启动菜单 · 已清空文字")
                    }
                    launcherResetBounds().contains(launcherX, y) -> {
                        resetNoteFrame()
                        noteScroll = 0f
                        noteVisible = true
                        noteCollapsed = false
                        setInput("启动菜单 · 已重置桌面状态")
                    }
                }
                launcherVisible = false
                return
            }
            launcherVisible = false
            setInput("已关闭启动菜单")
            return
        }

        if (noteVisible) {
            val close = closeButtonBounds()
            val minimize = minimizeButtonBounds()
            val header = RectF(noteX, noteY, noteX + noteWidth, noteY + 72f)
            when {
                close.contains(x, y) -> {
                    noteVisible = false
                    noteCollapsed = false
                    setInput("记事本已关闭 · 可从任务栏重新打开")
                    return
                }
                minimize.contains(x, y) -> {
                    noteCollapsed = !noteCollapsed
                    setInput(if (noteCollapsed) "记事本已折叠" else "记事本已展开")
                    return
                }
                header.contains(x, y) -> {
                    if (noteCollapsed) {
                        noteCollapsed = false
                        setInput("标题栏点击 · 已展开记事本")
                    } else {
                        draggingNote = true
                        dragOffsetX = x - noteX
                        dragOffsetY = y - noteY
                        setInput("开始拖动记事本窗口")
                    }
                    return
                }
                !noteCollapsed && clearButtonBounds().contains(x, y) -> {
                    inputPreview = ""
                    setInput("记事本按钮 · 已清除文字")
                    return
                }
                !noteCollapsed && resetButtonBounds().contains(x, y) -> {
                    resetNoteFrame()
                    noteScroll = 0f
                    setInput("记事本按钮 · 窗口已复位")
                    return
                }
                !noteCollapsed && noteBodyBounds().contains(x, y) -> {
                    setInput("记事本正文获得焦点 · 本地演示")
                    return
                }
            }
        }

        val screenIndex = screenIndexAt(x)
        val screenX = x - screenOrigin(screenIndex)
        if (launcherButtonBounds().contains(screenX, y)) {
            launcherScreen = screenIndex
            launcherVisible = !launcherVisible
            setInput(if (launcherVisible) "已打开本地启动菜单" else "已关闭本地启动菜单")
        } else if (taskbarNoteBounds().contains(screenX, y)) {
            noteVisible = true
            noteCollapsed = false
            setInput("任务栏 · 已聚焦记事本")
        } else if (taskbarClearBounds().contains(screenX, y)) {
            inputPreview = ""
            setInput("任务栏 · 已清空文字")
        }
    }

    private fun keyName(scanCode: Int): String {
        if (isMetaKey(scanCode)) return "Win"
        if (scanCode == KEY_CTRL_RIGHT) return "R-Ctrl"
        val code = scanCode and 0x7f
        return when (code) {
            0x01 -> "Esc"
            0x02 -> "1"
            0x03 -> "2"
            0x04 -> "3"
            0x05 -> "4"
            0x06 -> "5"
            0x07 -> "6"
            0x08 -> "7"
            0x09 -> "8"
            0x0a -> "9"
            0x0b -> "0"
            0x0c -> "-"
            0x0d -> "="
            0x0e -> "Backspace"
            0x0f -> "Tab"
            0x10 -> "Q"
            0x11 -> "W"
            0x12 -> "E"
            0x13 -> "R"
            0x14 -> "T"
            0x15 -> "Y"
            0x16 -> "U"
            0x17 -> "I"
            0x18 -> "O"
            0x19 -> "P"
            0x1c -> "Enter"
            0x1d -> "Ctrl"
            0x1e -> "A"
            0x1f -> "S"
            0x20 -> "D"
            0x21 -> "F"
            0x22 -> "G"
            0x23 -> "H"
            0x24 -> "J"
            0x25 -> "K"
            0x26 -> "L"
            0x2a -> "LShift"
            0x2b -> "\\"
            0x2c -> "Z"
            0x2d -> "X"
            0x2e -> "C"
            0x2f -> "V"
            0x30 -> "B"
            0x31 -> "N"
            0x32 -> "M"
            0x33 -> ","
            0x34 -> "."
            0x35 -> "/"
            0x36 -> "RShift"
            0x37 -> "Num *"
            0x38 -> "Alt"
            0x39 -> "Space"
            0x3a -> "CapsLock"
            0x3b -> "F1"
            0x3c -> "F2"
            0x3d -> "F3"
            0x3e -> "F4"
            0x3f -> "F5"
            0x40 -> "F6"
            0x41 -> "F7"
            0x42 -> "F8"
            0x43 -> "F9"
            0x44 -> "F10"
            0x45 -> "NumLock"
            0x46 -> "ScrollLock"
            0x47 -> "Home"
            0x48 -> "Up"
            0x49 -> "PageUp"
            0x4b -> "Left"
            0x4d -> "Right"
            0x4f -> "End"
            0x50 -> "Down"
            0x51 -> "PageDown"
            0x52 -> "Insert"
            0x53 -> "Delete"
            else -> "未知键"
        }
    }

    private fun shorten(value: String, maxLength: Int): String {
        return if (value.length <= maxLength) value else value.take(maxLength - 1) + "…"
    }

    private companion object {
        const val POINTER_MOVE = 0x0800
        const val POINTER_DOWN = 0x8000
        const val POINTER_LEFT = 0x1000
        const val POINTER_RIGHT = 0x2000
        const val POINTER_MIDDLE = 0x4000
        const val POINTER_WHEEL = 0x0200
        const val KEY_ESCAPE = 0x01
        const val KEY_TAB = 0x0f
        const val KEY_D = 0x20
        const val KEY_Z = 0x2c
        const val KEY_SHIFT_LEFT = 0x2a
        const val KEY_SHIFT_RIGHT = 0x36
        const val KEY_ALT_LEFT = 0x38
        const val KEY_ALT_RIGHT = 0x138
        const val KEY_LEFT = 0x14b
        const val KEY_RIGHT = 0x14d
        const val KEY_UP = 0x148
        const val KEY_DOWN = 0x150
        const val KEY_CTRL_LEFT = 0x1d
        const val KEY_CTRL_RIGHT = 0x11d
        const val KEY_META_LEFT = 0x15b
        const val KEY_META_RIGHT = 0x15c
    }
}
