package zaglotus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private object TicketColors {
    val line get() = androidx.compose.ui.graphics.lerp(Cream, Ink, .18f)
    val shadow get() = androidx.compose.ui.graphics.lerp(Cream, Ink, .10f)
}

@Composable
private fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.size(38.dp)) {
            val unit = size.width / 48f
            fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
            val body = Path().apply {
                moveTo(7f * unit, 19f * unit)
                cubicTo(15f * unit, 4f * unit, 33f * unit, 4f * unit, 41f * unit, 19f * unit)
                cubicTo(51f * unit, 26f * unit, 46f * unit, 39f * unit, 36f * unit, 40f * unit)
                quadraticTo(33f * unit, 45f * unit, 29f * unit, 41f * unit)
                lineTo(19f * unit, 41f * unit)
                quadraticTo(15f * unit, 45f * unit, 12f * unit, 40f * unit)
                cubicTo(2f * unit, 39f * unit, -3f * unit, 26f * unit, 7f * unit, 19f * unit)
                close()
            }
            drawPath(body, Orange)
            for (x in listOf(18f, 30f)) {
                drawCircle(Color(0xFFFFF5DF), 4.5f * unit, point(x, 17f))
                val pupil = if (x < 24f) x - 1.5f else x + 1.5f
                drawCircle(OnAccent, 2f * unit, point(pupil, 17f))
            }
            val smile = Path().apply {
                moveTo(20f * unit, 24f * unit)
                quadraticTo(24f * unit, 30f * unit, 28f * unit, 24f * unit)
            }
            drawPath(smile, OnAccent, style = Stroke(2f * unit, cap = StrokeCap.Round))
        }
        Text(tr("Заглотус", "Zaglotus"), color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun RefreshIcon() {
    Canvas(Modifier.size(22.dp)) {
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        val inset = 2.dp.toPx()
        drawArc(
            Ink,
            -38f,
            -300f,
            false,
            Offset(inset, inset),
            Size(size.width - 2 * inset, size.height - 2 * inset),
            style = stroke,
        )
        val arrow = Path().apply {
            moveTo(size.width * .94f, size.height * .13f)
            lineTo(size.width * .94f, size.height * .36f)
            lineTo(size.width * .7f, size.height * .36f)
        }
        drawPath(arrow, Ink, style = stroke)
    }
}

@Composable
internal fun HomeHeader(
    s: UiState, store: Store,
    name: String,
    wide: Boolean,
    busy: Boolean,
    refresh: () -> Unit,
    profile: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
        Brand()
        Spacer(Modifier.weight(1f))
        if (wide) Tabs(s, store)
        Spacer(Modifier.weight(1f))
        IconButton(onClick = refresh, enabled = !busy, modifier = Modifier.semantics { contentDescription = tr("Обновить", "Refresh") }) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(22.dp), color = Purple, strokeWidth = 2.dp)
            } else {
                RefreshIcon()
            }
        }
        Row(
            modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = tr("Профиль", "Profile"), onClick = profile),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (wide) {
                Text(
                    name,
                    modifier = Modifier.widthIn(max = 200.dp),
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                Modifier.size(48.dp).background(Mint, CircleShape).semantics { contentDescription = tr("Профиль", "Profile") },
                contentAlignment = Alignment.Center,
            ) {
                Text(name.trim().take(1).uppercase(), color = OnAccent, fontWeight = FontWeight.Black, fontSize = 18.sp)
            }
        }
    }
}

// (frame, horizontal offset) sampled at takeoffs, wall contacts and landings.
// The two 40 fps clips share a 530 px canvas, with feet 34 px above the bottom.
private val bouncePath = intArrayOf(
    0, 0, 8, -8, 15, -15, 18, -8, 20, 11, 27, 102, 29, 121, 30, 121, 32, 102, 49, -102,
    51, -119, 52, -118, 54, -102, 60, -42, 63, -19, 66, -7, 87, 43, 90, 48, 93, 44, 106, 5, 111, 0,
)
private val spinPath = intArrayOf(0, 0, 8, -11, 16, -22, 19, -28, 21, -30, 61, 24, 64, 26, 67, 25, 85, 3, 90, 0, 99, 0)

