package org.example.project.ui.state

import org.example.project.domain.model.CatalogItem
import org.example.project.domain.model.DispatchDraftLine
import org.example.project.domain.model.ReorderSummaryItem
import org.example.project.domain.model.ShiftDispatchRecord
import org.example.project.domain.model.StockStatus
import org.example.project.domain.model.UserProfile

sealed interface AuthState {
    data object LoggedOut : AuthState
    data object Loading : AuthState
    data class Authenticated(val profile: UserProfile) : AuthState
}

enum class StockStatusFilter(val label: String, val status: StockStatus?) {
    ALL("همه", null),
    CRITICAL("بحرانی", StockStatus.CRITICAL),
    LOW("کم", StockStatus.LOW),
    HEALTHY("سالم", StockStatus.HEALTHY),
}

data class SupervisorDraftState(
    val shiftLabel: String = SHIFT_OPTIONS.first(),
    val searchQuery: String = "",
    val categoryFilter: String? = null,
    val draftLines: List<DispatchDraftLine> = emptyList(),
    val note: String = "",
    val isSubmitting: Boolean = false,
    val lastSubmittedDispatchId: String? = null,
) {
    companion object {
        val SHIFT_OPTIONS = listOf("شیفت صبح", "شیفت عصر", "شیفت شب")
    }
}

data class ManagerDashboardState(
    val reorderSummary: List<ReorderSummaryItem> = emptyList(),
    val recentDispatches: List<ShiftDispatchRecord> = emptyList(),
    val statusFilter: StockStatusFilter = StockStatusFilter.ALL,
    val orderQuantityOverrides: Map<String, String> = emptyMap(),
    val isLoading: Boolean = false,
    val isAdjusting: Boolean = false,
)

data class PilotUiState(
    val auth: AuthState = AuthState.LoggedOut,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val catalog: List<CatalogItem> = emptyList(),
    val isCatalogLoading: Boolean = false,
    val supervisorDraft: SupervisorDraftState = SupervisorDraftState(),
    val manager: ManagerDashboardState = ManagerDashboardState(),
)
