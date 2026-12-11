package org.example.project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import org.example.project.platform.platformDraftStorage
import org.example.project.ui.screen.ShiftWorkspace
import org.example.project.ui.screen.SupervisorDirectory
import org.example.project.ui.screen.ConsolidatedFeed
import androidx.compose.runtime.remember
import org.example.project.data.InventoryRepository
import org.example.project.data.SupabaseClientFactory
import org.example.project.data.SupabaseInventoryRepository
import org.example.project.theme.AppTheme
import org.example.project.ui.screen.LoginScreen
import org.example.project.ui.screen.ManagerDashboardScreen
import org.example.project.ui.screen.SupervisorDispatchScreen
import org.example.project.ui.state.AdminInventoryActions
import org.example.project.ui.state.AuthState
import org.example.project.ui.state.PilotViewModel

@Composable
fun App(
    repository: InventoryRepository = remember { SupabaseInventoryRepository(SupabaseClientFactory.create()) },
) {
    val viewModel = remember(repository) { PilotViewModel(repository, storage = platformDraftStorage()) }
    val state by viewModel.uiState.collectAsState()

    AppTheme {
        when (val auth = state.auth) {
            AuthState.LoggedOut, AuthState.Loading -> {
                LoginScreen(
                    isLoading = auth == AuthState.Loading,
                    errorMessage = state.errorMessage,
                    onDemoSupervisor = viewModel::signInDemoSupervisor,
                    onManagerSignIn = viewModel::signIn,
                )
            }

            is AuthState.Authenticated -> {
                val session = auth.session
                when {
                    !session.isAdmin -> {
                        key(session.profile.id, session.activeBranchId) {
                            ShiftWorkspace(session, repository, viewModel, state.supervisorDraft, state.errorMessage) { shiftHeader ->
                                SupervisorDispatchScreen(
                                    shiftHeader = shiftHeader,
                                    userName = session.profile.fullName,
                                    branchName = session.activeBranch?.name,
                                    catalog = viewModel.filteredCatalog(),
                                    categories = viewModel.categories(),
                                    draft = state.supervisorDraft,
                                    isCatalogLoading = state.isCatalogLoading,
                                    errorMessage = state.errorMessage,
                                    successMessage = state.successMessage,
                                    onRefresh = viewModel::refreshAll,
                                    onLogout = { if (!state.supervisorDraft.isSubmitting) viewModel.signOut() },
                                    onSearchChange = viewModel::setSearchQuery,
                                    onCategoryChange = viewModel::setCategoryFilter,
                                    onAddPreset = viewModel::addPresetToDraft,
                                    onAddCustom = viewModel::addCustomQuantityToDraft,
                                    onRemoveDraftLine = viewModel::removeDraftLine,
                                    onDecreaseQuantity = viewModel::decreaseDraftQuantity,
                                    onNoteChange = viewModel::setDraftNote,
                                    onSubmit = viewModel::submitDispatch,
                                    onClearMessages = viewModel::clearMessages,
                                )
                            }
                        }
                    }

                    else -> {
                        ManagerDashboardScreen(
                            managerName = session.profile.fullName,
                            branches = session.branches,
                            activeBranchId = session.activeBranchId,
                            isBranchSwitching = state.isBranchSwitching,
                            summary = state.manager.reorderSummary,
                            dispatches = state.manager.recentDispatches,
                            statusFilter = state.manager.statusFilter,
                            orderOverrides = state.manager.orderQuantityOverrides,
                            isLoading = state.manager.isLoading,
                            isAdjusting = state.manager.isAdjusting,
                            shiftFeed = { session.activeBranchId?.let { branch ->
                                key(branch) { ConsolidatedFeed(repository, branch, state.manager.isLoading) }
                            } },
                            supervisorDirectory = { session.activeBranchId?.let { branch ->
                                key(branch) { SupervisorDirectory(repository, branch) }
                            } },
                            admin = state.admin,
                            adminActions = AdminInventoryActions(
                                onCreateItem = viewModel::beginCreateCatalogItem,
                                onEditItem = viewModel::beginEditCatalogItem,
                                onToggleItemActive = viewModel::toggleCatalogItemActive,
                                onCancelEditor = viewModel::cancelCatalogEditor,
                                onSaveItem = viewModel::saveCatalogEditor,
                                onSkuChange = viewModel::setEditorSku,
                                onNameChange = viewModel::setEditorName,
                                onUnitChange = viewModel::setEditorUnit,
                                onMinStockChange = viewModel::setEditorMinStock,
                                onCategoryChange = viewModel::setEditorCategory,
                                onActiveChange = viewModel::setEditorActive,
                                onPresetLabelChange = viewModel::setPresetLabel,
                                onPresetMultiplierChange = viewModel::setPresetMultiplier,
                                onAddPreset = viewModel::addCatalogPreset,
                                onDeletePreset = viewModel::deleteCatalogPreset,
                                onImportTextChange = viewModel::setCatalogImportText,
                                onParseImport = viewModel::parseCatalogImportPreview,
                                onCommitImport = viewModel::commitCatalogImport,
                            ),
                            errorMessage = state.errorMessage,
                            successMessage = state.successMessage,
                            onRefresh = viewModel::refreshAll,
                            onLogout = viewModel::signOut,
                            onBranchChange = viewModel::switchBranch,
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
