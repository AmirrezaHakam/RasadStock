package org.example.project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import org.example.project.data.InventoryRepository
import org.example.project.data.SupabaseClientFactory
import org.example.project.data.SupabaseInventoryRepository
import org.example.project.domain.model.UserRole
import org.example.project.theme.AppTheme
import org.example.project.ui.screen.LoginScreen
import org.example.project.ui.screen.ManagerDashboardScreen
import org.example.project.ui.screen.SupervisorDispatchScreen
import org.example.project.ui.state.AuthState
import org.example.project.ui.state.PilotViewModel

@Composable
fun App(
    repository: InventoryRepository = remember { SupabaseInventoryRepository(SupabaseClientFactory.create()) },
) {
    val viewModel = remember(repository) { PilotViewModel(repository) }
    val state by viewModel.uiState.collectAsState()

    AppTheme {
        when (val auth = state.auth) {
            AuthState.LoggedOut, AuthState.Loading -> {
                LoginScreen(
                    isLoading = auth == AuthState.Loading,
                    errorMessage = state.errorMessage,
                    onDemoSupervisor = viewModel::signInDemoSupervisor,
                    onDemoManager = viewModel::signInDemoManager,
                    onManualSignIn = viewModel::signIn,
                )
            }

            is AuthState.Authenticated -> {
                when (auth.profile.role) {
                    UserRole.STAFF -> {
                        SupervisorDispatchScreen(
                            userName = auth.profile.fullName,
                            catalog = viewModel.filteredCatalog(),
                            categories = viewModel.categories(),
                            draft = state.supervisorDraft,
                            isCatalogLoading = state.isCatalogLoading,
                            errorMessage = state.errorMessage,
                            successMessage = state.successMessage,
                            onRefresh = viewModel::refreshAll,
                            onLogout = viewModel::signOut,
                            onShiftChange = viewModel::setShiftLabel,
                            onSearchChange = viewModel::setSearchQuery,
                            onCategoryChange = viewModel::setCategoryFilter,
                            onAddPreset = viewModel::addPresetToDraft,
                            onAddCustom = viewModel::addCustomQuantityToDraft,
                            onRemoveDraftLine = viewModel::removeDraftLine,
                            onNoteChange = viewModel::setDraftNote,
                            onSubmit = viewModel::submitDispatch,
                            onClearMessages = viewModel::clearMessages,
                        )
                    }

                    UserRole.MANAGER -> {
                        ManagerDashboardScreen(
                            managerName = auth.profile.fullName,
                            summary = viewModel.filteredSummary(),
                            dispatches = state.manager.recentDispatches,
                            statusFilter = state.manager.statusFilter,
                            orderOverrides = state.manager.orderQuantityOverrides,
                            isLoading = state.manager.isLoading,
                            isAdjusting = state.manager.isAdjusting,
                            errorMessage = state.errorMessage,
                            successMessage = state.successMessage,
                            onRefresh = viewModel::refreshAll,
                            onLogout = viewModel::signOut,
                            onFilterChange = viewModel::setManagerStatusFilter,
                            onOrderOverrideChange = viewModel::setOrderQuantityOverride,
                            onOrderOverrideReset = viewModel::resetOrderQuantityOverride,
                            onSubmitAdjustment = viewModel::submitAdjustment,
                            onClearMessages = viewModel::clearMessages,
                        )
                    }
                }
            }
        }
    }
}
