package ru.zaglotus.application.config

import io.r2dbc.pool.ConnectionPool
import io.r2dbc.pool.ConnectionPoolConfiguration
import io.r2dbc.spi.ConnectionFactories
import io.r2dbc.spi.ConnectionFactoryOptions
import org.flywaydb.core.Flyway

object DatabaseFactory {
    fun create(config: DatabaseConfig): ConnectionPool {
        Flyway.configure()
            .dataSource(config.url, config.user, config.password)
            .load()
            .migrate()

        val options = ConnectionFactoryOptions.parse(config.url.replaceFirst("jdbc:", "r2dbc:"))
            .mutate()
            .option(ConnectionFactoryOptions.USER, config.user)
            .option(ConnectionFactoryOptions.PASSWORD, config.password)
            .build()
        val factory = ConnectionFactories.get(options)
        return ConnectionPool(
            ConnectionPoolConfiguration.builder(factory)
                .maxSize(10)
                .initialSize(2)
                .build()
        )
    }
}
