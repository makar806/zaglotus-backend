package zaglotus

import android.app.Application
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Bundle
import android.graphics.ColorMatrixColorFilter
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ClientModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("client", 0)
    init {
        initOptions(prefs.getString("theme", null), prefs.getBoolean("english", false)) { theme, en ->
            prefs.edit().putString("theme", theme).putBoolean("english", en).apply()
        }
    }
    val store = Store(prefs.getString("onlineServer", null) ?: ONLINE_SERVER,
        viewModelScope, prefs.getString("onlineToken", null)) { server, token ->
        prefs.edit().putString("onlineServer", server).putString("onlineToken", token).apply()
    }
    override fun onCleared() = store.close()
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<ClientModel>()
    override fun onResume() {
        super.onResume()
        model.store.onForeground()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val store = model.store
            val state by store.state.collectAsState()
            BackHandler(state.screen != Screen.LOGIN && state.screen != Screen.HOME) { store.back() }
            App(store)
        }
    }
}

@Composable
internal actual fun PetFrames(name: String, modifier: Modifier, ready: () -> Unit) {
    val context = LocalContext.current
    val clip by produceState<AnimatedImageDrawable?>(null, name) {
        value = withContext(Dispatchers.IO) {
            ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.assets, "$name.webp")) as AnimatedImageDrawable
        }
    }
    val view = LocalView.current
    val current = clip
    var tick by remember(current) { mutableIntStateOf(0) }
    DisposableEffect(current, view) {
        current?.callback = view
        if (current != null) {
            current.repeatCount = if (repeats(name)) AnimatedImageDrawable.REPEAT_INFINITE else 0
            current.start()
            ready()
        }
        onDispose {
            current?.stop()
            current?.callback = null
        }
    }
    // Draw into the same Compose layer as the light and the card. Keeping the last
    // decoded drawable during IO avoids a blank Android view on clip changes.
    LaunchedEffect(current) {
        if (current == null) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { tick = ((it - start) / 25_000_000L).toInt() }
    }
    val filters = remember { Array(21) { step ->
        if (step == 0) null else ColorMatrixColorFilter(coatMatrix(step / 20f))
    } }
    Canvas(modifier.semantics { contentDescription = tr("Заглотус", "Zaglotus") }) {
        current ?: return@Canvas
        val correction = joyCorrection(name, tick)
        val filter = filters[(correction * 20f + .5f).toInt()]
        if (current.colorFilter !== filter) current.colorFilter = filter
        current.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        current.draw(drawContext.canvas.nativeCanvas)
    }
}
