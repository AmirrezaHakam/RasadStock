package org.example.project.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.example.project.theme.AppThemeTokens
import org.example.project.ui.components.AppIcons
import org.example.project.ui.components.RasadClickableCard
import org.example.project.ui.components.RasadSegmentedSelector
import org.example.project.ui.components.rasadFieldColors

private enum class LoginRoleTab(val label: String) {
    SUPERVISOR("مسئول شیفت"),
    MANAGER("مدیر شعبه"),
}

@Composable
fun LoginScreen(
    isLoading: Boolean,
    errorMessage: String?,
    onDemoSupervisor: () -> Unit,
    onManagerSignIn: (email: String, password: String) -> Unit,
    onDemoManager: (() -> Unit)? = null,
) {
    var selectedTab by rememberSaveable { mutableStateOf(LoginRoleTab.SUPERVISOR) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var dismissedError by rememberSaveable { mutableStateOf<String?>(null) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 350.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = AppThemeTokens.surfaceColors.card,
                border = BorderStroke(1.dp, AppThemeTokens.surfaceColors.outline),
                shadowElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    BrandHeader()

                    if (errorMessage != null && dismissedError != errorMessage) {
                        LoginErrorBanner(
                            message = errorMessage,
                            onDismiss = { dismissedError = errorMessage },
                        )
                    }

                    RoleTabSwitcher(
                        selectedTab = selectedTab,
                        enabled = !isLoading,
                        onSelectTab = { selectedTab = it },
                    )

                    when (selectedTab) {
                        LoginRoleTab.SUPERVISOR -> {
                            SupervisorQuickEntryCard(
                                isCardLoading = isLoading,
                                enabled = !isLoading,
                                onClick = onDemoSupervisor,
                            )
                        }

                        LoginRoleTab.MANAGER -> {
                            ManagerCredentialsForm(
                                email = email,
                                password = password,
                                isLoading = isLoading,
                                onEmailChange = { email = it },
                                onPasswordChange = { password = it },
                                onSubmit = { onManagerSignIn(email, password) },
                            )
                        }
                    }

                    if (onDemoManager != null) {
                        QuickDemoLoginSection(
                            enabled = !isLoading,
                            onDemoSupervisor = onDemoSupervisor,
                            onDemoManager = onDemoManager,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickDemoLoginSection(
    enabled: Boolean,
    onDemoSupervisor: () -> Unit,
    onDemoManager: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HorizontalDivider(modifier = Modifier.weight(1f), color = surfaces.outline)
            Text(
                text = "ورود سریع برای نمایش (نسخه دمو)",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            HorizontalDivider(modifier = Modifier.weight(1f), color = surfaces.outline)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickDemoButton(
                label = "پنل سرپرست شیفت",
                icon = AppIcons.InventoryBox,
                enabled = enabled,
                onClick = onDemoSupervisor,
                modifier = Modifier.weight(1f),
            )
            QuickDemoButton(
                label = "پنل مدیر انبار",
                icon = AppIcons.BarChart,
                enabled = enabled,
                onClick = onDemoManager,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickDemoButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 44.dp),
        shape = RoundedCornerShape(12.dp),
        color = surfaces.tile,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, surfaces.outlineStrong),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun BrandHeader() {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.primaryContainer,
            contentColor = colors.primary,
            border = BorderStroke(1.dp, status.healthyBorder ?: surfaces.outline),
        ) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Warehouse,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "رصد انبار",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "سامانه پایش موجودی و ثبت حواله شیفت شعبه",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LoginErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    val surfaces = AppThemeTokens.surfaceColors
    val status = AppThemeTokens.statusColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = status.criticalContainer,
        contentColor = status.criticalContent,
        border = BorderStroke(1.dp, status.criticalBorder ?: surfaces.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = AppIcons.Warning,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = "بستن پیام",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun RoleTabSwitcher(
    selectedTab: LoginRoleTab,
    enabled: Boolean,
    onSelectTab: (LoginRoleTab) -> Unit,
) {
    RasadSegmentedSelector(
        options = LoginRoleTab.entries,
        selected = selectedTab,
        label = { it.label },
        onSelect = onSelectTab,
        enabled = enabled,
    )
}

@Composable
private fun ManagerCredentialsForm(
    email: String,
    password: String,
    isLoading: Boolean,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val fieldColors = rasadFieldColors()
    val fieldShape = RoundedCornerShape(12.dp)
    var passwordVisible by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "ایمیل یا نام کاربری",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = email,
                    onValueChange = onEmailChange,
                    placeholder = { Text("nasrin@rasadstock.ir", style = MaterialTheme.typography.bodyMedium) },
                    singleLine = true,
                    enabled = !isLoading,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "رمز عبور",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = password,
                    onValueChange = onPasswordChange,
                    placeholder = { Text("••••••••", style = MaterialTheme.typography.bodyMedium) },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            enabled = !isLoading,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) AppIcons.VisibilityOff else AppIcons.Visibility,
                                contentDescription = if (passwordVisible) "پنهان کردن رمز عبور" else "نمایش رمز عبور",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                    singleLine = true,
                    enabled = !isLoading,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (!isLoading) onSubmit()
                        },
                    ),
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                )
            }
        }

        Button(
            onClick = onSubmit,
            enabled = !isLoading,
            shape = fieldShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
            ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = colors.onPrimary,
                )
                Spacer(Modifier.size(8.dp))
            }
            Text(
                text = "ورود مدیر شعبه",
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SupervisorQuickEntryCard(
    isCardLoading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surfaces = AppThemeTokens.surfaceColors
    RasadClickableCard(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        containerColor = if (isCardLoading) colors.primaryContainer.copy(alpha = 0.45f) else surfaces.tile,
        borderColor = if (isCardLoading) colors.primary else surfaces.outlineStrong,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.primaryContainer,
                contentColor = colors.primary,
            ) {
                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.InventoryBox,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "ورود سریع مسئول شیفت",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                Text(
                    text = "ثبت حواله مصرفی شیفت",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }

            if (isCardLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = colors.primary,
                )
            } else {
                Icon(
                    imageVector = AppIcons.ChevronForward,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
