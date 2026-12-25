package ru.zaglotus.accounts.presentation

import ru.zaglotus.accounts.application.AccountService
import ru.zaglotus.accounts.application.LoginResult
import ru.zaglotus.contracts.*
import ru.zaglotus.platform.grpcCall
import ru.zaglotus.platform.uuid

class AccountGrpc(private val service: AccountService) : AccountsGrpcKt.AccountsCoroutineImplBase() {
    override suspend fun register(request: RegisterCommand): AuthResult = grpcCall {
        service.register(request.name, request.email, request.password, request.petName, uuid(request.requestId)).toProto()
    }

    override suspend fun login(request: LoginCommand): AuthResult = grpcCall {
        service.login(request.email, request.password).toProto()
    }

    override suspend fun changePassword(request: ChangePasswordCommand): Empty = grpcCall {
        service.changePassword(uuid(request.userId), request.currentPassword, request.newPassword)
        Empty.getDefaultInstance()
    }

    override suspend fun profile(request: UserId): UserProfile = grpcCall {
        val user = service.profile(uuid(request.userId))
        UserProfile.newBuilder().setUserId(user.id.toString()).setName(user.name).setEmail(user.email).build()
    }

    private fun LoginResult.toProto(): AuthResult =
        AuthResult.newBuilder().setUserId(userId.toString()).setName(name).setToken(token).build()
}
