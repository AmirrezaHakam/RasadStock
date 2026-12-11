package org.example.project.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BranchRole {
    @SerialName("admin")
    ADMIN,

    @SerialName("supervisor")
    SUPERVISOR,
}

@Serializable
data class Branch(
    val id: String,
    val code: String,
    @SerialName("name_fa") val name: String,
    @SerialName("is_active") val isActive: Boolean = true,
)

@Serializable
data class BranchMembership(
    val id: String = "",
    @SerialName("user_id") val userId: String,
    @SerialName("branch_id") val branchId: String,
    val role: BranchRole,
)

data class UserSession(
    val profile: UserProfile,
    val branches: List<Branch>,
    val memberships: List<BranchMembership>,
    val activeBranchId: String?,
) {
    val activeBranch: Branch?
        get() = branches.firstOrNull { it.id == activeBranchId }

    val isAdmin: Boolean
        get() = profile.role == UserRole.MANAGER || memberships.any { it.role == BranchRole.ADMIN }

    val activeBranchRole: BranchRole?
        get() = when {
            activeBranchId == null -> null
            isAdmin -> BranchRole.ADMIN
            else -> memberships.firstOrNull { it.branchId == activeBranchId }?.role
        }

    val canSwitchBranch: Boolean
        get() = isAdmin && branches.size > 1

    fun canAccessBranch(branchId: String): Boolean =
        isAdmin || memberships.any { it.branchId == branchId }
}
