package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.model.ServerStatus
import com.example.data.model.ThemePreference
import com.example.ui.components.FloatingGlassNavBar
import com.example.ui.components.FloatingGlassNavRail
import com.example.ui.components.GlassNavDestination
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.SplashOverlay
import com.example.ui.screens.DevicesScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TransfersScreen
import com.example.ui.screens.WatchPartyScreen
import com.example.ui.screens.WebPreviewScreen
import com.example.ui.theme.LocalShareTheme
import com.example.utils.SharedPayload
import com.example.utils.ShortcutAction
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object FilesRoute
@Serializable data object TransfersRoute
@Serializable data object DevicesRoute
@Serializable data object SettingsRoute
@Serializable data object WebPreviewRoute
@Serializable data object WatchPartyRoute

private data class NavItem(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any,
    val tag: String,
)

private val TopNavItems = listOf(
    NavItem(R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home, HomeRoute, "nav_home"),
    NavItem(R.string.nav_files, Icons.Rounded.Folder, Icons.Outlined.Folder, FilesRoute, "nav_files"),
    NavItem(R.string.nav_transfers, Icons.Rounded.SwapVert, Icons.Outlined.SwapVert, TransfersRoute, "nav_transfers"),
    NavItem(R.string.nav_devices, Icons.Rounded.Devices, Icons.Outlined.Devices, DevicesRoute, "nav_devices"),
    NavItem(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, SettingsRoute, "nav_settings"),
)

