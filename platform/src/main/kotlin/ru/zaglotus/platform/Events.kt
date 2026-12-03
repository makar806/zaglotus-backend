package ru.zaglotus.platform

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

const val EVENTS_TOPIC = "zaglotus.events.v1"
const val DEAD_LETTER_TOPIC = "zaglotus.events.dlq.v1"

val eventJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
data class BusinessEvent(
    val id: String,
    val type: String,
    val userId: String,
    val subjectId: String,
    val name: String? = null,
    val reward: Int? = null,
    val version: Int = 1,
)

suspend fun SqlSession.enqueue(event: BusinessEvent) {
    update(
        "INSERT INTO outbox(id, user_id, payload) VALUES ($1, $2, $3)",
        UUID.fromString(event.id),
        UUID.fromString(event.userId),
        eventJson.encodeToString(event),
    )
}