private fun shadowPosition(frame: Float, spin: Boolean): Offset {
    val path = if (spin) spinPath else bouncePath
    val end = (2 until path.size step 2).firstOrNull { path[it] >= frame } ?: return Offset.Zero
    val t = (frame - path[end - 2]) / (path[end] - path[end - 2])
    val x = path[end - 1] + t * (path[end + 1] - path[end - 1])
    fun arc(start: Int, stop: Int, apex: Float): Float {
        val u = ((frame - start) / (stop - start)).coerceIn(0f, 1f)
        return 4 * apex * u * (1 - u)
    }
    val height = if (spin) {
        arc(21, 61, 83f) + arc(67, 85, 18.3f) + arc(90, 99, 4f)
    } else {
        arc(20, 60, 92f) + arc(66, 87, 25.36f) + arc(93, 106, 9.71f)
    }
    return Offset(x, height)
}

@Composable
private fun PetStage(
    wide: Boolean,
    speech: String,
    drag: FeedDrag,
    character: @Composable (Modifier) -> Unit,
) {
    val height = if (wide) 388.dp else 246.dp
    val animation = LocalPet.current
    val shadow = remember(animation) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(animation) {
        if (animation == "happy" || animation == "spin") {
            val start = withFrameNanos { it }
            val spin = animation == "spin"
            val frames = if (spin) 104 else 128
            while (true) {
                val frame = withFrameNanos { (it - start) / 25_000_000f }
                shadow.value = shadowPosition(frame, spin)
                if (frame >= frames) break
            }
        }
    }
    Box(
        Modifier.fillMaxWidth().height(height).onGloballyPositioned { drag.pet = it }.drawBehind {
            val w = size.width
            val h = size.height
            val night = palette == Palette.NIGHT
            val top = if (night) Color(0xFF403667) else Color(0xFFC6EDDF)
            val bottom = if (night) Color(0xFF504784) else Color(0xFF86CABA)
            val radiusPx = minOf(w, h) * STAGE_RADIUS
            val scene = Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(
                    androidx.compose.ui.geometry.Rect(0f, h * STAGE_INSET, w, h),
                    CornerRadius(radiusPx)))
            }
            clipPath(scene) {
                drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(top, bottom)))
                drawOval(if (night) Color(0xFF352F5E) else Color(0xFF77BDAA),
                    Offset(-w * .22f, h * .78f), Size(w * 1.45f, h * .48f))
                drawOval(if (night) Color(0xFF40386D) else Color(0xFF95D4BD),
                    Offset(w * .47f, h * .75f), Size(w * .94f, h * .7f))
            }
            val scale = minOf(w * (if (wide) 1f else .86f) / 530f, h * .95f / 448f)
            val position = shadow.value
            val lift = position.y / 100f
            val radius = 130f * scale * (1f - .28f * lift)
            drawOval(
                if (palette == Palette.NIGHT) Color(0xFF120B2C).copy(alpha = .55f - .25f * lift) else Ink.copy(alpha = .14f - .075f * lift),
                Offset(w * .5f + position.x * scale - radius, h - 46f * scale),
                Size(radius * 2f, scale * 28f),
            )
            fun sparkle(x: Float, y: Float, r: Float, color: Color) {
                val path = Path().apply {
                    moveTo(x, y - r)
                    lineTo(x + r * .26f, y - r * .25f)
                    lineTo(x + r * .85f, y)
                    lineTo(x + r * .26f, y + r * .25f)
                    lineTo(x, y + r)
                    lineTo(x - r * .26f, y + r * .25f)
                    lineTo(x - r * .85f, y)
                    lineTo(x - r * .26f, y - r * .25f)
                    close()
                }
                drawPath(path, color)
            }
            sparkle(w * .14f, h * .27f, 13.dp.toPx(), Purple)
            sparkle(w * .2f, h * .18f, 7.dp.toPx(), Orange)
            sparkle(w * .88f, h * .56f, 12.dp.toPx(), Orange)
        },
    ) {
        character(Modifier.align(Alignment.BottomCenter).fillMaxHeight(.95f).fillMaxWidth(if (wide) 1f else .86f))
        Text(
            text = speech,
            color = Ink,
            fontWeight = FontWeight.Black,
            fontSize = if (wide) 20.sp else 16.sp,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 6.dp).rotate(3f).drawBehind {
                val corner = CornerRadius(26.dp.toPx())
                drawRoundRect(TicketColors.shadow, topLeft = Offset(0f, 3.dp.toPx()), cornerRadius = corner)
                drawRoundRect(Paper, cornerRadius = corner)
                val tail = Path().apply {
                    moveTo(size.width * .28f, size.height - 1f)
                    lineTo(size.width * .28f, size.height + 11.dp.toPx())
                    lineTo(size.width * .28f + 18.dp.toPx(), size.height - 1f)
                    close()
                }
                drawPath(tail, Paper)
            }.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun MealIcon() {
    Canvas(Modifier.size(21.dp)) {
        val w = size.width
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        val bowl = Path().apply {
            moveTo(w * .1f, w * .46f)
            lineTo(w * .9f, w * .46f)
            cubicTo(w * .87f, w, w * .13f, w, w * .1f, w * .46f)
        }
        drawPath(bowl, Muted, style = stroke)
        drawLine(Muted, Offset(w * .36f, w * .88f), Offset(w * .64f, w * .88f), stroke.width, cap = StrokeCap.Round)
        for (x in listOf(.38f, .62f)) {
            val steam = Path().apply {
                moveTo(w * x, w * .32f)
                quadraticTo(w * (x - .1f), w * .2f, w * x, w * .08f)
            }
            drawPath(steam, Muted, style = stroke)
        }
    }
}

@Composable
private fun PetStats(name: String, level: Int, experience: Int, meals: Int, wide: Boolean) {
    val progress = progressAtLevel(experience, level)
    val needed = 100 * level
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                name, modifier = Modifier.weight(1f), fontSize = if (wide) 36.sp else 26.sp,
                fontWeight = FontWeight.Black, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(
                Modifier.semantics { contentDescription = tr("Съедено дедлайнов", "Deadlines eaten") },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MealIcon()
                Text(meals.toString(), color = Muted, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(tr("Уровень $level", "Level $level"), color = Ink, fontWeight = FontWeight.Black, fontSize = 15.sp)
            Text("$progress / $needed XP", color = Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        LinearProgressIndicator(
            progress = { progress.toFloat() / needed },
            modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape),
            color = Purple,
            trackColor = TicketColors.line,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
fun Home(s: UiState, store: Store) {
    val dashboard = s.dashboard ?: return
    var filter by rememberSaveable { mutableStateOf("OPEN") }
    var confirmId by rememberSaveable { mutableStateOf<String?>(null) }
    val confirm = dashboard.deadlines.firstOrNull { it.id == confirmId && it.status == "OPEN" }
    val now by produceState(Clock.System.now(), dashboard) {
        while (true) {
            value = Clock.System.now()
            val nextDue = dashboard.deadlines.asSequence().filter { it.status == "OPEN" }
                .mapNotNull { it.dueInstant() }.filter { it > value }.minOrNull()
            val nextMinute = 60_000L - value.toEpochMilliseconds() % 60_000L
            delay(nextDue?.let { (it - value).inWholeMilliseconds.coerceIn(1L, nextMinute) } ?: nextMinute)
        }
    }
    val open = remember(dashboard.deadlines) { dashboard.deadlines.filter { it.status == "OPEN" } }
    val (overdue, today) = remember(open, now) {
        val zone = TimeZone.currentSystemDefault()
        val date = now.toLocalDateTime(zone).date
        val late = mutableSetOf<String>()
        val due = mutableSetOf<String>()
        open.forEach { task ->
            val at = runCatching { Instant.parse(task.dueAt) }.getOrNull() ?: return@forEach
            if (at <= now) late += task.id
            else if (at.toLocalDateTime(zone).date == date) due += task.id
        }
        late to due
    }
    val tasks = remember(dashboard.deadlines, filter, overdue, today) {
        when (filter) {
            "TODAY" -> open.filter { it.id in today }
            "OVERDUE" -> open.filter { it.id in overdue }
            "OPEN" -> open
            "ALL" -> dashboard.deadlines
            else -> dashboard.deadlines.filter { it.status == filter }
        }
    }
    val listState = rememberLazyListState()
    val pet = dashboard.pet
    val pending = dashboard.deadlines.firstOrNull { it.id == s.pendingId }
    val drag = remember { FeedDrag() }
    val completeInteraction = remember { MutableInteractionSource() }
    val hovering by completeInteraction.collectIsHoveredAsState()
    val petInteraction = remember { MutableInteractionSource() }
    val overMascot by petInteraction.collectIsHoveredAsState()
    val full = pet.dailyXp >= DAILY_XP_LIMIT && LocalPet.current !in listOf("eating", "level_up", "poison", "happy", "spin")
    val badMeal = !full && (drag.held?.id in overdue || confirm?.id in overdue)
    val settling = LocalPet.current == "stuffed"
    val refusing = full && !badMeal && (drag.overPet || hovering || overMascot || confirm != null || LocalPet.current == "refuse")
    val speech = if (badMeal) tr("Испорчено!", "Spoiled!") else if (settling) tr("Уф…", "Oof…") else if (refusing) tr("Не-е-ет!", "No more!") else if (full) tr("Я наелся!", "I'm full!") else when (LocalPet.current) {
        "poison" -> tr("Ой, живот…", "My tummy…")
        "eating" -> tr("Ням!", "Yum!")
        "level_up" -> tr("Новый уровень!", "Level up!")
        "happy" -> tr("Ура!", "Yay!")
        "spin" -> tr("Кручу-верчу!", "Wheee!")
        "sleeping" -> tr("Хр-р-р…", "Zzz…")
        else -> if (dashboard.deadlines.any { it.status == "OPEN" }) tr("Что на обед?", "What’s for lunch?") else tr("Я проголодался!", "I’m hungry!")
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Cream).onGloballyPositioned { drag.root = it },
        contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 820.dp
        LaunchedEffect(s.eventId, s.pendingId) {
            if (s.pendingId != null || s.animation in listOf("level_up", "eating", "poison")) {
                listState.scrollToItem(0)
            }
        }
        val margin = if (wide) 48.dp else if (maxWidth < 360.dp) 12.dp else 20.dp
        val hero: @Composable () -> Unit = {
            PetStage(wide, speech, drag) { target ->
                FullPet(target.hoverable(petInteraction), refusing, settling, full)
            }
            PetStats(pet.name, pet.level, pet.experience, pet.meals, wide)
        }
        val todayCard: @Composable () -> Unit = {
            TodayCard(
                pet.dailyXp, open.isNotEmpty() && !s.busy,
                onPick = { open.randomOrNull()?.let { store.open(Screen.DETAIL, it.id) } },
            )
        }
        val header: @Composable () -> Unit = {
            HomeHeader(s, store, dashboard.user.name, wide, s.busy, store::refresh) { store.open(Screen.PROFILE) }
            if (!wide) Tabs(s, store)
        }
        val list: @Composable (Modifier) -> Unit = { modifier ->
            LazyColumn(
                modifier = modifier,
                state = listState,
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!wide) {
                    item(key = "header") { header() }
                    item(key = "pet") { Column { hero() } }
                    item(key = "today") { todayCard() }
                }
                item(key = "filters") {
                    TaskHeader(wide) { store.open(Screen.CREATE) }
                    Filters(filter, today.size, overdue.size) { filter = it }
                }
                if (s.pendingId != null) {
                    item(key = "reward") { RewardNotice(pending?.title, s.busy, store::checkReward) }
                }
                if (tasks.isEmpty()) {
                    item(key = "empty") {
                        val hint = when {
                            dashboard.deadlines.isEmpty() -> tr("Добавьте первый дедлайн, чтобы накормить питомца.", "Add your first deadline to feed your pet.")
                            filter == "TODAY" -> tr("На сегодня задач больше нет.", "Nothing else due today.")
                            filter == "OVERDUE" -> tr("Просроченных задач нет.", "No overdue deadlines.")
                            filter == "COMPLETED" -> tr("Закрытых дедлайнов пока нет.", "No completed deadlines yet.")
                            else -> tr("Все дедлайны закрыты.", "All deadlines complete!")
                        }
                        Text(hint, color = Muted, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.dp))
                    }
                }
                items(tasks, key = { it.id }) { deadline ->
                    val enabled = !s.busy && s.pendingId == null
                    DraggableTicket(deadline, drag, enabled, onFeed = { id ->
                        store.complete(id)
                    }) {
                        Ticket(
                            deadline,
                            wide,
                            dailyXp = pet.dailyXp,
                            experience = pet.experience,
                            overdue = deadline.id in overdue,
                            pending = deadline.id == s.pendingId,
                            enabled = enabled,
                            onOpen = { store.open(Screen.DETAIL, deadline.id) },
                            completeInteraction = completeInteraction,
                            onComplete = { if (deadline.isOverdue() || pet.dailyXp >= DAILY_XP_LIMIT) store.complete(deadline.id) else confirmId = deadline.id },
                        )
                    }
                }
            }
        }
        Column(Modifier.widthIn(max = 1240.dp).fillMaxSize().padding(horizontal = margin)) {
            if (wide) {
                header()
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                    Column(
                        Modifier.weight(.9f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        hero()
                        Spacer(Modifier.height(20.dp))
                        todayCard()
                    }
                    list(Modifier.weight(1.1f).fillMaxHeight().padding(top = 16.dp))
                }
            } else {
                list(Modifier.fillMaxSize())
            }
        }
        FeedOverlay(drag, full = pet.dailyXp >= DAILY_XP_LIMIT, onDelete = store::delete)
    }

    if (confirm != null) {
        val poisoned = overdueNow(confirm)
        AlertDialog(
            onDismissRequest = { confirmId = null },
            containerColor = Paper,
            title = { Text(tr("Закрыть дедлайн?", "Complete deadline?"),
                fontWeight = FontWeight.Black, color = if (poisoned) Danger else Ink) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(confirm.title, fontWeight = FontWeight.Bold, color = Ink)
                    val base = rewardFor(confirm.difficulty)
                    val reward = availableXp(base, pet.dailyXp)
                    val message = when {
                        poisoned -> confirm.poisonLabel(pet.experience)
                        reward == 0 -> tr(
                            "Заглотус сыт. Дедлайн останется открытым до следующего кормления.",
                            "Zaglotus is full. The deadline stays open.",
                        )
                        reward < base -> tr(
                            "Сегодня осталось $reward XP. Питомец получит их вместо $base XP.",
                            "Only $reward XP left today. Your pet will earn that instead of $base XP.",
                        )
                        else -> tr("После закрытия питомец получит $reward XP.", "Your pet will earn $reward XP.")
                    }
                    Text(message, color = Muted)
                }
            },
            dismissButton = { TextButton(onClick = { confirmId = null }) { Text(tr("Отмена", "Cancel"), color = Ink) } },
            confirmButton = {
                Button(
                    onClick = {
                        confirmId = null
                        store.complete(confirm.id)
                    },
                    enabled = !s.busy && s.pendingId == null,
                    colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = OnAccent),
                ) {
                    Text(tr("Закрыть", "Complete"), fontWeight = FontWeight.Black)
                }
            },
        )
    }
}