@Composable
fun LocalShareApp(
    viewModel: MainViewModel,
    pendingShortcut: ShortcutAction? = null,
    onShortcutHandled: () -> Unit = {},
    pendingSharePayload: SharedPayload? = null,
    onSharePayloadHandled: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (uiState.settings.themePreference) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    LocalShareTheme(darkTheme = darkTheme) {
        val context = LocalContext.current
        val navController = rememberNavController()
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()

        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination
        val isPreviewScreen = currentDestination?.hasRoute(WebPreviewRoute::class) == true ||
            currentDestination?.hasRoute(WatchPartyRoute::class) == true
        val isFilesScreen = currentDestination?.hasRoute(FilesRoute::class) == true
        var showSplash by rememberSaveable { mutableStateOf(true) }

        val filePickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            if (uris.isNotEmpty()) {
                viewModel.importFiles(uris)
            }
        }

        val notifPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
        ) {
            // Proceed to start server regardless of notification permission outcome
            viewModel.toggleSharing()
        }

        val onToggleSharingWithPermission: () -> Unit = {
            val isStarting = uiState.serverStatus == ServerStatus.STOPPED ||
                uiState.serverStatus == ServerStatus.ERROR
            if (isStarting && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.toggleSharing()
                }
            } else {
                viewModel.toggleSharing()
            }
        }

        LaunchedEffect(Unit) {
            viewModel.messages.collect { msg ->
                snackbarHostState.showSnackbar(msg)
            }
        }

        val navigateTopLevel: (Any) -> Unit = { target ->
            navController.navigate(target) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        LaunchedEffect(pendingShortcut) {
            val shortcut = pendingShortcut ?: return@LaunchedEffect
            when (shortcut) {
                ShortcutAction.START_SHARING -> {
                    navigateTopLevel(HomeRoute)
                    val isStopped = uiState.serverStatus == ServerStatus.STOPPED ||
                        uiState.serverStatus == ServerStatus.ERROR
                    if (isStopped && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.startSharing()
                        }
                    } else if (isStopped) {
                        viewModel.startSharing()
                    }
                }
                ShortcutAction.STOP_SHARING -> {
                    navigateTopLevel(HomeRoute)
                    viewModel.stopSharing()
                }
                ShortcutAction.OPEN_FILES -> navigateTopLevel(FilesRoute)
                ShortcutAction.OPEN_TRANSFERS -> navigateTopLevel(TransfersRoute)
                ShortcutAction.OPEN_HOTSPOT -> {
                    navigateTopLevel(HomeRoute)
                    viewModel.openHotspotSettings(context)
                }
            }
            onShortcutHandled()
        }

        LaunchedEffect(pendingSharePayload) {
            val payload = pendingSharePayload ?: return@LaunchedEffect
            viewModel.handleSharedPayload(payload)
            when (payload) {
                is SharedPayload.Files -> navigateTopLevel(FilesRoute)
                is SharedPayload.Text, is SharedPayload.Mixed -> navigateTopLevel(HomeRoute)
            }
            val isStopped = uiState.serverStatus == ServerStatus.STOPPED ||
                uiState.serverStatus == ServerStatus.ERROR
            if (isStopped) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.startSharing()
                    }
                } else {
                    viewModel.startSharing()
                }
            }
            onSharePayloadHandled()
        }

        LiquidGlassBackdrop {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 700.dp

                val destinations = TopNavItems.map { item ->
                    val selected = currentDestination?.hasRoute(item.route::class) == true
                    val badgeCount = when (item.route) {
                        TransfersRoute -> uiState.activeTransferCount
                        DevicesRoute -> uiState.connectedDeviceCount
                        else -> 0
                    }
                    GlassNavDestination(
                        label = stringResource(item.labelRes),
                        selectedIcon = item.selectedIcon,
                        unselectedIcon = item.unselectedIcon,
                        selected = selected,
                        badgeCount = badgeCount,
                        tag = if (useRail) "${item.tag}_rail" else item.tag,
                        onClick = { navigateTopLevel(item.route) },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars),
                ) {
                    if (useRail && !isPreviewScreen) {
                        FloatingGlassNavRail(
                            items = destinations,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        NavHost(
                            navController = navController,
                            startDestination = HomeRoute,
                            enterTransition = {
                                fadeIn(tween(185, easing = FastOutSlowInEasing)) +
                                    scaleIn(
                                        initialScale = 0.982f,
                                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                                    )
                            },
                            exitTransition = {
                                fadeOut(tween(130, easing = FastOutSlowInEasing))
                            },
                            popEnterTransition = {
                                fadeIn(tween(185, easing = FastOutSlowInEasing)) +
                                    scaleIn(
                                        initialScale = 0.985f,
                                        animationSpec = tween(190, easing = FastOutSlowInEasing),
                                    )
                            },
                            popExitTransition = {
                                fadeOut(tween(130, easing = FastOutSlowInEasing))
                            },
                        ) {
                            composable<HomeRoute> {
                                HomeScreen(
                                    uiState = uiState,
                                    onToggleSharing = onToggleSharingWithPermission,
                                    onRefreshNetwork = viewModel::refreshNetwork,
                                    onOpenHotspotSettings = { viewModel.openHotspotSettings(context) },
                                    onOpenWebPreview = { navController.navigate(WebPreviewRoute) },
                                    onPickFiles = { filePickerLauncher.launch(arrayOf("*/*")) },
                                    onTogglePinVisibility = viewModel::togglePinVisibility,
                                    onRegeneratePin = viewModel::regeneratePin,
                                    onCycleTheme = viewModel::cycleTheme,
                                    onNavigateToDevices = { navigateTopLevel(DevicesRoute) },
                                    onNavigateToFiles = { navigateTopLevel(FilesRoute) },
                                    onAddNote = viewModel::addNote,
                                    onDeleteNote = viewModel::deleteNote,
                                    onClearNotes = viewModel::clearNotes,
                                    onOpenWatchParty = { navController.navigate(WatchPartyRoute) },
                                    onEndWatchParty = viewModel::stopWatchParty,
                                    onCopyToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                    onDismissError = viewModel::clearError,
                                )
                            }
                            composable<FilesRoute> {
                                FilesScreen(
                                    uiState = uiState,
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onFilterChange = viewModel::updateFileFilter,
                                    onSortChange = viewModel::updateFileSort,
                                    onPickFiles = { filePickerLauncher.launch(arrayOf("*/*")) },
                                    onDeleteFile = viewModel::deleteFile,
                                    onStartWatchParty = { file ->
                                        val isStopped = uiState.serverStatus == ServerStatus.STOPPED ||
                                            uiState.serverStatus == ServerStatus.ERROR
                                        if (isStopped) {
                                            onToggleSharingWithPermission()
                                        }
                                        if (viewModel.startWatchParty(file)) {
                                            navController.navigate(WatchPartyRoute)
                                        }
                                    },
                                    getDiskFile = viewModel::getDiskFile,
                                )
                            }
                            composable<TransfersRoute> {
                                TransfersScreen(
                                    uiState = uiState,
                                    onTabChange = viewModel::updateTransferTab,
                                    onCancelTransfer = viewModel::cancelTransfer,
                                    onClearHistory = viewModel::clearTransferHistory,
                                )
                            }
                            composable<DevicesRoute> {
                                DevicesScreen(
                                    uiState = uiState,
                                    onRevokeDevice = viewModel::revokeDevice,
                                    onRestoreDevice = viewModel::restoreDevice,
                                )
                            }
                            composable<SettingsRoute> {
                                SettingsScreen(
                                    uiState = uiState,
                                    onUpdateDeviceName = viewModel::updateDeviceName,
                                    onUpdatePort = viewModel::updatePort,
                                    onUpdatePinRequired = viewModel::updatePinRequired,
                                    onUpdateSessionPin = viewModel::updateSessionPin,
                                    onRegeneratePin = viewModel::regeneratePin,
                                    onUpdateAllowDeleteByPeers = viewModel::updateAllowDeleteByPeers,
                                    onUpdateMaxConcurrentTransfers = viewModel::updateMaxConcurrentTransfers,
                                    onUpdateMaxUploadSizeMb = viewModel::updateMaxUploadSizeMb,
                                    onUpdateDirectTransferEnabled = viewModel::updateDirectTransferEnabled,
                                    onUpdateAutoStopMinutes = viewModel::updateAutoStopMinutes,
                                    onUpdateSessionExpireMinutes = viewModel::updateSessionExpireMinutes,
                                    onUpdateThemePreference = viewModel::updateThemePreference,
                                    onClearTransferHistory = viewModel::clearTransferHistory,
                                )
                            }
                            composable<WebPreviewRoute>(
                                enterTransition = {
                                    slideInVertically(
                                        initialOffsetY = { it / 12 },
                                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                                    ) + fadeIn(tween(190))
                                },
                                exitTransition = {
                                    slideOutVertically(
                                        targetOffsetY = { it / 12 },
                                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                                    ) + fadeOut(tween(150))
                                },
                                popExitTransition = {
                                    slideOutVertically(
                                        targetOffsetY = { it / 12 },
                                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                                    ) + fadeOut(tween(150))
                                },
                            ) {
                                WebPreviewScreen(
                                    url = uiState.previewUrl,
                                    port = uiState.activePort,
                                    onBack = { navController.popBackStack() },
                                )
                            }
                            composable<WatchPartyRoute>(
                                enterTransition = {
                                    slideInVertically(
                                        initialOffsetY = { it / 14 },
                                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                                    ) + fadeIn(tween(190))
                                },
                                exitTransition = {
                                    fadeOut(tween(150))
                                },
                                popExitTransition = {
                                    slideOutVertically(
                                        targetOffsetY = { it / 14 },
                                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                                    ) + fadeOut(tween(150))
                                },
                            ) {
                                val party = uiState.watchPartyState
                                val activeFile = remember(party.fileId, uiState.files) {
                                    uiState.files.firstOrNull { it.id == party.fileId }
                                }
                                WatchPartyScreen(
                                    watchPartyState = party,
                                    activeFile = activeFile,
                                    connectedDeviceCount = uiState.connectedDeviceCount,
                                    getDiskFile = viewModel::getDiskFile,
                                    parseContentUri = viewModel::parseSafeContentUri,
                                    onSyncPlayback = viewModel::updateWatchPartyPlayback,
                                    onEndParty = viewModel::stopWatchParty,
                                    onBack = { navController.popBackStack() },
                                )
                            }
                        }

                        // Animated floating capsule Add Files FAB on Files tab
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isFilesScreen,
                            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.86f, animationSpec = tween(200, easing = FastOutSlowInEasing)),
                            exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.86f, animationSpec = tween(150)),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(
                                    end = 16.dp,
                                    bottom = if (useRail) 20.dp else 86.dp,
                                ),
                        ) {
                            ExtendedFloatingActionButton(
                                onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                text = { Text(stringResource(R.string.action_add_files)) },
                                shape = CircleShape,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                elevation = FloatingActionButtonDefaults.elevation(
                                    defaultElevation = 10.dp,
                                ),
                                modifier = Modifier.testTag("files_add_fab"),
                            )
                        }

                        // Snackbar positioned cleanly above floating glass bar
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    bottom = if (!useRail && !isPreviewScreen) 84.dp else 18.dp,
                                ),
                        )

                        // Floating Liquid Glass bottom navigation capsule on phones/compact screens
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !useRail && !isPreviewScreen,
                            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }),
                            exit = fadeOut(tween(130)) + slideOutVertically(targetOffsetY = { it / 2 }),
                            modifier = Modifier.align(Alignment.BottomCenter),
                        ) {
                            FloatingGlassNavBar(items = destinations)
                        }
                    }
                }

                // Minimalist first-launch splash overlay (skips on rotation, shortcuts & Share Sheet)
                SplashOverlay(
                    visible = showSplash && pendingShortcut == null && pendingSharePayload == null,
                    onFinished = { showSplash = false },
                )
            }
        }
    }
}
