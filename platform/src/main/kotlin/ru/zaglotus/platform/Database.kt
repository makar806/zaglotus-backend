package ru.zaglotus.platform

import io.r2dbc.pool.ConnectionPool
import io.r2dbc.pool.ConnectionPoolConfiguration
import io.r2dbc.spi.Connection
import io.r2dbc.spi.ConnectionFactories
import io.r2dbc.spi.ConnectionFactoryOptions
import io.r2dbc.spi.Row
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

class Database(private val pool: ConnectionPool) {
    suspend fun <T> read(block: suspend SqlSession.() -> T): T = connection { block(SqlSession(it)) }

    suspend fun <T> transaction(block: suspend SqlSession.() -> T): T = connection { connection ->
        Mono.from(connection.beginTransaction()).awaitSingleOrNull()
        try {
            val result = block(SqlSession(connection))
            Mono.from(connection.commitTransaction()).awaitSingleOrNull()
            result
        } catch (error: Throwable) {
            withContext(NonCancellable) {
                try {
                    Mono.from(connection.rollbackTransaction()).awaitSingleOrNull()
                } catch (rollbackError: Throwable) {
                    error.addSuppressed(rollbackError)
                }
            }
            throw error
        }
    }

    suspend fun close() {
        pool.disposeLater().awaitSingleOrNull()
    }

    private suspend fun <T> connection(block: suspend (Connection) -> T): T {
        val connection = Mono.from(pool.create()).awaitSingle()
        try {
            return block(connection)
        } finally {
            withContext(NonCancellable) { Mono.from(connection.close()).awaitSingleOrNull() }
        }
    }
}

suspend fun openDatabase(config: DatabaseConfig, migrations: String): Database {
    withContext(Dispatchers.IO) {
        Flyway.configure().dataSource(config.url, config.user, config.password)
            .locations("classpath:$migrations").load().migrate()
    }
    val options = ConnectionFactoryOptions.parse(config.url.replaceFirst("jdbc:", "r2dbc:")).mutate()
        .option(ConnectionFactoryOptions.USER, config.user)
        .option(ConnectionFactoryOptions.PASSWORD, config.password)
        .option(ConnectionFactoryOptions.CONNECT_TIMEOUT, Duration.ofSeconds(3))
        .option(io.r2dbc.spi.Option.valueOf("options"), mapOf("statement_timeout" to "10000", "lock_timeout" to "3000"))
        .build()
    return Database(
        ConnectionPool(
            ConnectionPoolConfiguration.builder(ConnectionFactories.get(options))
                .maxSize(10).initialSize(0).maxAcquireTime(Duration.ofSeconds(3)).build(),
        ),
    )
}

class SqlSession(private val connection: Connection) {
    suspend fun update(sql: String, vararg parameters: Any?): Long {
        val statement = connection.createStatement(sql)
        parameters.forEachIndexed { index, value ->
            if (value == null) statement.bindNull(index, String::class.java) else statement.bind(index, value.databaseValue())
        }
        return Flux.from(statement.execute()).concatMap { it.rowsUpdated }.reduce(0L, Long::plus).awaitSingle()
    }

    suspend fun <T : Any> query(sql: String, vararg parameters: Any?, map: (Row) -> T): List<T> {
        val statement = connection.createStatement(sql)
        parameters.forEachIndexed { index, value ->
            if (value == null) statement.bindNull(index, String::class.java) else statement.bind(index, value.databaseValue())
        }
        return Flux.from(statement.execute()).concatMap { result -> result.map { row, _ -> map(row) } }.collectList().awaitSingle()
    }
}

private fun Any.databaseValue(): Any = if (this is Instant) atOffset(ZoneOffset.UTC) else this

fun Row.string(name: String): String = requireNotNull(get(name, String::class.java))

fun Row.uuid(name: String): UUID = requireNotNull(get(name, UUID::class.java))

fun Row.int(name: String): Int = requireNotNull(get(name, Integer::class.java)).toInt()

fun Row.long(name: String): Long = requireNotNull(get(name, java.lang.Long::class.java)).toLong()

fun Row.instant(name: String): Instant = requireNotNull(get(name, OffsetDateTime::class.java)).toInstant()

fun Row.optionalInstant(name: String): Instant? = get(name, OffsetDateTime::class.java)?.toInstant()
