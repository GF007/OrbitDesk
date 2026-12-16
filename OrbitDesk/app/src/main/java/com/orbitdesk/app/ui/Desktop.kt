package com.orbitdesk.app.ui

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.orbitdesk.app.domain.*
import com.orbitdesk.app.platform.DisplayBuffer
import com.orbitdesk.app.platform.handle
import kotlinx.coroutines.delay

@Composable
internal fun Desktop(desk: DeskController, windowFocused: Boolean, secondary: Boolean, panelIndex: Int? = null) {
    val input = desk.input ?: return
    val buffer = desk.surface ?: return
    val (span, height) = desk.remoteSize
    val focused = windowFocused && (panelIndex == null || panelIndex == desk.activePanel)
    val width = if (desk.separate || panelIndex != null) desk.display.width else span
    val first = (panelIndex ?: if (secondary) 1 else 0) * width
    val surfaceId = remember(input) { Any() }
    val center = if (panelIndex == null) desk.readingCenter else null
    var area by remember { mutableStateOf(IntSize.Zero) }
    val view = remember(width, height, area, center, first) {
        Viewport(width, height, area.width.toFloat(), area.height.toFloat(), center, first)
    }
    var tool by remember { mutableStateOf(Tool.DESKTOP) }
    var lens by remember { mutableStateOf<PrecisionLens?>(null) }
    var dragStart by remember { mutableStateOf<Pixel?>(null) }
    var cursor by remember { mutableStateOf<Pixel?>(null) }
    var hasFocus by remember { mutableStateOf(false) }
    val mouseOnly = desk.mouseOnly
    val showPointer = desk.showPointer
    // In focus mode, a glance that brings this surface back must not resume typing.
    var armed by remember(input, windowFocused, mouseOnly, view) { mutableStateOf(!mouseOnly) }
    val focus = remember { FocusRequester() }
    val arrow = remember {
        Path().apply {
            moveTo(0f, 0f)
            lineTo(0f, 19f)
            lineTo(5f, 14f)
            lineTo(9f, 22f)
            lineTo(12f, 20f)
            lineTo(8f, 13f)
            lineTo(15f, 13f)
            close()
        }
    }
    fun change(next: Tool) {
        if (desk.owner.owns(surfaceId)) input.releaseAll()
        lens = null
        dragStart = null
        cursor = null
        tool = if (tool == next) Tool.DESKTOP else next
    }
    val onSurface = tool == Tool.DESKTOP || tool.transient
    DisposableEffect(surfaceId, focused, onSurface, hasFocus, view, desk.changing, armed) {
        val claimed = focused && onSurface && hasFocus && armed && !desk.changing
        if (claimed) desk.owner.take(surfaceId)
        onDispose { if (claimed) desk.owner.drop(surfaceId) }
    }
    LaunchedEffect(focused, width, height, area, desk.changing, mouseOnly, showPointer) {
        if (!focused && mouseOnly) armed = false
        if (tool.transient || (!focused && tool != Tool.TEXT)) change(Tool.DESKTOP)
        cursor = null
    }
    LaunchedEffect(tool, focused, center != null, dragStart, desk.changing, armed) {
        if (focused && onSurface && armed) focus.requestFocus()
        if (tool == Tool.RIGHT || tool == Tool.DRAG) {
            delay(if (tool == Tool.RIGHT) 10000L else 30000L)
            change(Tool.DESKTOP)
        }
    }
    Column(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.keyCode == KeyEvent.KEYCODE_ESCAPE && tool != Tool.DESKTOP && tool != Tool.CUSTOM) {
            if (key.action == KeyEvent.ACTION_DOWN) change(Tool.DESKTOP)
            true
        } else false
    }) {
        if (panelIndex == null || panelIndex == (desk.display.screens - 1) / 2) {
            DeskBar(desk, view, tool, lens != null || dragStart != null, windowFocused,
                focused && hasFocus && armed && tool == Tool.DESKTOP, secondary, ::change)
        } else Spacer(Modifier.height(64.dp))
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            Canvas(Modifier.fillMaxSize().background(Color.Black)
                .semantics { contentDescription = when {
                    panelIndex != null -> "空间屏幕 ${panelIndex + 1}"
                    secondary -> "扩展屏桌面"
                    desk.isDemo -> "离线测试桌面"
                    else -> "远程桌面"
                } }
                .onSizeChanged { area = it }
                .focusRequester(focus).onFocusChanged {
                    hasFocus = it.isFocused
                    if (!hasFocus) {
                        desk.owner.drop(surfaceId)
                        cursor = null
                        if (tool.transient) change(Tool.DESKTOP)
                    }
                }
                .onPreviewKeyEvent { event ->
                    focused && hasFocus && armed && tool == Tool.DESKTOP && desk.owner.owns(surfaceId) &&
                        input.handle(event.nativeKeyEvent)
                }
                .focusable()
                .pointerInput(input, view, windowFocused, tool, dragStart, desk.changing, mouseOnly, showPointer) {
                    if (!windowFocused || !onSurface || area == IntSize.Zero || desk.changing) return@pointerInput
                    try {
                        if (tool.picking) {
                            aim(view, mouseOnly, tool != Tool.PRECISION, { lens }, { lens = it },
                                { if (showPointer) cursor = it }) { point ->
                                val start = dragStart
                                when {
                                    point == null -> Unit
                                    tool == Tool.READ -> desk.readingCenter = point
                                    tool == Tool.PRECISION -> input.preciseClick(point)
                                    tool == Tool.DRAG && start == null -> {
                                        dragStart = point
                                        return@aim
                                    }
                                    tool == Tool.DRAG && start != null -> input.dragBetween(start, point)
                                }
                                change(Tool.DESKTOP)
                            }
                        } else {
                            forwardPointer(input, view, mouseOnly, tool == Tool.RIGHT, {
                                if (panelIndex != null) desk.activePanel = panelIndex
                                armed = true
                                focus.requestFocus()
                                desk.owner.take(surfaceId)
                            }, { desk.owner.owns(surfaceId) },
                                { if (showPointer) cursor = it }, { change(Tool.DESKTOP) })
                        }
                    } finally {
                        if (desk.owner.owns(surfaceId)) input.releaseAll()
                    }
                }) {
                if (view.scale <= 0) return@Canvas
                drawIntoCanvas {
                    val surface = it.nativeCanvas
                    surface.save()
                    surface.clipRect(view.visibleLeft, view.visibleTop,
                        view.visibleLeft + view.visibleWidth, view.visibleTop + view.visibleHeight)
                    surface.translate(view.left, view.top)
                    surface.scale(view.scale, view.scale)
                    buffer.draw(surface)
                    surface.restore()
                }
                val zoom = lens
                if (zoom != null) drawLens(buffer, view, zoom)
                dragStart?.let { start ->
                    val origin = Offset(view.left + (start.left + .5f) * view.scale, view.top + (start.top + .5f) * view.scale)
                    drawCircle(Brand.copy(alpha = .20f), 20.dp.toPx(), origin)
                    drawCircle(Color.White, 11.dp.toPx(), origin, style = Stroke(5.dp.toPx()))
                    drawCircle(Brand, 11.dp.toPx(), origin, style = Stroke(3.dp.toPx()))
                    drawCircle(Color.White, 4.dp.toPx(), origin)
                    drawCircle(Brand, 3.dp.toPx(), origin)
                }
                val point = cursor
                if (showPointer && point != null && focused && onSurface) {
                    val origin = if (zoom == null)
                        Offset(view.left + point.left * view.scale, view.top + point.top * view.scale)
                    else Offset(zoom.left + (point.left + .5f - zoom.sourceLeft) * zoom.zoom,
                        zoom.top + (point.top + .5f - zoom.sourceTop) * zoom.zoom)
                    drawContext.canvas.save()
                    drawContext.canvas.translate(origin.x, origin.y)
                    drawContext.canvas.scale(density, density)
                    drawPath(arrow, Color.Black, style = Stroke(2.5f))
                    drawPath(arrow, if (tool == Tool.DESKTOP) Color.White else OrbitBlue)
                    drawContext.canvas.restore()
                }
            }
            DeskPanel(desk, input, tool, view, windowFocused && !desk.changing, ::change)
        }
    }
}

