package com.app.pos.feature.user.data

data class CreatedUser(val id: Long, val username: String)

class CreateUser(
    val username: String, val fullName: String, val password: String,
    val email: String?, val phone: String?,
    val role: String = "CASHIER", val active: Boolean = true
)
