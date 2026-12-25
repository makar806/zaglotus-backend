package zaglotus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

@Composable
fun Forms(s: UiState, store: Store) {
    val enabled = !s.busy && s.loading == null
    if (s.screen == Screen.LOGIN || s.screen == Screen.REGISTER) {
        AuthForm(s, store, enabled)
        return
    }
    val scroll = rememberScrollState()
    Box(
        Modifier.fillMaxSize().background(Cream).imePadding().verticalScroll(scroll)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 540.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TextButton(onClick = { store.back() }, enabled = enabled) {
                Text(tr("‹  Назад", "‹  Back"), color = Ink, fontWeight = FontWeight.Bold)
            }
            when (s.screen) {
                Screen.PROFILE -> s.dashboard?.let { ProfileForm(it, store, enabled) }
                Screen.DETAIL -> s.selected?.let { task ->
                    s.dashboard?.pet?.let { DeadlineDetails(task, store, enabled, it) }
                }
                Screen.CREATE -> DeadlineForm(null, store, enabled)
                Screen.EDIT -> s.selected?.let {
                    if (overdueNow(it)) Text(overdueLocked(), color = Danger)
                    else DeadlineForm(it, store, enabled)
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun FormTitle(title: String) {
    Text(
        title,
        color = Ink,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.ExtraBold,
    )
}

@Composable
private fun FormPanel(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Paper,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 1.dp,
    ) {
        Column(
            Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun FormButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    color: Color = Orange,
    prominent: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 50.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = if (color == Cream) Ink else OnAccent,
        ),
    ) {
        Text(
            label,
            fontWeight = FontWeight.ExtraBold,
            style = if (prominent) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun FormField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    error: String? = null,
    hint: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
    multiline: Boolean = false,
    onDone: (() -> Unit)? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val focus = LocalFocusManager.current
    var reveal by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        enabled = enabled,
        label = { Text(label) },
        placeholder = { if (hint != null) Text(hint, color = Muted) },
        isError = error != null,
        supportingText = if (error == null) null else { { Text(error, color = Danger) } },
        shape = RoundedCornerShape(15.dp),
        colors = fieldColors(),
        singleLine = !multiline,
        minLines = if (multiline) 3 else 1,
        maxLines = if (multiline) 5 else 1,
        visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (secret) {
            {
                TextButton(onClick = { reveal = !reveal }, enabled = enabled) {
                    Text(if (reveal) tr("Скрыть", "Hide") else tr("Показать", "Show"), color = Purple)
                }
            }
        } else null,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            imeAction = when {
                multiline -> ImeAction.Default
                onDone != null -> ImeAction.Done
                else -> ImeAction.Next
            },
        ),
        keyboardActions = KeyboardActions(
            onNext = { focus.moveFocus(FocusDirection.Next) },
            onDone = {
                focus.clearFocus()
                if (enabled) onDone?.invoke()
            },
        ),
    )
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Purple,
    unfocusedBorderColor = Muted.copy(alpha = 0.4f),
    focusedLabelColor = Purple,
    unfocusedLabelColor = Muted,
    focusedTextColor = Ink,
    unfocusedTextColor = Ink,
    errorBorderColor = Danger,
    errorLabelColor = Danger,
)

@Composable
private fun DeadlineField(
    label: String,
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    mask: DeadlineMask,
    enabled: Boolean,
    hint: String,
    invalid: Boolean,
    modifier: Modifier,
    onDone: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(mask.edit(value, it)) },
        modifier = modifier,
        enabled = enabled,
        label = { Text(label) },
        placeholder = { Text(hint, color = Muted) },
        isError = invalid,
        supportingText = if (invalid) { { Text(hint, color = Danger) } } else null,
        shape = RoundedCornerShape(15.dp),
        colors = fieldColors(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onNext = { focus.moveFocus(FocusDirection.Next) },
            onDone = {
                focus.clearFocus()
                if (enabled) onDone?.invoke()
            },
        ),
    )
}

private val emailPattern = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
private val addressPattern = Regex(
    "^https?://(?:\\[[0-9a-fA-F:]+\\]|[^\\s:/?#@]+)(?::([0-9]{1,5}))?(?:/[^\\s?#]*)?$",
)

private fun validServer(server: String): Boolean {
    val match = addressPattern.matchEntire(server.trim()) ?: return false
    val port = match.groupValues[1]
    return port.isEmpty() || port.toInt() in 1..65535
}

@Composable
private fun AuthForm(s: UiState, store: Store, enabled: Boolean) {
    val registering = s.screen == Screen.REGISTER
    var server by rememberSaveable(s.server) { mutableStateOf(s.server) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var petName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable(s.screen) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val serverError = if (!validServer(server)) tr("Укажите адрес вида http://localhost:8081", "Enter an address like http://localhost:8081") else null
    val nameError = if (registering && name.trim().length !in 2..50) tr("От 2 до 50 символов", "2 to 50 characters") else null
    val petError = if (registering && petName.trim().length !in 2..30) tr("От 2 до 30 символов", "2 to 30 characters") else null
    val emailError = if (email.trim().length > 254 || !emailPattern.matches(email.trim())) {
        tr("Проверьте адрес электронной почты", "Check your email address")
    } else null
    val passwordError = when {
        password.length < 8 -> tr("Минимум 8 символов", "At least 8 characters")
        password.encodeToByteArray().size > 72 -> tr("Не более 72 байт UTF-8", "Up to 72 UTF-8 bytes")
        else -> null
    }
    fun submit() {
        if (!enabled) return
        focus.clearFocus()
        submitted = true
        if (serverError != null) settings = true
        if (listOf(serverError, nameError, petError, emailError, passwordError).any { it != null }) return
        val address = server.trim().trimEnd('/')
        if (registering) {
            store.register(address, name.trim(), email.trim(), password, petName.trim())
        } else {
            store.login(address, email.trim(), password)
        }
    }

    val serverField = remember { BringIntoViewRequester() }
    val scroll = rememberScrollState()
    LaunchedEffect(s.screen) {
        scroll.scrollTo(0)
    }
    LaunchedEffect(settings, submitted, registering) {
        if (settings && !registering) serverField.bringIntoView()
    }
    AuthLayout(registering, scroll, serverSettings = {
        TextButton(onClick = { settings = !settings }, enabled = enabled) {
            Text(
                if (settings) tr("Скрыть настройки сервера", "Hide server settings") else tr("Адрес сервера", "Server address"),
                color = Muted,
            )
        }
        if (settings) {
            FormField(
                tr("Адрес сервера", "Server address"), server, { server = it }, enabled,
                serverError.takeIf { submitted }, keyboard = KeyboardType.Uri,
                onDone = { if (serverError == null) settings = false else submitted = true },
                modifier = Modifier.fillMaxWidth().bringIntoViewRequester(serverField),
            )
        }
    }) {
        if (registering) {
            FormField(tr("Ваше имя", "Your name"), name, { name = it }, enabled, nameError.takeIf { submitted })
            FormField(tr("Имя питомца", "Pet name"), petName, { petName = it }, enabled, petError.takeIf { submitted })
        }
        FormField(
            tr("Электронная почта", "Email"), email, { email = it }, enabled,
            emailError.takeIf { submitted }, keyboard = KeyboardType.Email,
        )
        FormField(
            tr("Пароль", "Password"), password, { password = it }, enabled, passwordError.takeIf { submitted },
            hint = tr("От 8 символов", "At least 8 characters"), secret = true, keyboard = KeyboardType.Password, onDone = ::submit,
        )
        FormButton(
            if (registering) tr("Создать аккаунт", "Create account") else tr("Войти", "Log in"),
            enabled, ::submit, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), prominent = true,
        )
        TextButton(
            onClick = {
                focus.clearFocus()
                if (!registering && serverError != null) {
                    settings = true
                    submitted = true
                } else {
                    settings = false
                    store.open(if (registering) Screen.LOGIN else Screen.REGISTER)
                }
            },
            modifier = Modifier.align(Alignment.CenterHorizontally),
            enabled = enabled,
        ) {
            Text(
                if (registering) tr("Уже есть аккаунт? Войти", "Already have an account? Log in") else tr("Зарегистрироваться", "Sign up"),
                color = Purple, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun ProfileForm(dashboard: Dashboard, store: Store, enabled: Boolean) {
    FormTitle(tr("Профиль", "Profile"))
    FormPanel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(52.dp).background(Mint, CircleShape), contentAlignment = Alignment.Center) {
                Text(dashboard.user.name.take(1).uppercase(), color = OnAccent, style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f)) {
                Text(dashboard.user.name, color = Ink, style = MaterialTheme.typography.titleLarge)
                Text(dashboard.user.email, color = Muted)
            }
        }
        TicketDivider()
        Text(dashboard.pet.name, color = Ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(tr("Уровень ${dashboard.pet.level}  ·  ${dashboard.pet.experience} XP", "Level ${dashboard.pet.level}  ·  ${dashboard.pet.experience} XP"), color = Purple, fontWeight = FontWeight.Bold)
        Text(tr("Съедено дедлайнов  ${dashboard.pet.meals}", "Deadlines eaten  ${dashboard.pet.meals}"), color = Muted)
    }
    FormPanel {
        Text(tr("Достижения", "Achievements"), color = Ink, fontWeight = FontWeight.Black,
            style = MaterialTheme.typography.titleLarge)
        val pet = dashboard.pet
        val hard = dashboard.deadlines.count { it.status == "COMPLETED" && it.difficulty == "HARD" }
        val goals = listOf(
            Triple(tr("Первый кусочек", "First bite"), pet.meals, 1),
            Triple(tr("Десять обедов", "Ten lunches"), pet.meals, 10),
            Triple(tr("Три сложных дела", "Three hard tasks"), hard, 3),
            Triple(tr("Пятый уровень", "Level five"), pet.level, 5)
        )
        goals.forEach { (name, value, goal) ->
            val done = value >= goal
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(36.dp).background(if (done) Mint else Cream, CircleShape), contentAlignment = Alignment.Center) {
                    Text(if (done) "★" else "☆", color = if (done) OnAccent else Muted)
                }
                Text(name, Modifier.weight(1f), color = Ink, fontWeight = FontWeight.Bold)
                Text("${value.coerceAtMost(goal)} / $goal", color = if (done) Purple else Muted)
            }
        }
    }
    TextButton(onClick = { store.logout() }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(tr("Выйти из аккаунта", "Log out"), color = Danger, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TicketDivider() {
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        drawLine(
            color = Muted.copy(alpha = 0.5f),
            start = Offset(0f, size.height / 2),
            end = Offset(size.width, size.height / 2),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
        )
    }
}

private data class DifficultyOption(val code: String, val label: String, val reward: Int)

private val difficultyOptions get() = listOf(
    DifficultyOption("EASY", tr("Лёгкая", "Easy"), 20),
    DifficultyOption("MEDIUM", tr("Средняя", "Medium"), 50),
    DifficultyOption("HARD", tr("Сложная", "Hard"), 100),
)

private fun dateText(value: LocalDateTime): String =
    "${value.dayOfMonth.toString().padStart(2, '0')}.${value.monthNumber.toString().padStart(2, '0')}.${value.year}"

private fun timeText(value: LocalDateTime): String =
    "${value.hour.toString().padStart(2, '0')}:${value.minute.toString().padStart(2, '0')}"

private fun localTime(iso: String): LocalDateTime? = runCatching {
    Instant.parse(iso).toLocalDateTime(TimeZone.currentSystemDefault())
}.getOrNull()

@Composable
private fun DeadlineDetails(deadline: Deadline, store: Store, enabled: Boolean, pet: Pet) {
    val open = deadline.status == "OPEN"
    val late = overdueNow(deadline)
    val option = difficultyOptions.firstOrNull { it.code == deadline.difficulty }
    val xp = availableXp(option?.reward ?: 0, pet.dailyXp)
    val local = remember(deadline.dueAt) { localTime(deadline.dueAt) }
    var confirmation by rememberSaveable(deadline.id) { mutableStateOf<String?>(null) }
    FormTitle(tr("Дедлайн", "Deadline"))
    FormPanel {
        Text(deadline.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text(
            local?.let { "${dateText(it)}  ·  ${timeText(it)}" } ?: deadline.dueAt,
            color = Muted,
        )
        deadline.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = Ink) }
        TicketDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(option?.label ?: deadline.difficulty, color = Ink, modifier = Modifier.weight(1f))
            Text(
                when {
                    late -> deadline.poisonLabel(pet.experience)
                    !open -> tr("Закрыт", "Completed")
                    xp == 0 -> "0 XP"
                    else -> "+$xp XP"
                },
                color = if (late) Danger else Purple,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
    if (open) {
        if (late) Text(overdueLocked(), color = Muted)
        FormButton(tr("Закрыть дедлайн", "Complete deadline"), enabled, { if (late || deadline.isOverdue() || xp == 0) store.complete(deadline.id) else confirmation = "complete" }, color = if (late) Orange else Mint)
        if (!late) {
            FormButton(tr("Изменить", "Edit"), enabled, { store.open(Screen.EDIT) })
            TextButton(onClick = { confirmation = "delete" }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(tr("Удалить", "Delete"), color = Danger)
            }
        }
    }
    confirmation?.takeUnless { it == "delete" && late }?.let { action ->
        val deleting = action == "delete"
        AlertDialog(
            onDismissRequest = { if (enabled) confirmation = null },
            containerColor = Paper,
            title = { Text(when {
                deleting -> tr("Удалить дедлайн?", "Delete deadline?")
                else -> tr("Закрыть дедлайн?", "Complete deadline?")
            }, color = if (late) Danger else Ink) },
            text = {
                Text(
                    if (deleting) tr("Дедлайн исчезнет из списка без награды.", "The deadline will disappear from your list without a reward.")
                    else if (late) deadline.poisonLabel(pet.experience)
                    else if (xp == 0) tr("Заглотус сыт. Дедлайн останется открытым.", "Zaglotus is full. The deadline stays open.")
                    else tr("Питомец съест дедлайн и получит $xp XP.", "Your pet will eat the deadline and earn $xp XP."),
                    color = Ink,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = enabled,
                    onClick = {
                        confirmation = null
                        if (deleting) store.delete(deadline.id) else store.complete(deadline.id)
                    },
                ) {
                    Text(when {
                        deleting -> tr("Удалить", "Delete")
                        else -> tr("Закрыть", "Complete")
                    }, color = if (deleting || late) Danger else Purple)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmation = null }, enabled = enabled) { Text(tr("Отмена", "Cancel"), color = Ink) }
            },
        )
    }
}

private fun readDate(text: String): LocalDate? {
    val fields = text.trim().split('.')
    if (fields.size != 3 || fields[2].length != 4 || fields.take(2).any { it.length !in 1..2 }) return null
    if (fields.any { part -> part.any { it !in '0'..'9' } }) return null
    val day = fields[0].toIntOrNull() ?: return null
    val month = fields[1].toIntOrNull() ?: return null
    val year = fields[2].toIntOrNull() ?: return null
    return runCatching { LocalDate(year, month, day) }.getOrNull()
}

private fun readTime(text: String): LocalTime? {
    val fields = text.trim().split(':')
    if (fields.size != 2 || fields[0].length !in 1..2 || fields[1].length != 2) return null
    if (fields.any { part -> part.any { it !in '0'..'9' } }) return null
    val hours = fields[0].toIntOrNull() ?: return null
    val minutes = fields[1].toIntOrNull() ?: return null
    return runCatching { LocalTime(hours, minutes) }.getOrNull()
}

@Composable
private fun DeadlineForm(existing: Deadline?, store: Store, enabled: Boolean) {
    val id = existing?.id
    val initial = remember(id) { existing?.dueAt?.let(::localTime) }
    var title by rememberSaveable(id) { mutableStateOf(existing?.title.orEmpty()) }
    var description by rememberSaveable(id) { mutableStateOf(existing?.description.orEmpty()) }
    var date by rememberSaveable(id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial?.let(::dateText).orEmpty()))
    }
    var time by rememberSaveable(id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial?.let(::timeText).orEmpty()))
    }
    var difficulty by rememberSaveable(id) { mutableStateOf(existing?.difficulty ?: "MEDIUM") }
    var submitted by rememberSaveable(id) { mutableStateOf(false) }
    var dueError by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val titleError = if (title.trim().length !in 2..120) tr("От 2 до 120 символов", "2 to 120 characters") else null
    val descriptionError = if (description.trim().length > 1000) tr("Не более 1000 символов", "Up to 1,000 characters") else null
    val parsedDate = readDate(date.text)
    val parsedTime = readTime(time.text)
    fun submit() {
        if (!enabled) return
        submitted = true
        focus.clearFocus()
        if (titleError != null || descriptionError != null || parsedDate == null || parsedTime == null) return
        val zone = TimeZone.currentSystemDefault()
        val local = LocalDateTime(parsedDate, parsedTime)
        val due = if (existing != null && initial == local) Instant.parse(existing.dueAt) else local.toInstant(zone)
        dueError = when {
            due.toLocalDateTime(zone) != local -> tr("Такого времени нет в вашем часовом поясе", "This time doesn’t exist in your time zone")
            due <= Clock.System.now() -> tr("Выберите время в будущем", "Choose a time in the future")
            else -> null
        }
        if (dueError == null) {
            store.save(Draft(title.trim(), due.toString(), difficulty, description.trim().ifEmpty { null }))
        }
    }
    FormTitle(if (existing == null) tr("Новый дедлайн", "New deadline") else tr("Изменить дедлайн", "Edit deadline"))
    FormPanel {
        FormField(tr("Название", "Title"), title, { title = it }, enabled, titleError.takeIf { submitted })
        FormField(
            tr("Описание", "Description"), description, { description = it }, enabled,
            descriptionError.takeIf { submitted }, hint = tr("Необязательно", "Optional"), multiline = true,
        )
        Text(tr("Местное время", "Local time"), color = Muted, fontWeight = FontWeight.Bold)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 350.dp
            val dateField: @Composable (Modifier) -> Unit = { modifier ->
                DeadlineField(
                    label = tr("Дата", "Date"),
                    value = date,
                    onChange = {
                        if (date.text != it.text) dueError = null
                        date = it
                    },
                    mask = DeadlineMask.DATE,
                    enabled = enabled,
                    hint = tr("ДД.ММ.ГГГГ", "DD.MM.YYYY"),
                    invalid = submitted && parsedDate == null,
                    modifier = modifier,
                )
            }
            val timeField: @Composable (Modifier) -> Unit = { modifier ->
                DeadlineField(
                    label = tr("Время", "Time"),
                    value = time,
                    onChange = {
                        if (time.text != it.text) dueError = null
                        time = it
                    },
                    mask = DeadlineMask.TIME,
                    enabled = enabled,
                    hint = tr("ЧЧ:ММ", "HH:MM"),
                    invalid = submitted && parsedTime == null,
                    modifier = modifier,
                    onDone = ::submit,
                )
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    dateField(Modifier.weight(1.3f))
                    timeField(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    dateField(Modifier.fillMaxWidth())
                    timeField(Modifier.fillMaxWidth())
                }
            }
        }
        dueError?.let { Text(it, color = Danger) }
        TicketDivider()
        Text(tr("Сложность", "Difficulty"), color = Ink, fontWeight = FontWeight.Bold)
        Text(tr("Базовая награда · до 200 XP за сутки", "Base reward · up to 200 XP per day"), color = Muted)
        difficultyOptions.forEach { option ->
            val selected = difficulty == option.code
            FormButton(
                "${option.label}  ·  +${option.reward} XP",
                enabled,
                { difficulty = option.code },
                color = if (selected) Mint else Cream,
            )
        }
        FormButton(if (existing == null) tr("Добавить", "Add") else tr("Сохранить", "Save"), enabled, ::submit)
    }
}
