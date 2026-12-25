package zaglotus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt

internal const val STAGE_INSET = .055f
internal const val STAGE_RADIUS = .115f

internal data class FeedTarget(val bounds: Rect, val pinned: Boolean) {
    val corner get() = minOf(bounds.width, bounds.height / (1 - STAGE_INSET)) * STAGE_RADIUS

    fun contains(point: Offset): Boolean {
        if (!bounds.contains(point)) return false
        if (pinned) return true
        val radius = corner
        val dx = point.x - point.x.coerceIn(bounds.left + radius, bounds.right - radius)
        val dy = point.y - point.y.coerceIn(bounds.top + radius, bounds.bottom - radius)
        return dx * dx + dy * dy <= radius * radius
    }
}

// Match the complete rounded background of PetStage. If the pet has
// scrolled out of view, pin a temporary pet away from the original press instead.
internal fun feedTarget(view: Rect, pet: Rect?, start: Offset, unit: Float): FeedTarget {
    if (pet != null && !pet.isEmpty) {
        val scene = Rect(pet.left, pet.top + pet.height * STAGE_INSET, pet.right, pet.bottom)
        if (scene.top >= view.top && scene.bottom <= view.bottom) return FeedTarget(scene, false)
    }
    val h = minOf(132f * unit, view.height * .32f, view.width * .55f)
    val margin = 12f * unit
    val top = if (start.y < view.top + h + 2 * margin) view.bottom - h - margin else view.top + margin
    return FeedTarget(Rect(view.center.x - h * .72f, top, view.center.x + h * .72f, top + h), true)
}

// Keep the bin still for the whole gesture, even if the pointer crosses the viewport.
internal fun trashTarget(view: Rect, body: Rect, start: Offset, unit: Float): Rect {
    val h = minOf(62f * unit, view.height * .2f)
    val w = minOf(150f * unit, view.width * .42f)
    val gap = minOf(18f * unit, view.height * .04f, view.width * .04f)
    val xs = listOf(view.center.x - w / 2, view.right - gap - w, view.left + gap)
    val ys = listOf(view.bottom - gap - h, view.top + gap)
    val candidates = ys.flatMap { y -> xs.map { x -> Rect(x, y, x + w, y + h) } }
    val free = candidates.filterNot { it.overlaps(body) }
    return free.firstOrNull { !it.inflate(gap).contains(start) } ?: free.firstOrNull() ?: candidates.first()
}

internal class FeedDrag {
    var root: LayoutCoordinates? = null
    var pet: LayoutCoordinates? = null
    var held by mutableStateOf<Deadline?>(null)
        private set
    var pointer by mutableStateOf(Offset.Zero)
        private set
    var target = FeedTarget(Rect.Zero, false)
        private set

    var trash = Rect.Zero
        private set
    var discard by mutableStateOf<Deadline?>(null)
        private set
    val overPet by derivedStateOf { held != null && target.contains(pointer) }
    val overTrash by derivedStateOf { held != null && trash.contains(pointer) }

    fun dismissDiscard() { discard = null }

    fun start(task: Deadline, point: Offset, density: Float): Boolean {
        val viewport = root?.takeIf { it.isAttached }?.boundsInRoot() ?: return false
        if (held != null || discard != null || task.status != "OPEN" || viewport.isEmpty) return false
        val sprite = pet?.takeIf { it.isAttached && !it.boundsInRoot().isEmpty }
            ?.let { Rect(it.positionInRoot(), it.size.toSize()) }
        target = feedTarget(viewport, sprite, point, density)
        trash = if (task.isOverdue()) Rect.Zero else trashTarget(viewport, target.bounds, point, density)
        pointer = point
        held = task
        return true
    }

    fun move(point: Offset) { pointer = point }
    fun cancel() { held = null }
    fun release(point: Offset): String? {
        val task = held ?: return null
        cancel()
        if (trash.contains(point)) {
            if (!task.isOverdue()) discard = task
            return null
        }
        return task.id.takeIf { target.contains(point) }
    }
}

@Composable
internal fun DraggableTicket(
    task: Deadline,
    drag: FeedDrag,
    enabled: Boolean,
    onFeed: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    var layout by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val feed by rememberUpdatedState(onFeed)
    val gesture = if (!enabled || task.status != "OPEN") Modifier else Modifier
        .onGloballyPositioned { layout = it }
        .pointerInput(task.id, drag) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val mouse = down.type == PointerType.Mouse
                if (mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                // The grip starts immediately. Ordinary touch swipes still scroll the list.
                val start = if (mouse || down.position.x <= 46.dp.toPx()) {
                    awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                } else awaitLongPressOrCancellation(down.id)
                if (start == null) return@awaitEachGesture
                val source = layout?.takeIf { it.isAttached } ?: return@awaitEachGesture
                if (!drag.start(task, source.localToRoot(down.position), density)) return@awaitEachGesture
                try {
                    drag.move(source.localToRoot(start.position))
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull() ?: break
                        if (!source.isAttached || change.id != down.id || change.isConsumed) break
                        val point = source.localToRoot(change.position)
                        val released = change.changedToUp()
                        change.consume()
                        if (released) {
                            drag.release(point)?.let { feed(it) }
                            break
                        }
                        drag.move(point)
                    }
                } finally {
                    drag.cancel()
                }
            }
        }
    Box(gesture.graphicsLayer { alpha = if (drag.held?.id == task.id) .23f else 1f }) { content() }
}

