package com.app.pos.feature.auth.data

class LoginRequest(val username: String, val password: String, val deviceName: String)

class RefreshRequest(val refreshToken: String)

class PasswordRequest(val currentPassword: String, val newPassword: String, val confirmPassword: String)

data class StaffProfile(
    val id: Long,
    val username: String,
    val fullName: String,
    val role: String,
    val roleLabel: String,
    val menus: List<String>
)

class LoginDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long,
    val refreshExpiresIn: Long,
    val user: StaffProfile
)
