package zaglotus

import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.*
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import kotlinx.coroutines.*
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import java.awt.Dimension
import java.util.prefs.Preferences

fun main() = application {
    val scope = rememberCoroutineScope()
    val store = remember {
        val prefs = Preferences.userRoot().node("ru/zaglotus/client")
        initOptions(prefs.get("theme", null), prefs.getBoolean("english", false)) { theme, en ->
            prefs.put("theme", theme)
            prefs.putBoolean("english", en)
        }
        Store(prefs.get("onlineServer", ONLINE_SERVER), scope, prefs.get("onlineToken", null)) { server, token ->
            prefs.put("onlineServer", server)
            if (token == null) prefs.remove("onlineToken") else prefs.put("onlineToken", token)
        }
    }
    DisposableEffect(store) { onDispose { store.close() } }
    val launcher = remember {
        val bytes = checkNotNull(Store::class.java.getResourceAsStream("/zaglotus.png")).use { it.readBytes() }
        BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
    }
    Window(icon = launcher, onCloseRequest = ::exitApplication, title = tr("Заглотус", "Zaglotus"),
        state = rememberWindowState(width = 1120.dp, height = 800.dp),
        onPreviewKeyEvent = {
            if (it.key == Key.Escape && it.type == KeyEventType.KeyUp) {
                store.back()
                true
            } else false
        }) {
        window.minimumSize = Dimension(360, 540)
        App(store)
    }
}

@Composable
internal actual fun PetFrames(name: String, modifier: Modifier, ready: () -> Unit) {
    val paint = remember { org.jetbrains.skia.Paint() }
    DisposableEffect(paint) { onDispose { paint.close() } }
    var correction = -1f
    var frame by remember { mutableStateOf<Image?>(null) }
    DisposableEffect(Unit) { onDispose { frame?.close(); frame = null } }
    LaunchedEffect(name) {
        withContext(Dispatchers.Default) {
            val bytes = checkNotNull(Store::class.java.getResourceAsStream("/$name.webp")).use { it.readBytes() }
            Data.makeFromBytes(bytes).use { data ->
                Codec.makeFromData(data).use { codec ->
                    val count = codec.frameCount
                    val start = System.nanoTime()
                    while (isActive) {
                        // Independent 25 ms WebP frames. Skip late frames instead of accumulating lag.
                        val tick = (System.nanoTime() - start) / 25_000_000L
                        Bitmap().use { bitmap ->
                            bitmap.allocPixels(codec.imageInfo)
                            val index = if (!repeats(name))
                                tick.coerceAtMost(count - 1L).toInt()
                            else (tick % count).toInt()
                            codec.readPixels(bitmap, index)
                            bitmap.setImmutable()
                            // Drawing and releasing the previous snapshot both happen on the UI thread.
                            withContext(Dispatchers.Main.immediate) {
                                val f = joyCorrection(name, index)
                                if (correction != f) {
                                    correction = f
                                    if (f == 0f) paint.colorFilter = null
                                    else org.jetbrains.skia.ColorFilter.makeMatrix(
                                        org.jetbrains.skia.ColorMatrix(*coatMatrix(f))
                                    ).use { paint.colorFilter = it }
                                }
                                val previous = frame
                                frame = Image.makeFromBitmap(bitmap)
                                if (previous == null) ready()
                                previous?.close()
                            }
                        }
                        delay(maxOf(1L, 25 * (tick + 1) - (System.nanoTime() - start) / 1_000_000L))
                    }
                }
            }
        }
    }
    Canvas(modifier.semantics { contentDescription = tr("Заглотус", "Zaglotus") }) {
        frame?.let { drawContext.canvas.nativeCanvas.drawImageRect(
            it, Rect.makeWH(it.width.toFloat(), it.height.toFloat()), Rect.makeWH(size.width, size.height),
            org.jetbrains.skia.SamplingMode.MITCHELL, paint, true
        ) }
    }
}
