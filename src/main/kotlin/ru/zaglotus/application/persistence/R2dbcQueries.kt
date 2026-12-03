package ru.zaglotus.application.persistence

import io.r2dbc.spi.Row
import io.r2dbc.spi.Statement
import reactor.core.publisher.Flux
import ru.zaglotus.application.transaction.R2dbcConnectionContext
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

fun Instant.asDatabaseTime(): OffsetDateTime = atOffset(ZoneOffset.UTC)

fun Row.instant(name: String): Instant =
    requireNotNull(get(name, OffsetDateTime::class.java)).toInstant()

fun Row.optionalInstant(name: String): Instant? =
    get(name, OffsetDateTime::class.java)?.toInstant()

fun R2dbcConnectionContext.change(sql: String, bind: Statement.() -> Unit = {}): Long =
    withConnection { connection ->
        val statement = connection.createStatement(sql)
        statement.bind()
        Flux.from(statement.execute())
            .flatMap { result -> result.rowsUpdated }
            .reduce(0L, Long::plus)
            .block() ?: 0L
    }

fun <T> R2dbcConnectionContext.query(
    sql: String,
    bind: Statement.() -> Unit = {},
    map: (Row) -> T
): List<T> = withConnection { connection ->
    val statement = connection.createStatement(sql)
    statement.bind()
    Flux.from(statement.execute())
        .flatMap { result -> result.map { row, _ -> map(row) } }
        .collectList()
        .block() ?: emptyList()
}
