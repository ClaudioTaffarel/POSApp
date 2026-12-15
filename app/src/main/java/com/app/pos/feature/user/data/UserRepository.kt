package com.app.pos.feature.user.data

import com.app.pos.core.network.*

class UserRepository(private val api: UserApi) {
    suspend fun create(body: CreateUser): CreatedUser =
        api.create(body).required()
}
