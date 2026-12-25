package zaglotus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private val recapCorners = RoundedCornerShape(28.dp)
private fun monthLabel(summary: SeasonSummary): String {
    val date = seasonInstant(summary.startsAt)?.toLocalDateTime(TimeZone.of("+03:00")) ?: return ""
    val names = tr("Январь Февраль Март Апрель Май Июнь Июль Август Сентябрь Октябрь Ноябрь Декабрь",
        "January February March April May June July August September October November December").split(' ')
    return "${names[date.monthNumber-1]} ${date.year}"
}

@Composable
internal fun SeasonRecap(data: Dashboard, summary: SeasonSummary, busy: Boolean, done: () -> Unit) {
    val tasks = remember(data.deadlines, summary) {
        val byId = data.deadlines.associateBy { it.id }
        summary.deadlineIds.map { byId[it] }
    }
    val count = tasks.size
    var replay by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(count == 0) }
    val headline: @Composable () -> Unit = {
        Text(monthLabel(summary), color = Purple, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(tr("Итоги сезона", "Season recap"), fontWeight = FontWeight.Black, fontSize = 31.sp, color = Ink)
    }
    val list: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.background(Paper, recapCorners).padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Съедено · $count", "Eaten · $count"), color = Ink, fontSize = 20.sp,
                    fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                Text("${summary.xp} XP", color = Purple, fontWeight = FontWeight.Black, fontSize = 21.sp)
            }
            if (count == 0) Text(tr("В этом сезоне не было кормлений.", "No meals this season."),
                color = Muted, modifier = Modifier.padding(vertical = 12.dp))
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(tasks) { index, task ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((index+1).toString().padStart(2, '0'), color = Purple, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(task?.title ?: tr("Дедлайн", "Deadline"), fontWeight = FontWeight.Bold, color = Ink)
                            task?.completedAt?.let(::seasonInstant)?.let { time ->
                                Text(seasonEndDate(time), color = Muted, fontSize = 13.sp)
                            }
                        }
                        if (task?.completedLate() == true) Text(tr("Просрочен", "Late"), fontSize = 12.sp,
                            color = Danger, modifier = Modifier.padding(start = 6.dp))
                    }
                    HorizontalDivider(color = Ink.copy(alpha = .08f))
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val wide = maxWidth >= 740.dp && maxHeight >= 390.dp
        val short = maxHeight < 515.dp
        Column(Modifier.widthIn(max = 1100.dp).fillMaxSize().padding(if (wide) 30.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (short) 6.dp else 12.dp)) {
            if (!short) headline() else Text(tr("Итоги сезона", "Season recap") + " · " + monthLabel(summary),
                fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
            val stage: @Composable (Modifier) -> Unit = { modifier ->
                key(summary.id) {
                    SeasonStage(modifier, tasks, replay) { finished = true }
                }
            }
            if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    stage(Modifier.weight(1f).fillMaxHeight())
                    list(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                stage(Modifier.fillMaxWidth().weight(.94f))
                list(Modifier.fillMaxWidth().weight(1.06f))
            }
            if (!short) Text(tr("В новом сезоне рейтинг начинается с нуля. Уровень и общий опыт сохраняются.",
                "Seasonal scores reset. You keep your level and lifetime XP."), fontSize = 14.sp, color = Muted)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (count > 0) TextButton(onClick = { replay++; finished = false }, enabled = finished && !busy) {
                    Text(tr("Ещё раз", "Replay"), color = if (finished) Purple else Muted)
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = done, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = OnAccent),
                    shape = RoundedCornerShape(18.dp), modifier = Modifier.heightIn(min = 50.dp)) {
                    Text(tr("В новый сезон", "Continue"), fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
private fun SeasonStage(modifier: Modifier, tasks: List<Deadline?>, replay: Int, completed: () -> Unit) {
    val count = tasks.size
    val time = remember(replay) { Animatable(0f) }
    var ready by remember(replay) { mutableStateOf(false) }
    var playing by remember(replay) { mutableStateOf(count > 0) }
    LaunchedEffect(replay, ready) {
        if (ready && count > 0) {
            time.animateTo(5f, tween(5000, easing = LinearEasing))
            playing = false
            completed()
        }
    }
    val dark = palette == Palette.NIGHT
    val colors = if (dark) listOf(Color(0xFF413765), Color(0xFF514D83)) else listOf(Color(0xFFC9EFDF), Color(0xFF83C9BA))
    BoxWithConstraints(modifier.clip(recapCorners).background(Brush.verticalGradient(colors)), contentAlignment = Alignment.Center) {
        val scale = minOf(maxWidth / 476, maxHeight / 386)
        val width = scale * 530
        val height = scale * 448
        Canvas(Modifier.fillMaxSize()) {
            drawOval(Ink.copy(alpha = .14f), Offset(size.width/2 - width.toPx()*.25f, size.height - height.toPx()*.11f),
                androidx.compose.ui.geometry.Size(width.toPx()*.5f, height.toPx()*.064f))
        }
        AnimatedPet(if (playing) "season" else "idle",
            Modifier.align(Alignment.BottomCenter).wrapContentSize(Alignment.BottomCenter, unbounded = true).size(width, height)
        ) { ready = true }
        if (playing) {
            // The mouth is open between 1.02 and 2.96 seconds. Batch large months
            // into a bounded number of paper slips, retaining every task in the list.
            val slips = minOf(count, 24)
            val stageW = maxWidth
            val stageH = maxHeight
            repeat(slips) { i ->
                val launch = if (slips == 1) 1.35f else 1.03f + 1.84f * i / (slips - 1)
                val right = i % 2 == 0
                val ticket = if (right) Color(0xFFFFCE94) else Color(0xFFE6DCFF)
                val first = i*count/slips
                val grouped = (i+1)*count/slips - first
                val title = tasks[first]?.title ?: tr("Дедлайн", "Deadline")
                Row(Modifier.widthIn(max = minOf(158.dp, stageW*.47f)).graphicsLayer {
                    val t = ((time.value - launch) / 1.04f).coerceIn(0f,1f)
                    val rise = 4*t*(1-t)
                    val dir = if (right) 1f else -1f
                    val grow = (t*3.2f).coerceAtMost(1f)
                    scaleX = .09f + grow*.91f
                    scaleY = scaleX
                    translationX = dir * (stageW.toPx()*.5f - size.width*.48f) * (1-(1-t)*(1-t))
                    translationY = stageH.toPx()*.5f - height.toPx()*.35f - rise * stageH.toPx()*(.40f+.035f*(i%4)) + t*t*height.toPx()*.40f
                    rotationZ = dir * (t*64 - rise*38)
                    alpha = (t*12).coerceIn(0f,1f) * ((1-t)*7).coerceIn(0f,1f)
                }.background(ticket, RoundedCornerShape(9.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = OnAccent,
                        modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (grouped > 1) Text(" +${grouped-1}", color = OnAccent, fontSize = 12.sp)
                }
            }
        }
    }
}
