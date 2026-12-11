package org.example.project.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class UserRole {
    @SerialName("staff")
    STAFF,

    @SerialName("manager")
    MANAGER,
}

@Serializable
data class UserProfile(
    val id: String,
    @SerialName("full_name") val fullName: String,
    val role: UserRole,
    @SerialName("branch_id") val branchId: String? = null,
)
