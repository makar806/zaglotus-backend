package zaglotus

import androidx.compose.foundation.*
import kotlinx.datetime.Clock
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.Font
import zaglotus.resources.*

internal val LocalPet = compositionLocalOf { "idle" }
internal val LocalPlay = compositionLocalOf<() -> Unit> { {} }

@Composable
fun App(store: Store) {
    val s by store.state.collectAsState()
    val font = FontFamily(Font(Res.font.nunito500, FontWeight.Medium),
        Font(Res.font.nunito700, FontWeight.Bold), Font(Res.font.nunito900, FontWeight.Black))
    val styles = remember(font) {
        with(Typography()) {
            Typography(displayLarge.copy(fontFamily = font), displayMedium.copy(fontFamily = font),
                displaySmall.copy(fontFamily = font), headlineLarge.copy(fontFamily = font),
                headlineMedium.copy(fontFamily = font), headlineSmall.copy(fontFamily = font),
                titleLarge.copy(fontFamily = font), titleMedium.copy(fontFamily = font),
                titleSmall.copy(fontFamily = font), bodyLarge.copy(fontFamily = font),
                bodyMedium.copy(fontFamily = font), bodySmall.copy(fontFamily = font),
                labelLarge.copy(fontFamily = font), labelMedium.copy(fontFamily = font), labelSmall.copy(fontFamily = font))
        }
    }
    var animation by remember { mutableStateOf("idle") }
    var taps by remember { mutableIntStateOf(0) }
    val summary = s.dashboard?.season?.pending?.firstOrNull()?.takeIf {
        s.screen == Screen.HOME || s.screen == Screen.LEADERBOARD
    }
    val actions = remember(s.screen, summary?.id) { Channel<Pair<String, Boolean>>(Channel.UNLIMITED) }
    var lastEvent by remember { mutableLongStateOf(0) }
    // The server accounts rewards by UTC day. Refresh an open session on rollover.
    LaunchedEffect(store) {
        fun day() = Clock.System.now().epochSeconds / 86400
        var seen = day()
        while (true) {
            delay(15000)
            val state = store.state.value
            if (seen != day() && !state.busy && state.screen == Screen.HOME) {
                seen = day()
                store.refresh()
            }
        }
    }
    LaunchedEffect(actions, s.eventId) {
        if (s.screen == Screen.HOME && s.eventId != lastEvent && summary == null) {
            lastEvent = s.eventId
            s.animation?.let { actions.send(it to ((s.dashboard?.pet?.dailyXp ?: 0) >= DAILY_XP_LIMIT)) }
        }
    }
    // A meal can arrive mid-jump. Queue the event until landing instead of
    // cancelling the old motion in mid-air. Idle gestures remain interruptible.
    LaunchedEffect(actions) {
        animation = "idle"
        if (s.screen != Screen.HOME || summary != null) return@LaunchedEffect
        suspend fun play(name: String, ms: Long) {
            if (animation == name) { animation = "idle"; delay(170) }
            animation = name
            delay(ms)
        }
        suspend fun rest(name: String, ms: Long): Pair<String, Boolean>? {
            animation = name
            return withTimeoutOrNull(ms) { actions.receive() }
        }
        while (true) {
            val (action, becomesFull) = actions.tryReceive().getOrNull()
                ?: rest("idle", 12600) ?: rest("hungry", 7725) ?: rest("idle", 29400)
                ?: run { animation = "sleeping"; actions.receive() }
            when (action) {
                "level_up" -> { play("eating", 3900); play("level_up", 3975) }
                "eating" -> play("eating", 3900)
                "happy" -> play("happy", 3200)
                "spin" -> play("spin", 2600)
                "refuse" -> play("refuse", REFUSAL_MS)
                "poison" -> play("poison", POISON_MS)
            }
            if (becomesFull && action in listOf("eating", "level_up")) play("stuffed", STUFFED_MS)
        }
    }
    LaunchedEffect(s.message, s.error, s.busy) {
        if (s.message != null && s.error == null && !s.busy) {
            delay(3500)
            store.dismiss()
        }
    }
    // Short network requests (especially switching tabs) should not flash a modal.
    var showLoading by remember { mutableStateOf(false) }
    LaunchedEffect(s.busy) {
        showLoading = false
        if (s.busy) { delay(300); showLoading = true }
    }
    val base = if (palette == Palette.NIGHT) darkColorScheme() else lightColorScheme()
    MaterialTheme(base.copy(primary = Purple, onPrimary = Paper, background = Cream, surface = Paper,
        surfaceContainerHigh = Paper, onSurfaceVariant = Muted,
        onSurface = Ink, onBackground = Ink, error = Danger), typography = styles) {
        CompositionLocalProvider(LocalContentColor provides Ink, LocalPet provides (
            if (s.screen == Screen.HOME && s.eventId != lastEvent && animation in listOf("idle", "hungry", "sleeping")) when (s.animation) {
                "eating", "level_up" -> "eating"
                "poison" -> "poison"
                else -> animation
            } else animation
        ), LocalPlay provides {
            if (!s.busy && animation in listOf("idle", "hungry", "sleeping")) { taps++; actions.trySend((if (taps % 2 == 1) "happy" else "spin") to false) }
        }) {
            Box(Modifier.fillMaxSize().background(Cream).safeDrawingPadding().imePadding()) {
                key(english, palette, if (s.screen == Screen.REGISTER) Screen.LOGIN else s.screen, s.selected?.id) {
                    when {
                        summary != null -> key(summary.id) {
                            SeasonRecap(requireNotNull(s.dashboard), summary, s.busy) { store.ackSeason(summary.id) }
                        }
                        s.screen == Screen.SETTINGS -> Settings(s, store)
                        s.screen == Screen.LEADERBOARD -> Leaderboard(s, store)
                        s.screen != Screen.HOME -> Forms(s, store)
                        s.dashboard != null -> Home(s, store)
                        !s.busy -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(tr("Не удалось загрузить данные", "Couldn’t load your data"), fontWeight = FontWeight.Bold)
                            Button(store::refresh) { Text(tr("Повторить", "Try again")) }
                            TextButton(store::logout) { Text(tr("Выйти из аккаунта", "Log out")) }
                        }
                    }
                }
                if (s.busy && showLoading && s.screen != Screen.LEADERBOARD && summary == null) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .14f))
                        .clickable(remember { MutableInteractionSource() }, null) {}, contentAlignment = Alignment.Center) {
                        Row(Modifier.background(Paper, RoundedCornerShape(18.dp)).padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(s.loading ?: tr("Загрузка…", "Loading…"))
                        }
                    }
                } else if (!s.busy) (s.error ?: s.message)?.let { notice ->
                    Snackbar(Modifier.align(Alignment.BottomCenter).widthIn(max = 540.dp).padding(12.dp),
                        shape = RoundedCornerShape(16.dp), containerColor = if (s.error != null) Color(0xFFA72D35) else OnAccent,
                        contentColor = Color.White, action = {
                            TextButton(store::dismiss) { Text(tr("Понятно", "Got it"), color = Color.White) }
                        }) { Text(notice) }
                }
            }
        }
    }
}