private fun DrawScope.drawLens(buffer: DisplayBuffer, view: Viewport, lens: PrecisionLens) {
    val source = Offset(view.left + view.scale * lens.sourceLeft, view.top + view.scale * lens.sourceTop)
    val span = lens.span * view.scale
    drawRoundRect(Night.copy(alpha = .52f), source, Size(span, span), CornerRadius(6.dp.toPx()), style = Stroke(4.dp.toPx()))
    drawRoundRect(OrbitBlue, source, Size(span, span), CornerRadius(6.dp.toPx()), style = Stroke(2.dp.toPx()))
    val start = Offset(lens.left, lens.top)
    val size = Size(lens.side, lens.side)
    val rim = 7.dp.toPx()
    val edge = start - Offset(rim, rim)
    val bounds = Size(size.width + 2 * rim, size.height + 2 * rim)
    val corner = CornerRadius(14.dp.toPx())
    drawRoundRect(Night.copy(alpha = .22f), edge, bounds, corner, style = Stroke(7.dp.toPx()))
    drawRoundRect(Panel, edge, bounds, corner)
    drawRoundRect(OrbitBlue, edge, bounds, corner, style = Stroke(1.5.dp.toPx()))
    drawIntoCanvas {
        val surface = it.nativeCanvas
        surface.save()
        surface.clipRect(lens.left, lens.top, lens.left + lens.side, lens.top + lens.side)
        surface.translate(lens.left, lens.top)
        surface.scale(lens.zoom, lens.zoom)
        surface.translate(-lens.sourceLeft, -lens.sourceTop)
        buffer.draw(surface)
        surface.restore()
    }
    drawRect(Ink.copy(alpha = .5f), start, size, style = Stroke(1.dp.toPx()))
}

