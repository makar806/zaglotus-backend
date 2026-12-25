package zaglotus

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal class ApiFailure(val status: Int, message: String) : Exception(message)

internal class Api {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = HttpClient(OkHttp) {
        followRedirects = false
        engine {
            config {
                retryOnConnectionFailure(false)
                followRedirects(false)
                followSslRedirects(false)
            }
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 12_000
            socketTimeoutMillis = 12_000
        }
    }

    suspend fun check(server: String): Health = read(server, "/ready")

    suspend fun login(server: String, body: Login): Session =
        send(server, "/api/v1/auth/login", HttpMethod.Post, body = json.encodeToString(body))

    suspend fun register(server: String, body: Registration, key: String): Session =
        send(server, "/api/v1/auth/register", HttpMethod.Post, body = json.encodeToString(body), key = key)

    suspend fun rankings(server: String, token: String): List<Ranking> =
        read(server, "/api/v1/leaderboard", token)

    suspend fun changePassword(server: String, token: String, body: PasswordChange) {
        request(server, "/api/v1/auth/change-password", HttpMethod.Post, token, json.encodeToString(body))
    }

    suspend fun debugReset(server: String, token: String, daily: Boolean) {
        val action = if (daily) "reset-daily" else "reset-level"
        request(server, "/api/v1/debug/$action", HttpMethod.Post, token)
    }

    suspend fun ackSeason(server: String, token: String, id: String) {
        request(server, "/api/v1/seasons/${id.encodeURLPathPart()}/ack", HttpMethod.Post, token)
    }

    suspend fun endSeason(server: String, token: String, key: String) {
        request(server, "/api/v1/debug/end-season", HttpMethod.Post, token, key = key)
    }

    suspend fun dashboard(server: String, token: String): Dashboard = read(server, "/api/v1/dashboard", token)

    suspend fun pet(server: String, token: String): Pet = read(server, "/api/v1/pet", token)

    suspend fun deadline(server: String, token: String, id: String): Deadline =
        read(server, "/api/v1/deadlines/$id", token)

    suspend fun create(server: String, token: String, body: Draft, key: String): Deadline =
        send(server, "/api/v1/deadlines", HttpMethod.Post, token, json.encodeToString(body), key)

    suspend fun update(server: String, token: String, id: String, body: Draft): Deadline =
        send(server, "/api/v1/deadlines/$id", HttpMethod.Put, token, json.encodeToString(body))

    suspend fun delete(server: String, token: String, id: String) {
        request(server, "/api/v1/deadlines/$id", HttpMethod.Delete, token)
    }

    suspend fun complete(server: String, token: String, id: String, key: String): Completion =
        send(server, "/api/v1/deadlines/$id/complete", HttpMethod.Post, token, key = key)

    suspend fun reward(server: String, token: String, id: String): Reward =
        read(server, "/api/v1/deadlines/$id/reward", token)

    private suspend inline fun <reified T> read(server: String, path: String, token: String? = null): T =
        send(server, path, HttpMethod.Get, token)

    private suspend inline fun <reified T> send(
        server: String,
        path: String,
        method: HttpMethod,
        token: String? = null,
        body: String? = null,
        key: String? = null,
    ): T {
        val text = request(server, path, method, token, body, key)
        return try {
            json.decodeFromString(text)
        } catch (_: SerializationException) {
            throw ApiFailure(502, tr("Не удалось прочитать ответ сервера. Проверьте адрес и обновите данные.", "Couldn’t read the server response. Check the address and refresh."))
        }
    }

