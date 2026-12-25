package zaglotus

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val pill = RoundedCornerShape(24.dp)

@Composable
internal fun Tabs(s: UiState, store: Store) {
    Row(Modifier.background(Paper, pill).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((target, title) in listOf(Screen.HOME to tr("Главная", "Home"),
            Screen.LEADERBOARD to tr("Рейтинг", "Ranking"), Screen.SETTINGS to tr("Настройки", "Settings"))) {
            val active = s.screen == target
            Box(Modifier.clip(pill).background(if (active) Ink else Paper)
                .selectable(active, enabled = !s.busy, role = Role.Tab) { if (!active) store.open(target) }
                .heightIn(min = 40.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                Text(title, color = if (active) Paper else Muted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun Page(s: UiState, store: Store, title: String, content: @Composable (Boolean) -> Unit) {
    val data = s.dashboard ?: return
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 820.dp
        Column(Modifier.widthIn(max = 1240.dp).fillMaxSize().padding(horizontal = if (wide) 48.dp else 16.dp)) {
            HomeHeader(s, store, data.user.name, wide, s.busy,
                if (s.screen == Screen.LEADERBOARD) store::loadRankings else store::refresh) { store.open(Screen.PROFILE) }
            if (!wide) Tabs(s, store)
            Spacer(Modifier.height(if (wide) 20.dp else 12.dp))
            Text(title, fontSize = if (wide) 34.sp else 26.sp, color = Ink, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(16.dp))
            content(wide)
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Paper, pill).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
        content()
    }
}

@Composable
private fun Appearance() {
    Panel(tr("Цветовая палитра", "Color palette")) {
        Palette.entries.forEach { option ->
            val selected = option == palette
            Row(Modifier.fillMaxWidth().clip(pill).background(option.bg)
                .border(if (selected) 2.dp else 0.dp, if (selected) Purple else option.secondary.copy(.2f), pill)
                .selectable(selected, role = Role.RadioButton) {
                    palette = option
                    saveOptions(option.name, english)
                }.padding(horizontal = 14.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(when (option) {
                    Palette.MANDARIN -> tr("Мандарин", "Mandarin")
                    Palette.NIGHT -> tr("Черничная ночь", "Blueberry night")
                }, Modifier.weight(1f), color = option.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                for (color in listOf(option.action, option.progress, option.accent)) {
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.size(22.dp).background(color, CircleShape))
                }
            }
        }
    }
    Panel(tr("Язык приложения", "App language")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false, true).forEach { en ->
                val selected = en == english
                Box(Modifier.weight(1f).clip(pill).background(if (selected) Ink else Cream)
                    .selectable(selected, role = Role.RadioButton) {
                        english = en
                        saveOptions(palette.name, en)
                    }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                    Text(if (en) "English" else "Русский", color = if (selected) Paper else Ink, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PasswordPanel(s: UiState, store: Store) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    val error = when {
        current.isEmpty() -> tr("Введите текущий пароль.", "Enter your current password.")
        next.length < 8 -> tr("Нужно минимум 8 символов.", "Use at least 8 characters.")
        next.encodeToByteArray().size > 72 -> tr("Пароль длиннее 72 байт UTF-8.", "Password exceeds 72 UTF-8 bytes.")
        next == current -> tr("Выберите другой пароль.", "Choose a different password.")
        next != repeat -> tr("Пароли не совпадают.", "Passwords do not match.")
        else -> null
    }
    Panel(tr("Смена пароля", "Change password")) {
        Text(s.dashboard?.user?.email.orEmpty(), color = Muted)
        for ((i, title) in listOf(tr("Текущий пароль", "Current password"), tr("Новый пароль", "New password"),
            tr("Повторите пароль", "Confirm password")).withIndex()) {
            OutlinedTextField(listOf(current, next, repeat)[i],
                { when (i) { 0 -> current = it; 1 -> next = it; else -> repeat = it } },
                modifier = Modifier.fillMaxWidth(), enabled = !s.busy, singleLine = true,
                label = { Text(title) }, shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(show, { show = it })
            Text(tr("Показать пароли", "Show passwords"), color = Ink)
        }
        if (submitted && error != null) Text(error, color = Danger)
        Button(onClick = {
            submitted = true
            if (error == null) store.changePassword(current, next)
        }, enabled = !s.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = OnAccent)) {
            Text(tr("Изменить пароль", "Change password"), fontWeight = FontWeight.Black)
        }
    }
}

@Composable
internal fun Settings(s: UiState, store: Store) {
    Page(s, store, tr("Настройки", "Settings")) { wide ->
        val spacing = Arrangement.spacedBy(16.dp)
        val password: @Composable () -> Unit = { key(s.passwordRevision) { PasswordPanel(s, store) } }
        if (wide) {
            Row(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 36.dp), horizontalArrangement = spacing) {
                Column(Modifier.weight(1f), verticalArrangement = spacing) { Appearance(); DebugResets(s, store) }
                Column(Modifier.weight(1f)) { password() }
            }
        } else {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 36.dp), verticalArrangement = spacing) {
                Appearance()
                password()
                DebugResets(s, store)
            }
        }
    }
}

@Composable
internal fun Leaderboard(s: UiState, store: Store) {
    Page(s, store, tr("Рейтинг Заглотусов", "Zaglotus ranking")) { wide ->
        val rows = s.rankings
        val me = rows?.indexOfFirst { it.isMe } ?: -1
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (rows == null && s.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Purple) }
            s.dashboard?.season?.let { season ->
                item(key = "season") { SeasonTimer(season, wide) }
            }
            if (me >= 0) item {
                val pet = rows!![me]
                Row(Modifier.fillMaxWidth().background(Mint, pill).padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Место в сезоне", "Season rank"), color = OnAccent, fontWeight = FontWeight.Bold)
                        Text(tr("№ ${me+1} из ${rows.size}", "#${me+1} of ${rows.size}"), fontWeight = FontWeight.Black,
                            color = OnAccent, fontSize = 27.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${pet.seasonXp} XP", color = OnAccent, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        Text(tr("Уровень ${pet.level}", "Level ${pet.level}"), color = OnAccent)
                    }
                }
            }
            item {
                Text(tr("Место зависит от XP за сезон. В новом сезоне личный опыт и уровень сохраняются.",
                    "Ranks use this season’s XP. Your lifetime XP and level carry over."), color = Muted, modifier = Modifier.padding(vertical = 6.dp))
            }
            if (rows == null && !s.busy) item { Button(store::loadRankings) { Text(tr("Повторить", "Retry")) } }
            if (rows != null && rows.isEmpty()) item { Text(tr("В рейтинге пока никого нет.", "No pets yet."), color = Ink) }
            itemsIndexed(rows.orEmpty()) { index, pet ->
                Row(Modifier.fillMaxWidth().background(Paper, pill)
                    .then(if (pet.isMe) Modifier.border(2.dp, Purple, pill) else Modifier)
                    .padding(horizontal = if (wide) 20.dp else 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).background(when (index) {
                        0 -> Orange
                        1 -> Mint
                        2 -> Purple
                        else -> Cream
                    }, CircleShape), contentAlignment = Alignment.Center) {
                        Text((index + 1).toString(), fontWeight = FontWeight.Black,
                            color = when (index) { 0,1 -> OnAccent; 2 -> Paper; else -> Ink })
                    }
                    Column(Modifier.weight(1f)) {
                        Text(pet.name, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                        Text((if (pet.isMe) tr("Вы · ", "You · ") else "") +
                            tr("Уровень ${pet.level}", "Level ${pet.level}"), color = if (pet.isMe) Purple else Muted)
                    }
                    if (wide) Text(tr("Кормлений  ${pet.meals}", "Meals  ${pet.meals}"), Modifier.width(180.dp), color = Muted)
                    Text("${pet.seasonXp} XP", color = Purple, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
private fun DebugResets(s: UiState, store: Store) {
    if (s.dashboard?.debugResetsEnabled != true) return
    var reset by remember { mutableStateOf<Boolean?>(null) }
    var endSeason by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        for (daily in listOf(true, false)) {
            TextButton(onClick = { reset = daily }, enabled = !s.busy && s.pendingId == null,
                modifier = Modifier.weight(1f)) {
                Text(if (daily) tr("Обновить дневной лимит", "Refresh daily limit")
                    else tr("Сбросить уровень", "Reset level"), color = Muted, fontSize = 12.sp)
            }
        }
    }
    if (s.dashboard.season != null) {
        TextButton(
            onClick = { endSeason = true },
            enabled = !s.busy && s.pendingId == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(tr("Принудительно завершить сезон", "Force season end"), color = Danger, fontWeight = FontWeight.Bold)
        }
        if (endSeason) AlertDialog(
            onDismissRequest = { endSeason = false },
            containerColor = Paper,
            title = { Text(tr("Завершить свой сезон?", "End your season?")) },
            text = { Text(tr(
                "Ваши очки сезона обнулятся. Личный опыт, уровень и дневной лимит сохранятся. На других игроков это не повлияет.",
                "Your seasonal XP will reset. You keep your lifetime XP, level and daily allowance. Other players are unaffected.",
            )) },
            confirmButton = {
                TextButton(onClick = {
                    endSeason = false
                    store.debugEndSeason()
                }, enabled = !s.busy && s.pendingId == null) {
                    Text(tr("Завершить сезон", "End season"), color = Danger)
                }
            },
            dismissButton = { TextButton({ endSeason = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
    reset?.let { daily ->
        AlertDialog(onDismissRequest = { reset = null }, containerColor = Paper,
            title = { Text(if (daily) tr("Обновить лимит?", "Refresh limit?")
                else tr("Сбросить уровень?", "Reset level?")) },
            text = { Text(if (daily) tr("Сегодня снова будет доступно 200 XP. Общий опыт сохранится.",
                "Earn up to 200 XP again today. Lifetime XP stays unchanged.")
                else tr("Общий опыт обнулится, питомец вернётся на первый уровень. Кормления и дневной лимит сохранятся.",
                "Lifetime XP will reset to zero and your pet will return to level 1. Meals and daily allowance stay unchanged.")) },
            confirmButton = { TextButton({ reset = null; store.debugReset(daily) }) {
                Text(if (daily) tr("Обновить", "Refresh") else tr("Сбросить", "Reset"), color = Danger)
            } },
            dismissButton = { TextButton({ reset = null }) { Text(tr("Отмена", "Cancel")) } })
    }
}
