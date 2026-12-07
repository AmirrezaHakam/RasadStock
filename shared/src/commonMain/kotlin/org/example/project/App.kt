package org.example.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.example.project.data.InventoryRepository
import org.example.project.data.SupabaseClientFactory
import org.example.project.data.SupabaseInventoryRepository
import org.example.project.domain.model.UserRole
import org.example.project.theme.AppTheme
import org.example.project.theme.AppThemeTokens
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

@Composable
fun PaletteSmokeScreen() {
    AppTheme {
        val statusColors = AppThemeTokens.statusColors
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Card(
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "پالت رنگی ولنجک",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "پس‌زمینه تیمبرولف، کارت WarmPaper، دکمه اصلی HunterGreen",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = {}) {
                            Text("اقدام اصلی")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusChip("بحرانی", statusColors.criticalContainer, statusColors.criticalContent)
                            StatusChip("کم", statusColors.lowContainer, statusColors.lowContent)
                            StatusChip("سالم", statusColors.healthyContainer, statusColors.healthyContent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(
    label: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
