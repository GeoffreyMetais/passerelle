package fr.passerelle.client.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldLayout
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.window.core.layout.WindowWidthSizeClass
import fr.passerelle.client.config.DemoBuildConfig
import fr.passerelle.client.core.data.demo.DemoModeController
import fr.passerelle.client.core.designsystem.component.PasserelleBrandMark
import fr.passerelle.client.core.designsystem.component.PasserelleReadOnlyPill
import fr.passerelle.client.core.designsystem.component.PlatformNavBackHandler
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.app_badge_readonly
import fr.passerelle.client.core.designsystem.resources.app_name
import fr.passerelle.client.core.designsystem.resources.app_readonly_pill
import fr.passerelle.client.core.designsystem.resources.nav_files
import fr.passerelle.client.core.designsystem.resources.nav_settings
import fr.passerelle.client.core.designsystem.resources.nav_shares
import fr.passerelle.client.core.designsystem.theme.Layout
import fr.passerelle.client.core.designsystem.theme.PasserelleTheme
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.usecase.GetRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.ObserveAuthStateUseCase
import fr.passerelle.client.core.domain.usecase.ObserveRootFoldersUseCase
import fr.passerelle.client.core.platform.PlatformActions
import fr.passerelle.client.core.platform.ThemeMode
import fr.passerelle.client.core.platform.ThemePreferenceStore
import fr.passerelle.client.feature.auth.presentation.AuthViewModel
import fr.passerelle.client.feature.auth.ui.AuthRoute
import fr.passerelle.client.feature.files.presentation.FilesViewModel
import fr.passerelle.client.feature.files.ui.FilesRoute
import fr.passerelle.client.feature.settings.presentation.SettingsViewModel
import fr.passerelle.client.feature.settings.ui.SettingsRoute
import fr.passerelle.client.feature.shares.presentation.IncomingSharePayload
import fr.passerelle.client.feature.shares.presentation.SharesViewModel
import fr.passerelle.client.feature.shares.ui.SharesRoute
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Serializable
sealed interface AppDestination {
    @Serializable
    data class Files(val path: String = "") : AppDestination

    @Serializable
    data object Shares : AppDestination

    @Serializable
    data object Settings : AppDestination
}

internal fun isFilesDestination(destination: AppDestination?): Boolean =
    destination == null || destination is AppDestination.Files

internal fun isAllRootsReadOnly(roots: List<RootFolder>): Boolean =
    roots.isNotEmpty() && roots.all { it.isReadOnly }

internal fun navBackDepthFor(destination: AppDestination?): Int = when (destination) {
    is AppDestination.Files -> destination.path
        .split('/')
        .count { it.isNotEmpty() }
    AppDestination.Shares -> 1
    AppDestination.Settings -> 1
    null -> 0
}

internal enum class TopLevelTabAction {
    NO_OP,
    SWITCH_TAB,
    POP_FILES_TO_ROOT,
}

internal fun resolveTopLevelTabAction(
    currentDestination: AppDestination?,
    targetDestination: AppDestination,
): TopLevelTabAction = when {
    targetDestination is AppDestination.Files &&
        currentDestination is AppDestination.Files &&
        currentDestination.path.trim('/').isNotEmpty() -> TopLevelTabAction.POP_FILES_TO_ROOT

    targetDestination is AppDestination.Files &&
        currentDestination is AppDestination.Files -> TopLevelTabAction.NO_OP

    currentDestination == targetDestination -> TopLevelTabAction.NO_OP

    else -> TopLevelTabAction.SWITCH_TAB
}

internal fun navigationSuiteTypeFor(
    widthSizeClass: WindowWidthSizeClass,
): NavigationSuiteType = if (widthSizeClass == WindowWidthSizeClass.COMPACT) {
    NavigationSuiteType.NavigationBar
} else {
    NavigationSuiteType.NavigationRail
}

internal fun usesTwoPaneSettingsLayout(
    widthSizeClass: WindowWidthSizeClass,
): Boolean = widthSizeClass == WindowWidthSizeClass.EXPANDED

internal fun resolveDarkTheme(
    themeMode: ThemeMode,
    systemDark: Boolean,
): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