    private suspend fun request(
        server: String,
        path: String,
        verb: HttpMethod,
        token: String?,
        body: String? = null,
        key: String? = null,
    ): String {
        val url = runCatching { Url(server) }.getOrNull()
        if (url == null || url.host.isBlank() || url.protocol.name !in setOf("http", "https") ||
            url.user != null || url.password != null || '?' in server || '#' in server ||
            !server.startsWith("http://") && !server.startsWith("https://")
        ) {
            throw ApiFailure(400, tr("Укажите адрес сервера, начиная с http:// или https://.", "Enter a server address starting with http:// or https://."))
        }
        try {
            val response = client.request(server.trimEnd('/') + path) {
                method = verb
                if (token != null) bearerAuth(token)
                if (key != null) header("Idempotency-Key", key)
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
            val text = response.bodyAsText()
            val status = response.status.value
            if (status !in 200..299) {
                val detail = runCatching { json.decodeFromString<ServerError>(text).message }.getOrNull()
                throw ApiFailure(status, errorMessage(status, detail))
            }
            return text
        } catch (failure: ApiFailure) {
            throw failure
        } catch (timeout: HttpRequestTimeoutException) {
            throw ApiFailure(504, tr("Сервер долго не отвечает. Проверьте соединение и повторите запрос.", "The server took too long to respond. Check your connection and try again."))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw ApiFailure(503, tr("Сервер недоступен. Проверьте адрес и подключение к сети, затем повторите запрос.", "Server unavailable. Check the address and your connection, then try again."))
        }
    }

    // The gateway currently returns a shared error code plus a Russian description.
    // Unknown descriptions fall back to a localized status message.
    private fun localizedDetail(detail: String): String? = when (detail) {
        "Неверный текущий пароль" -> tr(detail, "Incorrect current password.")
        "Новый пароль должен отличаться от текущего" -> tr(detail, "Choose a password different from your current one.")
        "Пароль уже изменён. Проверьте текущий пароль" -> tr(detail, "Your password has already changed. Check your current password.")
        "Пользователь с таким email уже существует" -> tr(detail, "This email address is already registered. Sign in or use another address.")
        "Некорректный email" -> tr(detail, "Enter a valid email address.")
        "Имя должно содержать от 2 до 50 символов" -> tr(detail, "Your name must be 2–50 characters long.")
        "Имя должно содержать от 2 до 30 символов" -> tr(detail, "Your pet’s name must be 2–30 characters long.")
        "Пароль должен содержать минимум 8 символов и не более 72 байтов UTF-8" -> tr(detail, "Use at least 8 characters and no more than 72 UTF-8 bytes.")
        "Пользователь не найден" -> tr(detail, "Account not found.")
        "Питомец ещё не создан: событие регистрации обрабатывается" -> tr(detail, "Your pet is still being created. Try again in a few seconds.")
        "Дедлайн уже закрыт или удалён" -> tr(detail, "This deadline has already been completed or deleted.")
        "Дедлайн не найден" -> tr(detail, "Deadline not found.")
        "Открытый дедлайн не найден" -> tr(detail, "Open deadline not found.")
        "Заглотус сыт. Дедлайн остался открытым" -> tr(detail, "Zaglotus is full. The deadline is still open.")
        "Предыдущее кормление ещё обрабатывается" -> tr(detail, "The previous meal is still being processed.")
        "Просроченный дедлайн нельзя изменить или удалить" -> overdueLocked()
        "Закрытый дедлайн нельзя изменить" -> tr(detail, "You can’t edit a completed deadline.")
        "Дедлайн уже закрыт" -> tr(detail, "This deadline is already complete.")
        "Название должно содержать от 2 до 120 символов" -> tr(detail, "Use 2–120 characters for the title.")
        "Описание слишком длинное" -> tr(detail, "The description is too long.")
        "Дедлайн должен быть в будущем" -> tr(detail, "Choose a future date and time.")
        "Сложность должна быть EASY, MEDIUM или HARD" -> tr(detail, "Choose a valid difficulty.")
        "Статус должен быть OPEN или COMPLETED" -> tr(detail, "Choose a valid deadline status.")
        "Некорректный идентификатор" -> tr(detail, "Invalid ID.")
        "Дата должна быть в формате ISO-8601 UTC" -> tr(detail, "The date must use ISO 8601 in UTC.")
        "Некорректный JSON или поля запроса" -> tr(detail, "Check the request format and fields.")
        "Idempotency-Key уже использован для другого запроса" -> tr(detail, "This request ID was used for another operation. Check your data before retrying.")
        "Idempotency-Key уже использован для другого дедлайна" -> tr(detail, "This request ID was used for another deadline. Refresh before retrying.")
        "Idempotency-Key уже использован" -> tr(detail, "This request was already submitted. Refresh before retrying.")
        else -> null
    }

    private fun errorMessage(status: Int, detail: String?): String = when (status) {
        400 -> detail?.let(::localizedDetail) ?: tr("Проверьте введённые данные.", "Check the information you entered.")
        401 -> tr("Проверьте почту и пароль, затем войдите снова.", "Check your email and password, then sign in again.")
        403 -> tr("Нет доступа. Войдите под другим аккаунтом.", "Access denied. Sign in with another account.")
        404 -> detail?.let(::localizedDetail) ?: tr("Данные не найдены. Проверьте адрес сервера и обновите экран.", "Data not found. Check the server address and refresh.")
        409 -> detail?.let(::localizedDetail) ?: tr("Данные изменились. Обновите экран и проверьте введённые поля.", "The data has changed. Refresh and check your entries.")
        503 -> tr("Сервис временно недоступен. Повторите запрос позже.", "Service temporarily unavailable. Try again later.")
        504 -> tr("Сервис долго не отвечает. Проверьте соединение и повторите запрос.", "The service took too long to respond. Check your connection and try again.")
        else -> tr("Ошибка сервера. Проверьте адрес и повторите запрос позже.", "Server error. Check the address and try again later.")
    }

    fun close() = client.close()
}
