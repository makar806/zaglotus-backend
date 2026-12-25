package zaglotus

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Clock
import kotlinx.coroutines.launch
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class Store(
    initialServer: String,
    scope: CoroutineScope,
    initialToken: String?,
    private val saveSession: (server: String, token: String?) -> Unit,
) {
    private val api = Api()
    private val job = SupervisorJob(scope.coroutineContext[Job])
    private val requests = CoroutineScope(scope.coroutineContext + job)
    private var token = initialToken?.takeIf { it.isNotBlank() }
    private val mutable = MutableStateFlow(
        UiState(if (token == null) Screen.LOGIN else Screen.HOME, initialServer.trim().trimEnd('/')),
    )
    val state: StateFlow<UiState> = mutable.asStateFlow()
    private val confirmed = mutableSetOf<String>()
    private val waiting = linkedSetOf<String>()
    private val attempts = mutableMapOf<Any, String>()
    private var seasonTimer: Job? = null
    private var scheduledEnd: String? = null
    private data class EndSeasonAttempt(val startsAt: String)
    private data class RegisterAttempt(val server: String, val name: String, val email: String, val petName: String)

    init {
        if (token != null) refresh()
    }

    fun login(server: String, email: String, password: String) {
        run(tr("Входим в аккаунт…", "Signing in…")) {
            val address = server.trim().trimEnd('/')
            authorize(address, api.login(address, Login(email.trim(), password)))
        }
    }

    fun register(server: String, name: String, email: String, password: String, petName: String) {
        run(tr("Регистрируем аккаунт…", "Creating your account…")) {
            val address = server.trim().trimEnd('/')
            val body = Registration(name.trim(), email.trim(), password, petName.trim())
            val attempt = RegisterAttempt(address, body.name, body.email, body.petName)
            val session = try {
                api.register(address, body, key(attempt))
            } catch (failure: ApiFailure) {
                if (failure.status in 400..499) attempts.remove(attempt)
                throw failure
            }
            authorize(address, session)
        }
    }

    private suspend fun authorize(server: String, session: Session) {
        token = session.token
        attempts.clear()
        mutable.update { it.copy(server = server, screen = Screen.HOME, loading = tr("Загружаем данные…", "Loading your data…")) }
        val saved = runCatching { saveSession(server, session.token) }.isSuccess
        if (session.petStatus == "PENDING") waitForPet()
        reload()
        if (!saved) {
            mutable.update { it.copy(error = tr("Вход выполнен. При следующем запуске войдите снова.", "Signed in. You’ll need to sign in again next time.")) }
        }
    }

    fun checkServer(server: String = state.value.server) {
        run(tr("Проверяем подключение…", "Checking connection…")) {
            api.check(server.trim().trimEnd('/'))
            mutable.update { it.copy(message = tr("Сервер доступен.", "Connected to the server.")) }
        }
    }

    fun refresh() {
        if (token == null) {
            checkServer()
            return
        }
        run(tr("Обновляем данные…", "Refreshing data…")) { reload() }
    }

    private suspend fun waitForPet() {
        mutable.update { it.copy(loading = tr("Ждём появления питомца…", "Waiting for your pet…")) }
        repeat(15) {
            try {
                api.pet(state.value.server, requireNotNull(token))
                return
            } catch (failure: ApiFailure) {
                if (failure.status != 404) throw failure
                delay(600)
            }
        }
        throw ApiFailure(404, tr("Питомец ещё создаётся. Повторите попытку через несколько секунд.", "Your pet is still being created. Try again in a few seconds."))
    }

    private suspend fun dashboard(): Dashboard {
        val server = state.value.server
        val jwt = requireNotNull(token)
        return try {
            api.dashboard(server, jwt)
        } catch (failure: ApiFailure) {
            if (failure.status != 404) throw failure
            waitForPet()
            api.dashboard(server, jwt)
        }.also { watchSeason(it.season?.endsAt) }
    }

    // One scheduled request per boundary. A stale server response must not start a refresh loop.
    private fun watchSeason(rawEnd: String?) {
        if (scheduledEnd == rawEnd) return
        scheduledEnd = rawEnd
        seasonTimer?.cancel()
        val end = rawEnd?.let(::seasonInstant) ?: return
        seasonTimer = requests.launch {
            while (true) {
                val remaining = end - Clock.System.now()
                if (!remaining.isPositive()) break
                delay(remaining.inWholeMilliseconds.coerceIn(1L, 60_000L))
            }
            val current = state.first { !it.busy }
            if (current.dashboard?.season?.endsAt == rawEnd) refreshSeason(current)
        }
    }

    // Android timers may pause in deep sleep. Check wall time when the activity resumes.
    fun onForeground() {
        val current = state.value
        val end = current.dashboard?.season?.endsAt?.let(::seasonInstant) ?: return
        if (!current.busy && Clock.System.now() >= end) {
            seasonTimer?.cancel()
            refreshSeason(current)
        }
    }

    private fun refreshSeason(current: UiState) {
        if (current.screen == Screen.LEADERBOARD) loadRankings()
        else run(tr("Обновляем сезон…", "Refreshing season…")) {
            val data = dashboard()
            mutable.update { it.copy(dashboard = data, rankings = null) }
        }
    }

    private suspend fun reload() {
        val data = dashboard()
        val completed = data.deadlines.filter { it.status == "COMPLETED" }.map { it.id }
        waiting.retainAll(completed.toSet())
        mutable.update { current ->
            val selected = data.deadlines.firstOrNull { it.id == current.selected?.id }
            val screen = if (current.selected != null && selected == null) Screen.HOME else current.screen
            current.copy(dashboard = data, selected = selected, screen = screen, pendingId = waiting.firstOrNull())
        }
        // Each applied reward increments meals exactly once, including penalties.
        // Avoid fetching the entire reward history on every login.
        if (data.season != null && data.pet.meals == completed.size && waiting.isEmpty()) {
            confirmed.addAll(completed)
            return
        }
        data.season?.pending?.forEach { confirmed.addAll(it.deadlineIds) }
        for (id in completed) {
            if (id in confirmed || id in waiting) continue
            val reward = api.reward(state.value.server, requireNotNull(token), id)
            if (reward.status == "APPLIED") {
                confirmed += id
            } else if (reward.status == "PENDING") {
                waiting += id
                mutable.update { it.copy(pendingId = waiting.firstOrNull()) }
            }
        }
        waiting.firstOrNull()?.let { poll(it, announce = false) }
    }

    fun loadRankings() {
        run(tr("Загружаем рейтинг…", "Loading leaderboard…")) {
            val data = dashboard()
            mutable.update { current ->
                current.copy(dashboard = data, rankings = current.rankings.takeIf {
                    current.dashboard?.season?.startsAt == data.season?.startsAt
                })
            }
            val rows = api.rankings(state.value.server, requireNotNull(token))
            mutable.update { it.copy(rankings = rows) }
        }
    }

    fun ackSeason(id: String) {
        val current = state.value
        if (current.dashboard?.season?.pending?.firstOrNull()?.id != id) return
        run(tr("Сохраняем итог…", "Saving summary…")) {
            api.ackSeason(current.server, requireNotNull(token), id)
            mutable.update { latest ->
                val data = latest.dashboard ?: return@update latest
                val season = data.season ?: return@update latest
                latest.copy(dashboard = data.copy(season = season.copy(pending = season.pending.filterNot { it.id == id })))
            }
        }
    }

    fun debugEndSeason() {
        val current = state.value
        val data = current.dashboard ?: return
        if (!data.debugResetsEnabled || current.pendingId != null) return
        val season = data.season ?: return
        val attempt = EndSeasonAttempt(season.startsAt)
        run(tr("Завершаем сезон…", "Ending season…")) {
            api.endSeason(current.server, requireNotNull(token), key(attempt))
            mutable.update { it.copy(screen = Screen.HOME, selected = null, rankings = null, animation = null) }
            val updated = dashboard()
            attempts.remove(attempt)
            mutable.update { it.copy(dashboard = updated) }
        }
    }

    fun debugReset(daily: Boolean) {
        val current = state.value
        if (current.dashboard?.debugResetsEnabled != true || current.pendingId != null) return
        run(tr("Обновляем прогресс…", "Updating progress…")) {
            api.debugReset(current.server, requireNotNull(token), daily)
            val data = dashboard()
            mutable.update { it.copy(dashboard = data, rankings = null, animation = null,
                message = if (daily) tr("Дневной лимит обновлён", "Daily limit refreshed")
                    else tr("Уровень сброшен", "Level reset")) }
        }
    }

    fun changePassword(current: String, replacement: String) {
        run(tr("Меняем пароль…", "Changing password…")) {
            api.changePassword(state.value.server, requireNotNull(token), PasswordChange(current, replacement))
            mutable.update { it.copy(passwordRevision = it.passwordRevision + 1,
                message = tr("Пароль изменён.", "Password changed.")) }
        }
    }

    fun open(screen: Screen, id: String? = null) {
        val current = state.value
        if (current.busy) return
        if (screen == Screen.LEADERBOARD) {
            mutable.update { it.copy(screen = screen, selected = null, message = null, error = null) }
            loadRankings()
            return
        }
        if (screen == Screen.DETAIL) {
            val deadlineId = id ?: current.selected?.id ?: return
            run(tr("Загружаем дедлайн…", "Loading deadline…")) {
                val deadline = api.deadline(current.server, requireNotNull(token), deadlineId)
                mutable.update { it.copy(screen = Screen.DETAIL, selected = deadline) }
            }
            return
        }
        if (screen == Screen.EDIT && (current.selected?.status != "OPEN" || locked(current.selected))) return
        mutable.update {
            it.copy(
                screen = screen,
                selected = if (screen == Screen.EDIT) it.selected else null,
                error = null,
                message = null,
            )
        }
    }

    fun back() {
        val current = state.value
        if (current.busy) return
        when (current.screen) {
            Screen.LOGIN, Screen.HOME -> Unit
            Screen.REGISTER -> open(Screen.LOGIN)
            Screen.EDIT -> mutable.update { it.copy(screen = Screen.DETAIL, error = null, message = null) }
            else -> open(Screen.HOME)
        }
    }

    private fun locked(task: Deadline): Boolean {
        if (!task.isOverdue()) return false
        mutable.update { it.copy(error = overdueLocked()) }
        return true
    }

    fun save(draft: Draft) {
        val current = state.value
        val editing = current.screen == Screen.EDIT
        val id = current.selected?.id
        if (current.screen != Screen.CREATE && !(editing && id != null)) return
        if (editing && current.selected?.let(::locked) == true) return
        run(tr("Сохраняем дедлайн…", "Saving deadline…")) {
            val jwt = requireNotNull(token)
            val deadline = if (editing) {
                api.update(current.server, jwt, requireNotNull(id), draft)
            } else {
                api.create(current.server, jwt, draft, key(draft)).also { attempts.remove(draft) }
            }
            mutable.update {
                val data = requireNotNull(it.dashboard)
                val updated = data.deadlines.filterNot { item -> item.id == deadline.id } + deadline
                it.copy(
                    dashboard = data.copy(deadlines = updated.sortedBy { item -> item.dueAt }),
                    screen = Screen.HOME,
                    selected = null,
                    animation = if (editing) it.animation else "happy",
                    eventId = if (editing) it.eventId else it.eventId + 1,
                    message = if (editing) tr("Дедлайн обновлён.", "Deadline updated.") else tr("Дедлайн создан.", "Deadline created."),
                )
            }
        }
    }

    fun delete(id: String) {
        val current = state.value
        val deadline = current.dashboard?.deadlines?.find { it.id == id && it.status == "OPEN" } ?: return
        if (locked(deadline)) return
        run(tr("Удаляем дедлайн…", "Deleting deadline…")) {
            api.delete(current.server, requireNotNull(token), id)
            mutable.update {
                val data = requireNotNull(it.dashboard)
                it.copy(
                    screen = Screen.HOME,
                    selected = null,
                    dashboard = data.copy(deadlines = data.deadlines.filterNot { item -> item.id == id }),
                    message = tr("Дедлайн удалён.", "Deadline deleted."),
                )
            }
        }
    }

    fun complete(id: String) {
        val current = state.value
        val dataBeforeMeal = current.dashboard ?: return
        if (dataBeforeMeal.deadlines.none { it.id == id && it.status == "OPEN" }) return
        if (dataBeforeMeal.pet.dailyXp >= DAILY_XP_LIMIT) {
            mutable.update {
                it.copy(animation = "refuse", eventId = it.eventId + 1, error = null,
                    message = tr("Заглотус сыт. Дедлайн остался открытым.", "Zaglotus is full. The deadline is still open."))
            }
            return
        }
        run(tr("Закрываем дедлайн…", "Completing deadline…")) {
            val result = api.complete(current.server, requireNotNull(token), id, key(id))
            attempts.remove(id)
            waiting += id
            mutable.update {
                val data = requireNotNull(it.dashboard)
                val updated = data.deadlines.map { item -> if (item.id == id) result.deadline else item }
                it.copy(
                    screen = Screen.HOME,
                    selected = null,
                    dashboard = data.copy(deadlines = updated),
                    pendingId = id,
                    message = tr("Дедлайн закрыт. Ждём награду.", "Deadline completed. Waiting for the reward."),
                )
            }
            poll(id, announce = true)
        }
    }

    fun checkReward() {
        val id = state.value.pendingId ?: return
        run(tr("Проверяем награду…", "Checking the reward…")) { poll(id, announce = true) }
    }

    private suspend fun poll(id: String, announce: Boolean) {
        try {
            awaitReward(id, announce)
        } catch (failure: ApiFailure) {
            if (failure.status == 401) throw failure
            throw ApiFailure(failure.status, tr(
                "Дедлайн закрыт. Не удалось проверить награду. Повторите проверку позже.",
                "Deadline completed. We couldn’t verify the reward. Check again later.",
            ))
        }
    }

    private suspend fun awaitReward(id: String, announce: Boolean) {
        mutable.update { it.copy(loading = tr("Ждём награду…", "Waiting for the reward…"), pendingId = id) }
        repeat(12) {
            val reward = api.reward(state.value.server, requireNotNull(token), id)
            if (reward.status == "APPLIED") {
                val data = dashboard()
                waiting.remove(id)
                confirmed += id
                mutable.update { current ->
                    val levelUp = data.pet.level > (current.dashboard?.pet?.level ?: data.pet.level)
                    val poison = reward.isPoisoned(data.deadlines.find { it.id == id })
                    current.copy(
                        dashboard = data,
                        pendingId = waiting.firstOrNull(),
                        animation = when {
                            poison -> "poison"
                            reward.gainedExperience == 0 -> "refuse"
                            levelUp -> "level_up"
                            else -> "eating"
                        },
                        eventId = current.eventId + 1,
                        message = when {
                            reward.gainedExperience < 0 -> tr("Отравление! Заглотус потерял ${-reward.gainedExperience} XP.", "Poisoned! Zaglotus lost ${-reward.gainedExperience} XP.")
                            poison -> tr("Заглотус отравился. Опыт остался на нуле.", "Zaglotus got sick. XP stayed at zero.")
                            reward.gainedExperience == 0 -> tr("Дедлайн закрыт. Заглотус сыт до завтра.", "Done. Zaglotus is full for today.")
                            else -> tr("Питомец получил ${reward.gainedExperience} опыта.", "Your pet earned ${reward.gainedExperience} XP.")
                        },
                    )
                }
                return
            }
            if (reward.status != "PENDING") {
                throw ApiFailure(409, tr("Награда пока недоступна. Обновите список дедлайнов.", "Reward unavailable. Refresh your deadlines."))
            }
            delay(600)
        }
        if (announce) {
            mutable.update { it.copy(message = tr("Награда ещё в пути. Проверьте её через несколько секунд.", "Your reward is on its way. Check again in a few seconds.")) }
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun key(attempt: Any): String = attempts.getOrPut(attempt) { Uuid.random().toString() }

    fun dismiss() {
        mutable.update { it.copy(message = null, error = null) }
    }

    fun logout() {
        job.cancelChildren()
        reset()
    }

    private fun reset(error: String? = null) {
        watchSeason(null)
        token = null
        confirmed.clear()
        waiting.clear()
        attempts.clear()
        val server = state.value.server
        mutable.value = UiState(Screen.LOGIN, server, error = error, eventId = state.value.eventId)
        try {
            saveSession(server, null)
        } catch (_: Exception) {
            mutable.update { it.copy(error = tr("Не удалось удалить сохранённый вход. Проверьте доступ к хранилищу.", "Couldn’t remove the saved session. Check storage permissions.")) }
        }
    }

    fun close() {
        job.cancel()
        api.close()
    }

    private fun run(loading: String, block: suspend () -> Unit) {
        val before = state.value
        if (before.busy || !job.isActive) return
        val next = before.copy(busy = true, loading = loading, error = null, message = null)
        if (!mutable.compareAndSet(before, next)) return
        requests.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ApiFailure) {
                if (failure.status == 401 && token != null) {
                    reset(tr("Срок входа истёк. Войдите снова.", "Your session expired. Please sign in again."))
                } else {
                    mutable.update { it.copy(error = failure.message, message = null) }
                }
            } catch (_: Exception) {
                mutable.update { it.copy(error = tr("Не удалось выполнить операцию. Обновите данные и повторите попытку.", "Couldn’t complete the request. Refresh and try again.")) }
            } finally {
                mutable.update { it.copy(busy = false, loading = null) }
            }
        }
    }
}