private suspend fun PointerInputScope.aim(
    view: Viewport, mouseOnly: Boolean, singleTap: Boolean, current: () -> PrecisionLens?, select: (PrecisionLens) -> Unit,
    cursor: (Pixel?) -> Unit, finish: (Pixel?) -> Unit
) {
    awaitPointerEventScope {
        var owner: PointerId? = null
        var beganInside = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull {
                (owner == null || it.id == owner) && it.allowedOnDesktop(mouseOnly)
            } ?: continue
            val position = change.position
            val lens = current()
            val point = if (lens != null) lens.position(position.x, position.y)
                else view.position(position.x, position.y, false)
            cursor(if (event.type == PointerEventType.Exit) null else point)
            change.consume()
            when (event.type) {
                PointerEventType.Press -> {
                    owner = change.id
                    beganInside = point != null && !event.buttons.isSecondaryPressed && !event.buttons.isTertiaryPressed
                }
                PointerEventType.Exit -> owner = null
                PointerEventType.Release -> if (owner == change.id) {
                    owner = null
                    cursor(null)
                    if (!singleTap && lens == null && beganInside && point != null) select(PrecisionLens(view, point, density))
                    else {
                        finish(point.takeIf { beganInside && (singleTap || lens != null) })
                        return@awaitPointerEventScope
                    }
                }
            }
        }
    }
}

private suspend fun PointerInputScope.forwardPointer(
    input: RemoteInput, view: Viewport, mouseOnly: Boolean, right: Boolean, focus: () -> Unit,
    active: () -> Boolean, cursor: (Pixel?) -> Unit, done: () -> Unit
) {
    awaitPointerEventScope {
        var owner: PointerId? = null
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull {
                (owner == null || it.id == owner) && it.allowedOnDesktop(mouseOnly)
            } ?: continue
            val position = change.position
            if (!active() && event.type != PointerEventType.Press) continue
            val point = view.position(position.x, position.y, input.dragging)
            cursor(if (event.type == PointerEventType.Exit) null else point)
            when (event.type) {
                PointerEventType.Press, PointerEventType.Release, PointerEventType.Exit -> {
                    if (event.type == PointerEventType.Press && point != null && owner == null) {
                        focus()
                        owner = change.id
                    }
                    if (owner == null) continue
                    val buttons = event.buttons
                    var mask = 0
                    if (buttons.isPrimaryPressed) mask = mask or RemoteInput.LEFT
                    if (buttons.isSecondaryPressed) mask = mask or RemoteInput.RIGHT
                    if (buttons.isTertiaryPressed) mask = mask or RemoteInput.MIDDLE
                    val target = point ?: input.cursor
                    if (event.type == PointerEventType.Exit && (change.pressed || mask != 0)) {
                        input.track(target)
                        change.consume()
                        continue
                    }
                    if (right) mask = if (event.type == PointerEventType.Press) RemoteInput.RIGHT else 0
                    else if (mask == 0 && event.type == PointerEventType.Press) mask = RemoteInput.LEFT
                    input.syncButtons(mask, target)
                    if (!input.dragging) {
                        owner = null
                        if (right) {
                            change.consume()
                            done()
                            return@awaitPointerEventScope
                        }
                    }
                }
                PointerEventType.Move, PointerEventType.Enter -> if (point != null && (!right || owner != null))
                    input.track(point)
                PointerEventType.Scroll -> if (!right && point != null)
                    input.scroll(change.scrollDelta.x, change.scrollDelta.y, point)
            }
            if (point != null) change.consume()
        }
    }
}