@Composable
fun Mascot(modifier: Modifier = Modifier) {
    val name = LocalPet.current
    BoxWithConstraints(modifier.clickable(remember { MutableInteractionSource() }, null,
        onClickLabel = tr("Поиграть с Заглотусом", "Play with Zaglotus"), onClick = LocalPlay.current), contentAlignment = Alignment.BottomCenter) {
        val scale = minOf(maxWidth / 530, maxHeight / 448)
        // A shared canvas keeps the feet fixed when an animation changes.
        AnimatedPet(name, Modifier.size(scale * 530, scale * 448))
    }
}

@Composable
internal fun AnimatedPet(name: String, modifier: Modifier, started: () -> Unit = {}) {
    // A fixed pool of light above the left cheek. SrcAtop shades only the sprite,
    // preserving the alpha of its soft edges as it moves through the light.
    val lit = if (palette != Palette.NIGHT) modifier else modifier
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val shade = Brush.radialGradient(
                0f to Color(0x07130E15),
                .43f to Color(0x23130E15),
                .76f to Color(0x5D130E15),
                1f to Color(0x88130E15),
                center = Offset(size.width * .37f, size.height * .35f),
                radius = size.height * .69f,
            )
            onDrawWithContent {
                drawContent()
                drawRect(shade, blendMode = BlendMode.SrcAtop)
            }
        }
    PetPlayer(name, lit, started)
}

@Composable
internal expect fun PetFrames(name: String, modifier: Modifier, ready: () -> Unit)

// The laughing pose was painted with a warmer palette. Follow its expression curve
// and match the resting coat without tinting the neutral start and end frames.
internal fun joyCorrection(name: String, frame: Int): Float {
    fun ease(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    return when (name) {
        "happy" -> ease((frame - 10) / 10f) * (1 - ease((frame - 100) / 14f))
        "spin" -> ease((frame - 11) / 10f) * (1 - ease((frame - 76) / 13f))
        else -> 0f
    }
}

internal fun coatMatrix(f: Float) = floatArrayOf(
    1f + .012f * f, 0f, 0f, 0f, 0f,
    0f, 1f + .102f * f, 0f, 0f, 0f,
    0f, 0f, 1f + .16f * f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)