@Composable
internal fun FeedOverlay(drag: FeedDrag, full: Boolean, onDelete: (String) -> Unit) {
    drag.discard?.let { task ->
        if (overdueNow(task)) {
            LaunchedEffect(task.id) { drag.dismissDiscard() }
            return@let
        }
        AlertDialog(
            onDismissRequest = drag::dismissDiscard,
            containerColor = Paper,
            title = { Text(tr("Удалить дедлайн?", "Delete deadline?"), color = Ink, fontWeight = FontWeight.Black) },
            text = { Text(task.title, color = Ink, maxLines = 5, overflow = TextOverflow.Ellipsis) },
            dismissButton = {
                TextButton(onClick = drag::dismissDiscard) { Text(tr("Отмена", "Cancel"), color = Ink) }
            },
            confirmButton = {
                TextButton(onClick = {
                    drag.dismissDiscard()
                    onDelete(task.id)
                }) { Text(tr("Удалить", "Delete"), color = Danger, fontWeight = FontWeight.Black) }
            },
        )
    }
    val task = drag.held ?: return
    val origin = drag.root?.takeIf { it.isAttached }?.positionInRoot() ?: return
    val target = drag.target
    val hit = drag.overPet
    val poisoned = overdueNow(task)
    val deleting = !poisoned && drag.overTrash
    val area = target.bounds.translate(-origin)
    val density = LocalDensity.current
    val line = if (poisoned) Danger else if (hit && !full) Mint else Purple
    val shape = RoundedCornerShape(if (target.pinned) 38.dp else with(density) { target.corner.toDp() })
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.offset { IntOffset(area.left.roundToInt(), area.top.roundToInt()) }
                .size(with(density) { area.width.toDp() }, with(density) { area.height.toDp() })
                .shadow(if (target.pinned) 6.dp else 0.dp, shape)
                .background(if (target.pinned) Paper else line.copy(alpha = .09f), shape)
                .border(if (hit) 4.dp else 2.dp, line, shape),
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (target.pinned) {
                val pet = Modifier.fillMaxHeight().aspectRatio(530f / 448f)
                if (full) FullPet(pet, drag.overPet) else AnimatedPet("idle", pet)
            }
        }
        // Keep the text above the finger and preserve a visible torn edge on the ticket.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = minOf(218.dp, maxWidth * .66f)
            val limit = constraints.maxWidth
            val paper = when { deleting -> Danger; hit -> line; else -> Paper }
            val ink = when { deleting -> Paper; hit && (full || poisoned) -> Paper; hit -> OnAccent; else -> Ink }
            Box(Modifier.size(width, 62.dp).graphicsLayer {
                val point = drag.pointer - origin
                translationX = (point.x - size.width / 2f).coerceIn(0f, (limit - size.width).coerceAtLeast(0f))
                val ticketTop = point.y - size.height - 8.dp.toPx()
                // Keep the eyes visible throughout the refusal, including on a pinned pet.
                translationY = when {
                    !hit || !full -> ticketTop
                    target.pinned && area.top < size.height -> area.bottom
                    else -> minOf(ticketTop, area.top + area.height * .32f - size.height)
                }.coerceAtLeast(0f)
                rotationZ = when { deleting -> -12f; hit -> 4f; else -> -6f }
                scaleX = if (hit || deleting) .8f else 1f
                scaleY = scaleX
            }.shadow(8.dp, RoundedCornerShape(16.dp)).background(paper).drawBehind {
                val seam = Offset(size.width - 26.dp.toPx(), 0f)
                drawLine(ink.copy(alpha = .3f), seam, seam + Offset(0f, size.height), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                drawRect(if (deleting) ink else line, size = Size(5.dp.toPx(), size.height))
            }.padding(start = 16.dp, end = 34.dp), contentAlignment = Alignment.CenterStart) {
                Text(task.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink, fontWeight = FontWeight.Black)
            }
        }
        if (!poisoned && !drag.trash.isEmpty) TrashBin(drag.trash.translate(-origin), deleting)
    }
}

@Composable
private fun TrashBin(area: Rect, active: Boolean) {
    val density = LocalDensity.current
    val shape = RoundedCornerShape(22.dp)
    val ink = if (active) Paper else Danger
    Row(
        Modifier.offset { IntOffset(area.left.roundToInt(), area.top.roundToInt()) }
            .size(with(density) { area.width.toDp() }, with(density) { area.height.toDp() })
            .shadow(6.dp, shape)
            .background(if (active) Danger else Paper, shape)
            .border(2.dp, Danger, shape)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(24.dp)) {
            val u = size.minDimension / 24f
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
                drawLine(ink, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), 2f * u, StrokeCap.Round)
            }
            line(9f, 3f, 15f, 3f)
            line(3f, 6f, 21f, 6f)
            drawRoundRect(ink, Offset(5.5f * u, 6f * u), Size(13f * u, 15f * u),
                CornerRadius(2f * u), style = Stroke(2f * u))
            line(10f, 10f, 10f, 17f)
            line(14f, 10f, 14f, 17f)
        }
        Text(tr("Удалить", "Delete"), color = ink, fontWeight = FontWeight.Black, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}
