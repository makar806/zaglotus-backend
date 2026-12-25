package zaglotus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.CornerRadius
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun AuthLayout(
    registering: Boolean,
    scroll: ScrollState,
    serverSettings: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 580.dp
        val petWidth = minOf(maxWidth * 0.48f, when { compact -> 112.dp; registering && maxHeight < 840.dp -> 132.dp; else -> 164.dp })
        val insets = if (maxWidth < 370.dp) 18.dp else 30.dp
        if (registering && maxWidth > 680.dp) Confetti()
        Box(
            Modifier.fillMaxSize().verticalScroll(scroll).heightIn(min = maxHeight)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 464.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                key(registering) { AuthPet(petWidth, this@BoxWithConstraints.maxHeight) }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = Paper,
                    shadowElevation = 3.dp,
                ) {
                    Column(
                        Modifier.padding(horizontal = insets, vertical = if (compact) 16.dp else 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            tr("Заглотус", "Zaglotus"),
                            color = Purple,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                        )
                        Text(
                            if (registering) tr("Регистрация", "Sign up") else tr("Вход", "Log in"),
                            color = Ink,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center,
                        )
                        content()
                    }
                }
                if (!registering) serverSettings()
            }
        }
    }
}

@Composable
private fun AuthPet(width: Dp, viewport: Dp) {
    val time = remember { Animatable(0f) }
    val fall = remember { Animatable(0f) }
    val taps = remember { Channel<Unit>(Channel.CONFLATED) }
    var clip by remember { mutableStateOf("idle") }
    LaunchedEffect(Unit) {
        time.animateTo(1f, tween(1850, easing = LinearEasing))
        suspend fun tappedDuring(ms: Long) = withTimeoutOrNull(ms) { taps.receive() } != null
        suspend fun celebrate() {
            clip = "happy"
            delay(3200)
            clip = "idle"
        }
        while (true) {
            if (tappedDuring(3400)) {
                celebrate()
                continue
            }
            fall.snapTo(0f)
            fall.animateTo(1f, tween(2450, easing = LinearEasing))
            if (tappedDuring(2400)) celebrate()
            else {
                clip = "hungry"
                if (tappedDuring(7725)) celebrate()
                clip = "idle"
            }
        }
    }
    val shadow = Ink.copy(alpha = 0.13f)
    // Only the initial peek is behind the card. The fall crosses its front face.
    Box(
        Modifier.fillMaxWidth().height(width * 1.15f).zIndex(1f),
        contentAlignment = Alignment.BottomCenter,
    ) {
        PetBackdrop(width)
        Canvas(Modifier.size(width, 10.dp)) {
            val distance = kotlin.math.abs(petOffset(time.value) + fallOffset(fall.value, viewport / width))
            val contact = (1f - distance * 1.7f).coerceIn(0f, 1f)
            val shadowWidth = size.width * (0.50f + .28f * contact)
            drawOval(
                shadow.copy(alpha = shadow.alpha * contact),
                topLeft = Offset((size.width - shadowWidth) / 2f, size.height * 0.55f),
                size = Size(shadowWidth, size.height),
            )
        }
        Box(Modifier.size(width, width * .8f).clickable(
            remember { MutableInteractionSource() }, null, enabled = clip != "happy",
            onClickLabel = tr("Поиграть с Заглотусом", "Play with Zaglotus"),
        ) { taps.trySend(Unit) }, contentAlignment = Alignment.BottomCenter) {
        AnimatedPet(
            clip,
            Modifier.wrapContentSize(Alignment.BottomCenter, unbounded = true)
                .size(width * (530f / 320f), width * (448f / 320f))
                .drawWithContent {
                    if (time.value < 1f) clipRect(bottom = size.height) { this@drawWithContent.drawContent() }
                    else drawContent()
                }
                .graphicsLayer {
                val t = time.value
                val lift = petOffset(t)
                val slip = FastOutSlowInEasing.transform(((t - 0.4f) / 0.22f).coerceIn(0f, 1f))
                val squash = when {
                    t < 0.68f -> 0f
                    t < 0.76f -> 0.17f * sin((t - 0.68f) / 0.08f * PI).toFloat()
                    else -> 0.06f * sin((t - 0.76f) / 0.24f * PI).toFloat()
                }
                val f = fall.value
                val impact = when {
                    f in .68f.. .76f -> .21f * sin(PI * (f - .68f) / .08f).toFloat()
                    f in .91f..1f -> .07f * sin(PI * (f - .91f) / .09f).toFloat()
                    else -> 0f
                }
                transformOrigin = TransformOrigin(0.5f, 416f / 448f)
                val tip = when {
                    f <= .44f -> (f / .44f) * (f / .44f)
                    f < .46f -> 1f
                    else -> ((.68f - f) / .22f).coerceIn(0f, 1f)
                }
                translationX = width.toPx() * ((slip - 1f) * .16f + .24f * tip)
                val drop = fallOffset(f, viewport / width)
                translationY = width.toPx() * (.1f + lift + drop)
                rotationZ = when {
                    t < 0.4f -> -8f
                    t < 0.62f -> -8f + 24f * slip
                    t < 0.68f -> 16f * (0.68f - t) / 0.06f
                    else -> -squash * 35f + tip * 52f - impact * 25f
                }
                scaleX = 1f + (squash + impact) * .65f
                scaleY = 1f - squash - impact
            },
        )
        }
    }
}

