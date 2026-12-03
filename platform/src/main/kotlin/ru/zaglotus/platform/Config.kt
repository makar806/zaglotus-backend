package ru.zaglotus.platform

data class DatabaseConfig(val url: String, val user: String, val password: String)

data class JwtConfig(val secret: String, val issuer: String = "zaglotus", val audience: String = "zaglotus-users")

fun requiredEnv(name: String): String = System.getenv(name)?.takeIf { it.isNotBlank() } ?: error("Environment variable $name is required")

fun databaseConfig(): DatabaseConfig = DatabaseConfig(requiredEnv("DB_URL"), requiredEnv("DB_USER"), requiredEnv("DB_PASSWORD"))

fun jwtConfig(): JwtConfig = JwtConfig(requiredEnv("JWT_SECRET")).also {
    require(it.secret.length >= 32) { "JWT_SECRET must contain at least 32 characters" }
}
