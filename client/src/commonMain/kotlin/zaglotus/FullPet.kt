package zaglotus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay

internal const val STUFFED_MS = 240 * 25L
internal const val REFUSAL_MS = 140 * 25L

@Composable
internal fun FullPet(modifier: Modifier, refusing: Boolean, settling: Boolean = false, full: Boolean = true) {
    val requests = remember { Channel<Unit>(Channel.CONFLATED) }
    val hovering by rememberUpdatedState(refusing)
    var shakingHead by remember { mutableStateOf(false) }
    // A quick hover requests a complete gesture. Moving away must not cut off the turn.
    LaunchedEffect(refusing) {
        if (refusing && !shakingHead) requests.trySend(Unit)
    }
    LaunchedEffect(settling, full) {
        shakingHead = false
        if (full && !settling) {
            for (request in requests) {
                do {
                    shakingHead = true
                    delay(REFUSAL_MS)
                    shakingHead = false
                    if (hovering) delay(950)
                } while (hovering)
            }
        }
    }
    val play = LocalPlay.current
    val clip = when {
        !full -> LocalPet.current
        settling -> "stuffed"
        shakingHead -> "refuse"
        else -> "full"
    }
    BoxWithConstraints(modifier.clickable(remember { MutableInteractionSource() }, null,
        onClickLabel = if (full) tr("Заглотус сыт", "Zaglotus is full") else tr("Поиграть с Заглотусом", "Play with Zaglotus")) {
        if (!full) play() else if (!shakingHead) requests.trySend(Unit)
    }, contentAlignment = Alignment.BottomCenter) {
        val scale = minOf(maxWidth / 530, maxHeight / 448)
        AnimatedPet(clip, Modifier.size(scale * 530, scale * 448))
    }
}