@Composable
private fun TodayCard(
    dailyXp: Int,
    canPick: Boolean,
    onPick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(Paper, RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(
                progress = { (dailyXp.toFloat() / DAILY_XP_LIMIT).coerceIn(0f, 1f) },
                modifier = Modifier.size(26.dp),
                color = Purple,
                trackColor = TicketColors.line,
                strokeWidth = 4.dp,
                strokeCap = StrokeCap.Round,
            )
            Text(
                tr("За день", "Daily") + "  $dailyXp / $DAILY_XP_LIMIT XP",
                modifier = Modifier.weight(1f), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            )
            TextButton(
                onClick = onPick,
                enabled = canPick,
                colors = ButtonDefaults.textButtonColors(contentColor = Purple, disabledContentColor = Muted),
                contentPadding = PaddingValues(horizontal = 6.dp),
            ) {
                val color = LocalContentColor.current
                Canvas(Modifier.size(18.dp).rotate(-12f)) {
                    val w = size.width
                    drawRoundRect(color, cornerRadius = CornerRadius(w * .24f))
                    for (position in listOf(.25f, .5f, .75f)) {
                        drawCircle(Paper, w * .09f, Offset(w * position, w * position))
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(tr("Наугад", "Random"), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }
        }
        if (dailyXp >= DAILY_XP_LIMIT) {
            Text(
                tr("Новые XP доступны с 00:00 UTC.", "XP resets at 00:00 UTC."),
                color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun TaskHeader(wide: Boolean, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            tr("Дедлайны", "Deadlines"),
            modifier = Modifier.weight(1f),
            fontSize = if (wide) 34.sp else 24.sp,
            color = Ink,
            fontWeight = FontWeight.Black,
        )
        Button(
            onClick = onAdd,
            modifier = Modifier.heightIn(min = 48.dp).drawBehind {
                drawRoundRect(
                    androidx.compose.ui.graphics.lerp(Mint, OnAccent, .25f),
                    topLeft = Offset(0f, 4.dp.toPx()),
                    cornerRadius = CornerRadius(16.dp.toPx()),
                )
            },
            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = OnAccent),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Canvas(Modifier.size(20.dp)) {
                val half = size.width / 2
                val radius = size.width * .32f
                val stroke = 2.dp.toPx()
                drawLine(OnAccent, Offset(half - radius, half), Offset(half + radius, half), stroke, cap = StrokeCap.Round)
                drawLine(OnAccent, Offset(half, half - radius), Offset(half, half + radius), stroke, cap = StrokeCap.Round)
            }
            Spacer(Modifier.width(6.dp))
            Text(tr("Добавить", "Add"), fontSize = 16.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun Filters(current: String, today: Int, overdue: Int, onSelect: (String) -> Unit) {
    val options = listOf(
        "OPEN" to tr("Открытые", "Open"),
        "COMPLETED" to tr("Закрытые", "Completed"),
        "ALL" to tr("Все", "All"),
        "TODAY" to (tr("Сегодня", "Today") + "  $today"),
        "OVERDUE" to (tr("Просрочено", "Overdue") + "  $overdue"),
    )
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        val measurer = rememberTextMeasurer()
        val base = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.sp)
        val available = constraints.maxWidth
        val density = androidx.compose.ui.platform.LocalDensity.current
        val layout = remember(options, available, density, base, measurer) {
            with(density) {
                (14 downTo 12).map { font ->
                    val style = base.copy(fontSize = font.sp)
                    val textWidth = options.sumOf { measurer.measure(it.second, style, maxLines = 1).size.width }
                    val space = (available - textWidth).toDp()
                    val gap = if (space >= 130.dp) 8.dp else 4.dp
                    val padding = ((space - gap * 4 - 6.dp) / 10).coerceIn(5.dp, 16.dp)
                    Triple(style, gap, padding) to (space >= gap * 4 + 56.dp)
                }.let { sizes -> (sizes.firstOrNull { it.second } ?: sizes.last()).first }
            }
        }
        val (style, gap, padding) = layout
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((key, title) in options) {
                val alert = key == "OVERDUE" && overdue > 0
                val selected = current == key
                val background = when {
                    selected -> Ink
                    alert -> androidx.compose.ui.graphics.lerp(Paper, Danger, .09f)
                    else -> Paper
                }
                Box(
                    Modifier.heightIn(min = 48.dp).clip(CircleShape)
                        .selectable(selected, role = Role.Button) {
                            val clear = selected && (key == "TODAY" || key == "OVERDUE")
                            onSelect(if (clear) "OPEN" else key)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(title, style = style, maxLines = 1, softWrap = false,
                        color = if (selected) Paper else if (alert) Danger else Ink,
                        modifier = Modifier.background(background, CircleShape)
                            .padding(horizontal = padding, vertical = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun RewardNotice(title: String?, busy: Boolean, onCheck: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Paper, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(tr("Ждём начисления опыта", "Waiting for XP"), color = Ink, fontWeight = FontWeight.Black)
        if (title != null) Text(title, color = Muted, fontWeight = FontWeight.Bold)
        TextButton(onClick = onCheck, enabled = !busy) {
            Text(tr("Проверить награду", "Check reward"), color = Purple, fontWeight = FontWeight.Black)
        }
    }
}

private val russianMonths = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
private val englishMonths = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

private fun dueLabel(raw: String): String {
    val zone = TimeZone.currentSystemDefault()
    val due = runCatching { Instant.parse(raw).toLocalDateTime(zone) }.getOrNull() ?: return raw
    val today = Clock.System.now().toLocalDateTime(zone).date
    val day = when (due.date.toEpochDays() - today.toEpochDays()) {
        0 -> tr("Сегодня", "Today")
        1 -> tr("Завтра", "Tomorrow")
        else -> {
            val index = due.monthNumber - 1
            val month = tr(russianMonths[index], englishMonths[index])
            val year = if (due.year != today.year) " ${due.year}" else ""
            "${due.dayOfMonth} $month$year"
        }
    }
    val hour = due.hour.toString().padStart(2, '0')
    val minute = due.minute.toString().padStart(2, '0')
    return "$day, $hour:$minute"
}

@Composable
private fun CalendarIcon() {
    Canvas(Modifier.size(16.dp)) {
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        val w = size.width
        drawRoundRect(
            Muted,
            Offset(w * .1f, w * .2f),
            Size(w * .8f, w * .7f),
            CornerRadius(3.dp.toPx()),
            style = stroke,
        )
        drawLine(Muted, Offset(w * .1f, w * .42f), Offset(w * .9f, w * .42f), stroke.width)
        for (x in listOf(.32f, .68f)) {
            drawLine(Muted, Offset(w * x, w * .07f), Offset(w * x, w * .25f), stroke.width, cap = StrokeCap.Round)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Ticket(
    deadline: Deadline,
    wide: Boolean,
    dailyXp: Int,
    experience: Int,
    overdue: Boolean,
    pending: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    completeInteraction: MutableInteractionSource,
    onComplete: () -> Unit,
) {
    val stubWidth = if (wide) 112.dp else 82.dp
    val radius = if (wide) 24.dp else 18.dp
    Row(
        Modifier.fillMaxWidth().heightIn(min = 90.dp).drawBehind {
            val corner = CornerRadius(radius.toPx())
            val seam = size.width - stubWidth.toPx()
            val notch = if (wide) 10.dp.toPx() else 7.dp.toPx()
            drawRoundRect(TicketColors.shadow, Offset(0f, 3.dp.toPx()), cornerRadius = corner)
            drawRoundRect(Paper, cornerRadius = corner)
            drawCircle(Cream, notch, Offset(seam, 0f))
            drawCircle(Cream, notch, Offset(seam, size.height))
            drawLine(
                TicketColors.line,
                Offset(seam, notch),
                Offset(seam, size.height - notch),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
            )
        }.clip(RoundedCornerShape(radius)).clickable(role = Role.Button, onClickLabel = tr("Открыть дедлайн", "View deadline"), onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val open = deadline.status == "OPEN"
        if (open && enabled) {
            Canvas(Modifier.size(34.dp, 46.dp)) {
                for (column in listOf(-1, 1)) {
                    for (row in -1..1) {
                        val offset = Offset(column * 3.dp.toPx(), row * 6.dp.toPx())
                        drawCircle(Muted.copy(alpha = .65f), 1.6.dp.toPx(), center + offset)
                    }
                }
            }
        }
        Column(
            Modifier.weight(1f).padding(start = if (open && enabled) 0.dp else 16.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                deadline.title,
                fontSize = if (wide) 20.sp else 17.sp,
                fontWeight = FontWeight.Black,
                color = Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    Modifier.align(Alignment.CenterVertically),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CalendarIcon()
                    Text(dueLabel(deadline.dueAt), color = if (overdue) Danger else Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                if (open) {
                    val xp = availableXp(rewardFor(deadline.difficulty), dailyXp)
                    Text(
                        if (overdue) deadline.poisonLabel(experience) else if (xp > 0) "+$xp XP" else "0 XP",
                        modifier = Modifier.align(Alignment.CenterVertically),
                        color = if (overdue) Danger else if (xp > 0) Purple else Muted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
        Column(
            Modifier.width(stubWidth).padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (open) {
                IconButton(
                    onClick = onComplete,
                    interactionSource = completeInteraction,
                    enabled = enabled,
                    modifier = Modifier.size(48.dp).drawBehind {
                        drawCircle(if (overdue) Danger.copy(alpha = .46f) else Color(0xFF66B19F), center = center + Offset(0f, 3.dp.toPx()))
                    }.background(if (!enabled) TicketColors.line else if (overdue) Orange else Mint, CircleShape)
                        .semantics {
                            contentDescription = tr("Закрыть дедлайн ${deadline.title}", "Complete deadline ${deadline.title}")
                        },
                ) {
                    Canvas(Modifier.size(24.dp)) {
                        val path = Path().apply {
                            moveTo(size.width * .2f, size.height * .52f)
                            lineTo(size.width * .43f, size.height * .73f)
                            lineTo(size.width * .8f, size.height * .3f)
                        }
                        drawPath(path, OnAccent, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
            } else {
                Text(
                    if (pending) tr("Ждём XP", "XP pending") else tr("Закрыт", "Completed"),
                    color = Muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}
