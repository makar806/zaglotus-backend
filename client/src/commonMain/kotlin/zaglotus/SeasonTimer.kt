package zaglotus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal fun seasonInstant(raw: String): Instant? = runCatching { Instant.parse(raw) }.getOrNull()

private fun Number.padded() = toString().padStart(2, '0')

internal fun seasonEndDate(end: Instant): String {
    val local = end.toLocalDateTime(TimeZone.of("+03:00"))
    return "${local.dayOfMonth.padded()}.${local.monthNumber.padded()}.${local.year} · ${local.hour.padded()}:${local.minute.padded()}"
}

internal fun seasonCountdown(millis: Long): String {
    val total = if (millis <= 0L) 0L else 1 + (millis - 1) / 1000
    val days = total / 86400
    val hours = (total / 3600 % 24).padded()
    val minutes = (total / 60 % 60).padded()
    val seconds = (total % 60).padded()
    val prefix = if (days == 0L) "" else tr("$days д ", "${days}d ")
    return "$prefix$hours:$minutes:$seconds"
}

@Composable
internal fun SeasonTimer(season: Season, wide: Boolean) {
    val end = remember(season.endsAt) { seasonInstant(season.endsAt) } ?: return
    val date = remember(end) { seasonEndDate(end) }
    val modifier = Modifier.fillMaxWidth().background(Paper, RoundedCornerShape(22.dp))
        .padding(horizontal = 18.dp, vertical = 14.dp)
    val label: @Composable () -> Unit = {
        Column {
            Text(tr("До конца сезона", "Season ends in"), color = Ink, fontWeight = FontWeight.ExtraBold)
            Text("$date · UTC+3", color = Muted, fontSize = 14.sp)
        }
    }
    if (wide) {
        Row(modifier, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            label()
            Countdown(end)
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            label()
            Countdown(end)
        }
    }
}

@Composable
private fun Countdown(end: Instant) {
    val remaining by produceState((end - Clock.System.now()).inWholeMilliseconds, end) {
        while (true) {
            val left = (end - Clock.System.now()).inWholeMilliseconds
            value = left
            if (left <= 0) break
            delay((left - 1) % 1000L + 1)
        }
    }
    Text(seasonCountdown(remaining), color = Purple, fontSize = 25.sp, fontWeight = FontWeight.Black)
}
