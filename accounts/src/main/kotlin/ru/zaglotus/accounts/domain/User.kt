package ru.zaglotus.accounts.domain

import ru.zaglotus.platform.ValidationError
import java.util.UUID

data class User(val id: UUID, val name: String, val email: String, val passwordHash: String, val petName: String)

fun cleanName(name: String, maximum: Int = 50): String = name.trim().also {
    if (it.length !in 2..maximum) throw ValidationError("Имя должно содержать от 2 до $maximum символов")
}

fun cleanEmail(email: String): String = email.trim().lowercase().also {
    if (it.length > 254 || !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(it)) {
        throw ValidationError("Некорректный email")
    }
}

fun validatePassword(password: String) {
    if (password.length < 8 || password.toByteArray(Charsets.UTF_8).size > 72) {
        throw ValidationError("Пароль должен содержать минимум 8 символов и не более 72 байтов UTF-8")
    }
}
