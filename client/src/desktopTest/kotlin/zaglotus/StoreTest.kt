package zaglotus

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class StoreTest {
    @Test
    fun actionsStopAtLandingAndChangesBlend() {
        val actions = listOf("happy", "spin", "eating", "level_up", "stuffed", "refuse", "poison", "season", "hungry")
        val loops = listOf("idle", "sleeping", "full")
        assertTrue(actions.none(::repeats))
        assertTrue(loops.all(::repeats))
        val clips = actions + loops
        for (a in clips) for (b in clips) {
            if (a == b) assertEquals(0, transitionMs(a, b))
            else assertTrue(transitionMs(a, b) in 100..300)
        }
    }

    private val draft = Draft("Практика", "2030-01-01T10:00:00Z", "EASY", null)

    private fun deadline(status: String) =
        """{"id":"task","title":"Практика","dueAt":"2030-01-01T10:00:00Z","difficulty":"EASY","status":"$status"}"""

    private fun dashboard(status: String, experience: Int = 0): String =
        """{"user":{"userId":"user","name":"Аня","email":"a@b.ru"},
          "pet":{"name":"Щёчки","experience":$experience,"meals":1,"level":1},
          "deadlines":[${deadline(status)}]}"""

    private fun HttpExchange.reply(code: Int, json: String) {
        val bytes = json.toByteArray()
        responseHeaders.set("Content-Type", "application/json")
        sendResponseHeaders(code, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private fun withStore(
        token: String? = "jwt",
        respond: (HttpExchange) -> Unit,
        test: suspend CoroutineScope.(Store, String) -> Unit,
    ) = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.use {
                exchange.requestBody.readBytes()
                respond(exchange)
            }
        }
        server.start()
        val address = "http://127.0.0.1:${server.address.port}"
        val store = Store(address, this, token) { _, _ -> }
        try {
            withTimeout(10_000) { test(store, address) }
        } finally {
            store.close()
            server.stop(0)
        }
    }

    private suspend fun Store.idle(): UiState = state.first { !it.busy }

    @Test
    fun failedCreateKeepsFormAndReusesKeyOnlyOnManualRetry() {
        val keys = CopyOnWriteArrayList<String>()
        withStore(respond = { exchange ->
            when (exchange.requestURI.path) {
                "/api/v1/dashboard" -> exchange.reply(200, dashboard("OPEN"))
                "/api/v1/deadlines" -> {
                    keys += exchange.requestHeaders.getFirst("Idempotency-Key") ?: ""
                    if (keys.size == 1) exchange.reply(504, "{}") else exchange.reply(201, deadline("OPEN"))
                }
                else -> exchange.reply(404, "{}")
            }
        }) { store, _ ->
            assertNotNull(store.idle().dashboard)
            store.open(Screen.CREATE)
            store.save(draft)
            store.save(draft)
            val failed = store.idle()
            assertEquals(Screen.CREATE, failed.screen)
            assertNotNull(failed.error)
            assertNull(failed.loading)
            assertEquals(1, keys.size)
            assertTrue(keys.first().isNotBlank())
            store.save(draft)
            assertEquals(Screen.HOME, store.idle().screen)
            assertEquals(listOf(keys.first(), keys.first()), keys)
            assertEquals("happy", store.state.value.animation)
        }
    }

    @Test
    fun registrationWaitsForPetAndAuthenticatesDashboard() {
        val petReads = AtomicInteger()
        val authorization = CopyOnWriteArrayList<String>()
        withStore(token = null, respond = { exchange ->
            when (exchange.requestURI.path) {
                "/api/v1/auth/register" -> exchange.reply(201, """{"token":"new","petStatus":"PENDING"}""")
                "/api/v1/pet" -> {
                    if (petReads.incrementAndGet() == 1) exchange.reply(404, "{}")
                    else exchange.reply(200, """{"name":"Щёчки","experience":0,"meals":0,"level":1}""")
                }
                "/api/v1/dashboard" -> {
                    authorization += exchange.requestHeaders.getFirst("Authorization") ?: ""
                    exchange.reply(200, dashboard("OPEN"))
                }
                else -> exchange.reply(404, "{}")
            }
        }) { store, address ->
            store.open(Screen.REGISTER)
            store.register(address, "Аня", "a@b.ru", "password", "Щёчки")
            val result = store.idle()
            assertEquals(Screen.HOME, result.screen)
            assertEquals("Щёчки", result.dashboard?.pet?.name)
            assertEquals(2, petReads.get())
            assertEquals(listOf("Bearer new"), authorization)
        }
    }

    @Test
    fun restoredPendingRewardIsReadWithoutRepeatingCompletion() {
        val reads = AtomicInteger()
        val writes = AtomicInteger()
        withStore(respond = { exchange ->
            if (exchange.requestMethod != "GET") writes.incrementAndGet()
            when (exchange.requestURI.path) {
                "/api/v1/dashboard" -> exchange.reply(200, dashboard("COMPLETED", if (reads.get() >= 2) 20 else 0))
                "/api/v1/deadlines/task/reward" -> {
                    val status = if (reads.incrementAndGet() == 1) "PENDING" else "APPLIED"
                    exchange.reply(200, """{"deadlineId":"task","status":"$status","gainedExperience":20}""")
                }
                else -> exchange.reply(404, "{}")
            }
        }) { store, _ ->
            val result = store.idle()
            assertFalse(result.busy)
            assertNull(result.pendingId)
            assertEquals(20, result.dashboard?.pet?.experience)
            assertEquals("eating", result.animation)
            assertEquals(0, writes.get())
            assertEquals(2, reads.get())
        }
    }

    @Test
    fun settingsAndLeaderboardStayInTheAuthenticatedSession() {
        val attempts = AtomicInteger()
        withStore(respond = { exchange ->
            if (exchange.requestHeaders.getFirst("Authorization") != "Bearer jwt") {
                exchange.reply(401, "{}")
            } else when (exchange.requestURI.path) {
                "/api/v1/dashboard" -> exchange.reply(200, dashboard("OPEN"))
                "/api/v1/leaderboard" -> exchange.reply(200,
                    """[{"name":"Щёчки","level":3,"experience":330,"meals":5,"isMe":true}]""")
                "/api/v1/auth/change-password" -> {
                    if (attempts.incrementAndGet() == 1) {
                        exchange.reply(400, """{"code":"validation_error","message":"Неверный текущий пароль"}""")
                    } else exchange.sendResponseHeaders(204, -1)
                }
                else -> exchange.reply(404, "{}")
            }
        }) { store, _ ->
            store.idle()
            store.open(Screen.SETTINGS)
            store.changePassword("wrong-pass", "new-pass")
            assertEquals("Неверный текущий пароль", store.idle().error)
            assertEquals(Screen.SETTINGS, store.state.value.screen)
            store.changePassword("old-pass", "new-pass")
            assertEquals(1, store.idle().passwordRevision)
            store.open(Screen.LEADERBOARD)
            val row = assertNotNull(store.idle().rankings).single()
            assertTrue(row.isMe)
            assertEquals(30, progressAtLevel(row.experience, row.level))
            store.back()
            assertEquals(Screen.HOME, store.state.value.screen)
        }
    }

    @Test
    fun overdueDeadlineFeedsImmediatelyUnlessFull() {
        for (daily in listOf(150, 200)) for (xp in listOf(0, 15)) {
            val writes = CopyOnWriteArrayList<String>()
            fun task(status: String) = deadline(status).replace("2030-", "2020-").let {
                if (status == "OPEN") it else it.dropLast(1) + ""","completedAt":"2020-01-01T10:00:01Z"}"""
            }
            withStore(respond = { exchange ->
                val path = exchange.requestURI.path
                if (exchange.requestMethod != "GET") writes += path
                when (path) {
                    "/api/v1/dashboard" -> {
                        val status = if (writes.isEmpty()) "OPEN" else "COMPLETED"
                        val json = dashboard(status, if (writes.isEmpty()) xp else 0)
                            .replace(deadline(status), task(status)).replace("""meals":1""", """meals":1,"dailyXp":$daily""")
                        exchange.reply(200, json)
                    }
                    "/api/v1/deadlines/task" -> exchange.reply(200, task("OPEN"))
                    "/api/v1/deadlines/task/complete" -> exchange.reply(200,
                        """{"deadline":${task("COMPLETED")},"rewardStatus":"PENDING"}""")
                    "/api/v1/deadlines/task/reward" -> exchange.reply(200,
                        """{"deadlineId":"task","status":"APPLIED","gainedExperience":${-xp}}""")
                    else -> exchange.reply(404, "{}")
                }
            }) { store, _ ->
                assertNotNull(store.idle().dashboard)
                store.open(Screen.DETAIL, "task")
                assertEquals(Screen.DETAIL, store.idle().screen)
                store.open(Screen.EDIT)
                assertEquals(Screen.DETAIL, store.idle().screen)
                store.delete("task")
                assertTrue(writes.isEmpty())
                store.complete("task")
                val result = store.idle()
                if (daily == 200) {
                    assertTrue(writes.isEmpty())
                    assertEquals("refuse", result.animation)
                    assertEquals("OPEN", result.dashboard?.deadlines?.first()?.status)
                    return@withStore
                }
                assertEquals(listOf("/api/v1/deadlines/task/complete"), writes.toList())
                assertEquals("poison", result.animation)
                assertEquals(0, result.dashboard?.pet?.experience)
                assertEquals(daily, result.dashboard?.pet?.dailyXp)
            }
        }
    }

    @Test
    fun manualEndRetriesWithOneKeyAndAcknowledgesOnlyAfterSuccess() {
        val keys = CopyOnWriteArrayList<String>()
        val acknowledgements = AtomicInteger()
        val summary = """{"id":"s1","startsAt":"2099-01-01T00:00:00Z","endsAt":"2099-01-02T00:00:00Z","deadlineIds":["task"],"xp":50}"""
        withStore(respond = { exchange ->
            val path = exchange.requestURI.path
            when {
                exchange.requestHeaders.getFirst("Authorization") != "Bearer jwt" -> exchange.reply(401, "{}")
                path == "/api/v1/dashboard" -> {
                    val ended = keys.size >= 2
                    val start = if (ended) "2099-01-02T00:00:00Z" else "2099-01-01T00:00:00Z"
                    val queue = if (ended) "[$summary]" else "[]"
                    exchange.reply(200, dashboard("OPEN", 50).dropLast(1) +
                        ""","debugResetsEnabled":true,"season":{"startsAt":"$start","endsAt":"2099-02-01T00:00:00Z","pending":$queue,"xp":${if (ended) 0 else 50}}}""")
                }
                path == "/api/v1/debug/end-season" && exchange.requestMethod == "POST" -> {
                    keys += exchange.requestHeaders.getFirst("Idempotency-Key").orEmpty()
                    if (keys.size == 1) exchange.reply(504, "{}") else exchange.sendResponseHeaders(204, -1)
                }
                path == "/api/v1/seasons/s1/ack" && exchange.requestMethod == "POST" -> {
                    if (acknowledgements.incrementAndGet() == 1) exchange.reply(503, "{}")
                    else exchange.sendResponseHeaders(204, -1)
                }
                else -> exchange.reply(404, "{}")
            }
        }) { store, _ ->
            val initial = assertNotNull(store.idle().dashboard)
            assertEquals(50, initial.season?.xp)
            store.open(Screen.SETTINGS)
            store.debugEndSeason()
            assertNotNull(store.idle().error)
            store.debugEndSeason()
            val ended = store.idle()
            assertEquals(Screen.HOME, ended.screen)
            assertEquals(initial.pet, ended.dashboard?.pet)
            assertEquals(0, ended.dashboard?.season?.xp)
            assertEquals(listOf("task"), ended.dashboard?.season?.pending?.single()?.deadlineIds)
            assertEquals(2, keys.size)
            assertTrue(keys.first().isNotBlank())
            assertEquals(keys.first(), keys.last())
            store.ackSeason("other")
            assertEquals(0, acknowledgements.get())
            store.ackSeason("s1")
            assertNotNull(store.idle().error)
            assertEquals(1, store.state.value.dashboard?.season?.pending?.size)
            store.ackSeason("s1")
            assertEquals(0, store.idle().dashboard?.season?.pending?.size)
            store.ackSeason("s1")
            assertEquals(2, acknowledgements.get())
        }
    }

    @Test
    fun oldSeasonRefreshesOnceEvenWhenServerKeepsReturningExpiredDate() {
        val hits = AtomicInteger()
        withStore(respond = { exchange ->
            hits.incrementAndGet()
            exchange.reply(200, dashboard("OPEN", 45).dropLast(1) +
                ""","season":{"startsAt":"2000-01-01T00:00:00Z","endsAt":"2000-02-01T00:00:00Z","xp":45}}""")
        }) { store, _ ->
            store.state.first { !it.busy && hits.get() >= 2 }
            store.debugEndSeason()
            kotlinx.coroutines.delay(100)
            assertEquals(2, hits.get())
            assertEquals(45, store.state.value.dashboard?.pet?.experience)
        }
    }
}
