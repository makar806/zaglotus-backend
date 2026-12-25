package zaglotus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import kotlinx.coroutines.CompletableDeferred

// Every action has a drawn return to the resting pose. Don't let a slow decoder
// wrap to frame zero before the next action is ready.
internal fun repeats(clip: String) = clip == "idle" || clip == "sleeping" || clip == "full"

internal fun transitionMs(from: String, to: String): Int = when {
    from == to -> 0
    from == "sleeping" -> 280
    from == "hungry" || from == "full" -> 190
    from == "stuffed" || from == "refuse" -> 100
    else -> 140
}

private class Track(val name: String) {
    val ready = CompletableDeferred<Unit>()
    val opacity = Animatable(0f)
}

// Keep the outgoing decoder alive until the new one has actually produced a frame.
// Add two weighted premultiplied layers, so the opaque fur stays opaque even mid-blend.
@Composable
internal fun PetPlayer(name: String, modifier: Modifier, started: () -> Unit) {
    val tracks = remember { mutableStateListOf<Track>() }
    val onStart by rememberUpdatedState(started)
    LaunchedEffect(name) {
        val old = tracks.lastOrNull()
        val next = Track(name)
        tracks.add(next)
        next.ready.await()
        onStart()
        if (old != null) {
            next.opacity.animateTo(1f, tween(transitionMs(old.name, name), easing = FastOutSlowInEasing))
        }
        tracks.removeAll { it !== next }
    }
    DisposableEffect(name) {
        onDispose {
            // If interrupted during a blend, retain the dominant visible pose.
            if (tracks.size > 1) tracks.removeAt(if (tracks.last().opacity.value < .5f) 1 else 0)
        }
    }
    Box(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val incoming = tracks.lastOrNull()
        val blending = tracks.size > 1
        for (track in tracks) key(track) {
            val paint = remember { Paint() }
            val layer = if (!blending) Modifier else Modifier.drawWithContent {
                val weight = incoming!!.opacity.value
                val top = track === incoming
                val opacity = if (top) weight else 1f - weight
                if (opacity >= .9999f) drawContent()
                else if (opacity > .0001f) {
                    paint.alpha = opacity
                    paint.blendMode = if (top) BlendMode.Plus else BlendMode.SrcOver
                    val canvas = drawContext.canvas
                    canvas.saveLayer(Rect(0f, 0f, size.width, size.height), paint)
                    try { drawContent() } finally { canvas.restore() }
                }
            }
            PetFrames(track.name, Modifier.fillMaxSize().then(layer)) { track.ready.complete(Unit) }
        }
    }
}
