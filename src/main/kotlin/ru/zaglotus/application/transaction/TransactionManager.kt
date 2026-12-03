package ru.zaglotus.application.transaction

import io.r2dbc.spi.Connection
import io.r2dbc.spi.ConnectionFactory
import reactor.core.publisher.Mono

interface TransactionManager {
    fun <T> execute(block: () -> T): T
}

class R2dbcConnectionContext(private val factory: ConnectionFactory) {
    private val connectionHolder = ThreadLocal<Connection?>()

    fun <T> withConnection(block: (Connection) -> T): T {
        val current = connectionHolder.get()
        if (current != null) return block(current)
        val connection = requireNotNull(Mono.from(factory.create()).block())
        try {
            return block(connection)
        } finally {
            Mono.from(connection.close()).block()
        }
    }

    fun current(): Connection? = connectionHolder.get()

    fun bind(connection: Connection) {
        connectionHolder.set(connection)
    }

    fun clear() {
        connectionHolder.remove()
    }
}

class R2dbcTransactionManager(
    private val connectionContext: R2dbcConnectionContext
) : TransactionManager {
    override fun <T> execute(block: () -> T): T {
        if (connectionContext.current() != null) return block()
        return connectionContext.withConnection { connection ->
            Mono.from(connection.beginTransaction()).block()
            connectionContext.bind(connection)
            try {
                val result = block()
                Mono.from(connection.commitTransaction()).block()
                result
            } catch (error: Throwable) {
                try {
                    Mono.from(connection.rollbackTransaction()).block()
                } catch (rollbackError: Throwable) {
                    error.addSuppressed(rollbackError)
                }
                throw error
            } finally {
                connectionContext.clear()
            }
        }
    }
}
