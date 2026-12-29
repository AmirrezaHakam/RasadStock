package org.example.project

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import org.example.project.ui.components.RasadLaunchLoader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.example.project.platform.platformDraftStorage
import org.example.project.ui.screen.ShiftWorkspace
import org.example.project.ui.screen.SupervisorDirectory
import org.example.project.ui.screen.ConsolidatedFeed
import androidx.compose.runtime.remember
import org.example.project.data.FakeInventoryRepository
import org.example.project.data.InventoryRepository
import org.example.project.data.SupabaseClientFactory
import org.example.project.data.SupabaseInventoryRepository
import org.example.project.domain.model.UserRole
import org.example.project.theme.AppTheme
import org.example.project.ui.components.LocalIsDemoMode
import org.example.project.ui.screen.LoginScreen
import org.example.project.ui.screen.ManagerDashboardScreen
import org.example.project.ui.screen.BulkStockActions
import org.example.project.ui.screen.SupervisorDispatchScreen
import org.example.project.ui.state.AdminInventoryActions
import org.example.project.ui.state.AuthState
import org.example.project.ui.state.PilotViewModel

@Composable
fun App(
    repository: InventoryRepository = remember { SupabaseInventoryRepository(SupabaseClientFactory.create()) },
) {
    var demoRole by remember { mutableStateOf<UserRole?>(null) }
    val activeRepository = remember(repository, demoRole) {
        demoRole?.let { FakeInventoryRepository.createDemo(it) } ?: repository
    }
    val viewModel = remember(activeRepository, demoRole) {
        PilotViewModel(
            repository = activeRepository,
            storage = if (demoRole == null) platformDraftStorage() else null,
            isDemoMode = demoRole != null,
            onEnterDemo = { role -> demoRole = role },
            onExitDemoMode = { demoRole = null },
        )
    }
    val state by viewModel.uiState.collectAsState()

    val systemDarkTheme = isSystemInDarkTheme()
    var darkTheme by remember { mutableStateOf(systemDarkTheme) }

    AppTheme(
        darkTheme = darkTheme,
        onToggleDarkTheme = { darkTheme = !darkTheme },
    ) {
        CompositionLocalProvider(LocalIsDemoMode provides state.isDemoMode) {
        when (val auth = state.auth) {
            AuthState.Loading -> RasadLaunchLoader(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
            AuthState.LoggedOut, AuthState.SigningIn, AuthState.SigningOut -> {
                LoginScreen(
                    isLoading = auth != AuthState.LoggedOut,
                    errorMessage = state.errorMessage,
                    onSignIn = viewModel::signIn,
                    onDismissError = viewModel::clearMessages,
                )
            }

            is AuthState.Authenticated -> {
                val session = auth.session
                var adminDispatchMode by rememberSaveable(session.profile.id) {
                    mutableStateOf(state.openInDispatchMode && session.isAdmin)
                }
                val backToManager: (() -> Unit)? = if (session.isAdmin) {
                    {
                        if (!state.supervisorDraft.isSubmitting) {
                            adminDispatchMode = false
                            viewModel.refreshAll()
                        }
                    }
                } else {
                    null
                }
                when {
                    !session.isAdmin || adminDispatchMode -> {
                        key(session.profile.id, session.activeBranchId) {
                            ShiftWorkspace(
                                session = session,
                                repository = activeRepository,
                                vm = viewModel,
                                draft = state.supervisorDraft,
                                voucher = state.shiftVoucher,
                                error = state.errorMessage,
                                onBackToManager = backToManager,
                            ) { shiftHeader ->
                                SupervisorDispatchScreen(
                                    shiftHeader = shiftHeader,
                                    catalog = viewModel.filteredCatalog(),
                                    fullCatalog = state.catalog,
                                    categories = viewModel.categories(),
                                    draft = state.supervisorDraft,
                                    isCatalogLoading = state.isCatalogLoading,
                                    catalogError = state.catalogError,
                                    errorMessage = state.errorMessage ?: state.catalogError?.takeIf { state.catalog.isNotEmpty() },
                                    successMessage = state.successMessage,
                                    onRefresh = viewModel::refreshAll,
                                    onLogout = { if (!state.supervisorDraft.isSubmitting) viewModel.signOut() },
                                    onSearchChange = viewModel::setSearchQuery,
                                    onCategoryChange = viewModel::setCategoryFilter,
                                    onAddCustom = viewModel::addCustomQuantityToDraft,
                                    onRemoveDraftLine = viewModel::removeDraftLine,
                                    onDecreaseQuantity = viewModel::decreaseDraftQuantity,
                                    onNoteChange = viewModel::setDraftNote,
                                    onUpdateDelayedEntry = viewModel::updateDelayedEntry,
                                    onSubmit = viewModel::submitDispatch,
                                    onClearMessages = viewModel::clearMessages,
                                    voucherState = state.shiftVoucher,
                                    onVoucherAddCustom = viewModel::addCustomQuantityToVoucher,
                                    onVoucherSetQuantity = viewModel::setVoucherItemQuantity,
                                    onVoucherDecrease = viewModel::decreaseVoucherQuantity,
                                    onVoucherRemoveItem = viewModel::removeVoucherItem,
                                    onVoucherFinalize = viewModel::finalizeActiveShiftVoucher,
                                    onVoucherRetry = { viewModel.loadActiveShiftVoucher() },
                                    modeSwitchLabel = if (session.isAdmin) "پنل مدیریت" else null,
                                    modeSwitchEnabled = !state.supervisorDraft.isSubmitting,
                                    onModeSwitch = backToManager,
                                )
                            }
                        }
                    }

                    else -> {
                        ManagerDashboardScreen(
                            loadOutflow = activeRepository::getItemOutflowReport,
                            managerName = session.profile.fullName,
                            branches = session.branches,
                            activeBranchId = session.activeBranchId,
                            isBranchSwitching = state.isBranchSwitching,
                            summary = state.manager.reorderSummary,
                            frequentItemIds = remember(state.catalog) {
                                state.catalog.filter { it.isFrequent }.map { it.id }.toSet()
                            },
                            itemAliases = remember(state.catalog) {
                                state.catalog.associate { it.id to it.aliases }
                            },
                            statusFilter = state.manager.statusFilter,
                            orderOverrides = state.manager.orderQuantityOverrides,
                            isLoading = state.manager.isLoading,
                            isAdjusting = state.manager.isAdjusting,
                            shiftFeed = { session.activeBranchId?.let { branch ->
                                key(branch) {
                                    ConsolidatedFeed(
                                        activeRepository, branch, state.historyByBranch[branch],
                                        onOpen = { viewModel.loadHistory(branch) },
                                        onRetry = { viewModel.loadHistory(branch, refresh = true) },
                                        onMore = { viewModel.loadHistory(branch, more = true) },
                                    )
                                }
                            } },
                            supervisorDirectory = { session.activeBranchId?.let { branch ->
                                key(branch) {
                                    SupervisorDirectory(
                                        activeRepository, branch, state.admin.supervisors,
                                        onAdd = { viewModel.addSupervisor(branch, it) },
                                        onDeactivate = { viewModel.deactivateSupervisor(branch, it) },
                                    )
                                }
                            } },
                            admin = state.admin,
                            bulkStockActions = BulkStockActions(
                                edit = viewModel::editBulkStock,
                                preview = viewModel::previewBulkStock,
                                commit = viewModel::commitBulkStock,
                                template = viewModel::stockCountTemplate,
                            ),
                            adminActions = AdminInventoryActions(
                                onRetryLoad = viewModel::loadAdminCatalog,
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
                                onBeginEditPreset = viewModel::beginEditCatalogPreset,
                                onCancelEditPreset = viewModel::cancelEditCatalogPreset,
                                onSavePreset = viewModel::saveCatalogPreset,
                                onImportTextChange = viewModel::setCatalogImportText,
                                onParseImport = viewModel::parseCatalogImportPreview,
                                onCommitImport = viewModel::commitCatalogImport,
                            ),
                            summaryError = state.manager.summaryError,
                            errorMessage = state.errorMessage,
                            successMessage = state.successMessage,
                            onRefresh = viewModel::refreshAll,
                            onLogout = viewModel::signOut,
                            onBranchChange = viewModel::switchBranch,
                            onFilterChange = viewModel::setManagerStatusFilter,
                            onOrderOverrideChange = viewModel::setOrderQuantityOverride,
                            onOrderOverrideReset = viewModel::resetOrderQuantityOverride,
                            onSubmitAdjustment = viewModel::submitAdjustment,
                            adjustmentTarget = state.manager.adjustmentTarget,
                            adjustmentError = state.manager.adjustmentError,
                            onBeginAdjustment = viewModel::beginAdjustment,
                            onDismissAdjustment = viewModel::dismissAdjustment,
                            pendingAdjustment = state.manager.pendingAdjustment,
                            onRetryAdjustment = viewModel::retryAdjustment,
                            onAbandonAdjustment = viewModel::abandonAdjustment,
                            onClearMessages = viewModel::clearMessages,
                            isUpdatingPassword = state.manager.isUpdatingPassword,
                            passwordUpdateError = state.manager.passwordUpdateError,
                            onClearPasswordUpdateError = viewModel::clearPasswordUpdateError,
                            onUpdatePassword = viewModel::updatePassword,
                            onSwitchToDispatch = {
                                if (!state.isBranchSwitching) adminDispatchMode = true
                            },
                        )
                    }
                }
            }
        }
        }
    }
}