internal fun topAppBarDividerAlpha(collapsedFraction: Float): Float =
    0.45f * (1f - collapsedFraction.coerceIn(0f, 1f))

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun PasserelleAppRoot(
    incomingShare: IncomingSharePayload? = null,
    onIncomingShareConsumed: () -> Unit = {},
    onDarkThemeChanged: (Boolean) -> Unit = {},
    isDemoMode: Boolean = DemoBuildConfig.IS_DEMO_MODE,
) {
    val koin = getKoin()
    val demoModeController = remember(isDemoMode, koin) {
        if (isDemoMode) koin.getOrNull<DemoModeController>() else null
    }
    val demoResetVersion = demoModeController?.resetVersion?.collectAsStateWithLifecycle()?.value ?: 0

    val themePreferenceStore: ThemePreferenceStore = koinInject()
    val themeMode by themePreferenceStore.themeMode.collectAsStateWithLifecycle()
    val useDarkTheme = resolveDarkTheme(
        themeMode = themeMode,
        systemDark = isSystemInDarkTheme(),
    )

    LaunchedEffect(useDarkTheme) {
        onDarkThemeChanged(useDarkTheme)
    }

    val observeAuthStateUseCase: ObserveAuthStateUseCase = koinInject()
    val refreshCurrentUserUseCase: fr.passerelle.client.core.domain.usecase.RefreshCurrentUserUseCase = koinInject()
    val observeRootFoldersUseCase: ObserveRootFoldersUseCase = koinInject()
    val getRootFoldersUseCase: GetRootFoldersUseCase = koinInject()
    val platformActions: PlatformActions = koinInject()
    val authStateFlow = remember(observeAuthStateUseCase) { observeAuthStateUseCase() }
    val isAuthenticated by authStateFlow.collectAsStateWithLifecycle()
    val rootFoldersFlow = remember(observeRootFoldersUseCase) { observeRootFoldersUseCase() }
    val rootFolders by rootFoldersFlow.collectAsStateWithLifecycle()
    val isAllRootsReadOnly = isAllRootsReadOnly(rootFolders)

    LaunchedEffect(isAuthenticated, demoResetVersion) {
        if (isAuthenticated) {
            val userRes = refreshCurrentUserUseCase()
            if (userRes is fr.passerelle.client.core.domain.error.Resource.Success &&
                userRes.data.role == fr.passerelle.client.core.domain.model.UserRole.ADMIN
            ) {
                getRootFoldersUseCase()
            }
        }
    }

    val widthSizeClass = currentWindowAdaptiveInfo().windowSizeClass.windowWidthSizeClass
    val navigationLayoutType = navigationSuiteTypeFor(widthSizeClass = widthSizeClass)
    val useTwoPaneSettings = usesTwoPaneSettingsLayout(widthSizeClass = widthSizeClass)
    val isRailLayout = navigationLayoutType == NavigationSuiteType.NavigationRail

    PasserelleTheme(darkTheme = useDarkTheme) {
        val content: @Composable () -> Unit = {
        key(demoResetVersion) {
        if (!isAuthenticated) {
            val authViewModel: AuthViewModel = koinViewModel()
            AuthRoute(
                viewModel = authViewModel,
                onLoginSuccess = {},
            )
        } else {
            val navController = rememberNavController()
            val backStackEntry by navController.currentBackStackEntryAsState()

            val browseDirectoryUseCase: fr.passerelle.client.core.domain.usecase.BrowseDirectoryUseCase = koinInject()
            val uploadFilesToFolderUseCase: fr.passerelle.client.core.domain.usecase.UploadFilesToFolderUseCase = koinInject()
            val uploadAndShareFileUseCase: fr.passerelle.client.core.domain.usecase.UploadAndShareFileUseCase = koinInject()

            LaunchedEffect(incomingShare) {
                if (incomingShare is IncomingSharePayload.Text || incomingShare is IncomingSharePayload.File) {
                    navController.navigate(AppDestination.Shares) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }

            val currentDestination: AppDestination? = when {
                backStackEntry == null -> null
                backStackEntry?.destination?.hasRoute<AppDestination.Shares>() == true -> AppDestination.Shares
                backStackEntry?.destination?.hasRoute<AppDestination.Settings>() == true -> AppDestination.Settings
                backStackEntry?.destination?.hasRoute<AppDestination.Files>() == true ->
                    backStackEntry?.toRoute<AppDestination.Files>()
                else -> null
            }
            val isFilesSelected = isFilesDestination(currentDestination)
            val isSharesSelected = currentDestination is AppDestination.Shares
            val isSettingsSelected = currentDestination is AppDestination.Settings
            val navBackDepth = navBackDepthFor(currentDestination)

            PlatformNavBackHandler(
                enabled = navBackDepth > 0,
                backDepth = navBackDepth,
            ) {
                navController.popBackStack()
            }

            fun navigateTo(dest: AppDestination) {
                when (resolveTopLevelTabAction(currentDestination, dest)) {
                    TopLevelTabAction.NO_OP -> Unit
                    TopLevelTabAction.POP_FILES_TO_ROOT -> {
                        val popped = navController.popBackStack(
                            route = AppDestination.Files(),
                            inclusive = false,
                        )
                        if (!popped) {
                            navController.navigate(AppDestination.Files()) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    inclusive = true
                                    saveState = false
                                }
                                launchSingleTop = true
                            }
                        }
                    }
                    TopLevelTabAction.SWITCH_TAB -> {
                        navController.navigate(dest) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && (event.isCtrlPressed || event.isMetaPressed)) {
                            when (event.key) {
                                Key.One -> {
                                    navigateTo(AppDestination.Files())
                                    true
                                }
                                Key.Two -> {
                                    navigateTo(AppDestination.Shares)
                                    true
                                }
                                Key.Three -> {
                                    navigateTo(AppDestination.Settings)
                                    true
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    },
                color = MaterialTheme.colorScheme.surface,
            ) {
                NavigationSuiteScaffoldLayout(
                    layoutType = navigationLayoutType,
                    navigationSuite = {
                        val navItems = listOf(
                            Triple(isFilesSelected, AppDestination.Files(), Pair(Icons.Default.Folder, Res.string.nav_files)),
                            Triple(isSharesSelected, AppDestination.Shares, Pair(Icons.Default.Link, Res.string.nav_shares)),
                            Triple(isSettingsSelected, AppDestination.Settings, Pair(Icons.Default.Settings, Res.string.nav_settings)),
                        )
                        if (isRailLayout) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                windowInsets = WindowInsets.systemBars.only(
                                    WindowInsetsSides.Vertical + WindowInsetsSides.Start,
                                ),
                            ) {
                                navItems.forEach { (selected, dest, iconAndLabel) ->
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTo(dest) },
                                        icon = { Icon(iconAndLabel.first, contentDescription = null) },
                                        label = {
                                            Text(
                                                text = stringResource(iconAndLabel.second),
                                                modifier = Modifier.padding(horizontal = Spacing.xs),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier
                                            .padding(horizontal = Spacing.xs)
                                            .padding(top = Spacing.sm)
                                            .pointerHoverIcon(PointerIcon.Hand),
                                    )
                                }
                            }
                        } else {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            ) {
                                navItems.forEach { (selected, dest, iconAndLabel) ->
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTo(dest) },
                                        icon = { Icon(iconAndLabel.first, contentDescription = null) },
                                        label = {
                                            Text(
                                                text = stringResource(iconAndLabel.second),
                                                modifier = Modifier.padding(horizontal = Spacing.xs),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier
                                            .padding(horizontal = Spacing.xs)
                                            .pointerHoverIcon(PointerIcon.Hand),
                                    )
                                }
                            }
                        }
                    },
                ) {
                    val consumedNavInsets = if (isRailLayout) {
                        WindowInsets.systemBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Start)
                    } else {
                        NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Bottom)
                    }

                    val topAppBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

                    LaunchedEffect(currentDestination) {
                        topAppBarScrollBehavior.state.heightOffset = 0f
                        topAppBarScrollBehavior.state.contentOffset = 0f
                    }

                    Scaffold(
                        modifier = Modifier
                            .consumeWindowInsets(consumedNavInsets)
                            .nestedScroll(topAppBarScrollBehavior.nestedScrollConnection),
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        topBar = {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                TopAppBar(
                                    title = {
                                        val sectionTitle = when (currentDestination) {
                                            is AppDestination.Shares -> stringResource(Res.string.nav_shares)
                                            is AppDestination.Settings -> stringResource(Res.string.nav_settings)
                                            is AppDestination.Files, null -> stringResource(Res.string.nav_files)
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                        ) {
                                            PasserelleBrandMark(
                                                title = stringResource(Res.string.app_name),
                                                subtitle = sectionTitle,
                                                badgeText = if (!isRailLayout && isAllRootsReadOnly) {
                                                    stringResource(Res.string.app_badge_readonly)
                                                } else {
                                                    null
                                                },
                                            )
                                            if (isRailLayout && isAllRootsReadOnly) {
                                                PasserelleReadOnlyPill(
                                                    label = stringResource(Res.string.app_readonly_pill),
                                                )
                                            }
                                        }
                                    },
                                    windowInsets = if (isDemoMode) {
                                        WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)
                                    } else {
                                        WindowInsets.statusBars.union(
                                            WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal),
                                        )
                                    },
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    ),
                                    scrollBehavior = topAppBarScrollBehavior,
                                )
                                val dividerAlpha = topAppBarDividerAlpha(
                                    topAppBarScrollBehavior.state.collapsedFraction,
                                )
                                if (dividerAlpha > 0f) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = dividerAlpha),
                                    )
                                }
                            }
                        },
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding())
                                .windowInsetsPadding(
                                    WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal),
                                ),
                        ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = Layout.maxContentWidth)
                                .fillMaxHeight()
                                .align(Alignment.Center),
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = AppDestination.Files(),
                            ) {
                                composable<AppDestination.Files> { backStackEntry ->
                                    val route = backStackEntry.toRoute<AppDestination.Files>()
                                    val filesViewModel: FilesViewModel = koinViewModel(
                                        parameters = { parametersOf(route.path) },
                                    )
                                    FilesRoute(
                                        viewModel = filesViewModel,
                                        onOpenExternalUrl = platformActions::openExternalUrl,
                                        onOpenDirectory = { path ->
                                            navController.navigate(AppDestination.Files(path = path))
                                        },
                                        onNavigateToBreadcrumb = { breadcrumb ->
                                            val popped = navController.popBackStack(
                                                route = AppDestination.Files(path = breadcrumb.path),
                                                inclusive = false,
                                            )
                                            if (!popped) {
                                                navController.navigate(AppDestination.Files(path = breadcrumb.path))
                                            }
                                        },
                                    )
                                }
                                composable<AppDestination.Shares> {
                                    val sharesViewModel: SharesViewModel = koinViewModel()
                                    SharesRoute(
                                         viewModel = sharesViewModel,
                                         incomingShare = incomingShare,
                                         onIncomingShareConsumed = onIncomingShareConsumed,
                                     )
                                }
                                composable<AppDestination.Settings> {
                                    val settingsViewModel: SettingsViewModel = koinViewModel()
                                    SettingsRoute(
                                        viewModel = settingsViewModel,
                                        useTwoPaneLayout = useTwoPaneSettings,
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }

            if (incomingShare is IncomingSharePayload.MultipleFiles) {
                IncomingMultipleFilesDialog(
                    files = incomingShare.pickedFiles,
                    roots = rootFolders,
                    browseDirectoryUseCase = browseDirectoryUseCase,
                    uploadFilesToFolderUseCase = uploadFilesToFolderUseCase,
                    uploadAndShareFileUseCase = uploadAndShareFileUseCase,
                    onUploadedToFolder = { targetDir ->
                        onIncomingShareConsumed()
                        navController.navigate(AppDestination.Files(path = targetDir)) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = false
                            }
                            launchSingleTop = true
                        }
                    },
                    onSharesCreated = {
                        onIncomingShareConsumed()
                        navController.navigate(AppDestination.Shares) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onDismiss = onIncomingShareConsumed,
                )
            }
        }
        }
        }

        if (isDemoMode) {
            Column(modifier = Modifier.fillMaxSize()) {
                DemoModeBanner(
                    isCompact = !isRailLayout,
                    onResetDemo = { demoModeController?.resetDemo() },
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    content()
                }
            }
        } else {
            content()
        }
    }
}