// The switch from below the card to above the viewport happens entirely off-screen.
internal fun fallOffset(t: Float, height: Float): Float = when {
    t < .13f -> -.045f * sin(PI * t / .13f).toFloat()
    t < .44f -> (height + 1f) * ((t - .13f) / .31f).let { it * it }
    t < .46f -> height + 1f
    t < .68f -> maxOf(1.35f, height * .52f) * (((t - .46f) / .22f).let { it * it } - 1f)
    t < .76f -> 0f
    t < .91f -> -.56f * ((t - .76f) / .15f).let { it * (1f - it) }
    else -> 0f
}

// Vertical displacement in body widths, measured down from the card edge.
private fun petOffset(t: Float): Float = when {
    t < 0.28f -> 0.82f - 0.46f * FastOutSlowInEasing.transform(t / 0.28f)
    t < 0.4f -> 0.36f
    t < 0.58f -> 0.36f - 0.61f * FastOutSlowInEasing.transform((t - 0.4f) / 0.18f)
    t < 0.68f -> -0.25f + 0.25f * ((t - 0.58f) / 0.1f).let { it * it }
    t < 0.76f -> 0f
    else -> -0.09f * sin((t - 0.76f) / 0.24f * PI).toFloat()
}

@Composable
private fun PetBackdrop(width: Dp) {
    val accent = if (palette == Palette.NIGHT) Purple else Orange
    val violet = Purple
    val mint = Mint
    Canvas(Modifier.fillMaxSize()) {
        val w = width.toPx()
        val x = center.x
        val y = size.height
        clipRect {
            drawOval(accent.copy(alpha = .17f), Offset(x - .76f*w, y - .97f*w), Size(1.52f*w, 1.26f*w))
        }
        fun star(dx: Float, dy: Float, r: Float, color: Color) {
            val a = x + w * dx
            val b = y - w * dy
            val s = w * r
            drawPath(Path().apply {
                moveTo(a, b-s)
                quadraticTo(a+.12f*s,b-.12f*s,a+.82f*s,b)
                quadraticTo(a+.12f*s,b+.12f*s,a,b+s)
                quadraticTo(a-.12f*s,b+.12f*s,a-.82f*s,b)
                quadraticTo(a-.12f*s,b-.12f*s,a,b-s)
                close()
            }, color)
        }
        star(-.69f,.65f,.077f,violet)
        star(.64f,.35f,.074f,accent)
        star(.42f,.92f,.047f,mint)
        drawCircle(accent, w*.021f, Offset(x-.53f*w,y-.87f*w))
        drawCircle(violet.copy(alpha=.65f), w*.016f, Offset(x+.75f*w,y-.57f*w))
    }
}

@Composable
private fun Confetti() {
    val colors = listOf(Orange, Purple, Mint)
    Canvas(Modifier.fillMaxSize()) {
        // Small checked deadline slips in the wide margins, outside the form.
        val margin = center.x - 232.dp.toPx()
        val w = minOf(margin * .36f, 88.dp.toPx())
        repeat(6) { i ->
            val left = i < 3
            val dx = margin * listOf(.37f,.71f,.29f)[i%3]
            val x = if (left) dx else size.width - dx
            val y = size.height * (.16f + .3f * (i%3) + if (left) 0f else .09f)
            val color = colors[(i + if (left) 0 else 1)%3]
            rotate(if (i%2 == 0) -19f else 17f, Offset(x,y)) {
                drawRoundRect(color.copy(alpha=.15f), Offset(x-.5f*w,y-.31f*w), Size(w,.62f*w), CornerRadius(.12f*w))
                val ink = color.copy(alpha=.58f)
                fun line(a:Float,b:Float,c:Float,d:Float) =
                    drawLine(ink, Offset(x+a*w,y+b*w),Offset(x+c*w,y+d*w),w*.055f,StrokeCap.Round)
                line(-.35f,0f,-.27f,.08f)
                line(-.27f,.08f,-.14f,-.09f)
                line(.02f,-.06f,.34f,-.06f)
                line(.02f,.08f,.23f,.08f)
            }
        }
    }
}
