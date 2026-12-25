package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.service.FloatingOverlayService
import com.example.ui.MacroHarlerViewModel
import com.example.ui.components.FloatingHudBadge
import com.example.ui.screens.AiWizardScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.SystemScreen
import com.example.ui.screens.VisionLabScreen
import com.example.ui.theme.MacroHarlerTheme

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val NAV_TABS = listOf(
    NavTab("dashboard", R.string.nav_dashboard, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    NavTab("ai_wizard", R.string.nav_ai, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    NavTab("studio", R.string.nav_studio, Icons.Rounded.Code, Icons.Outlined.Code),
    NavTab("vision_lab", R.string.nav_vision, Icons.Rounded.ImageSearch, Icons.Outlined.ImageSearch),
    NavTab("system", R.string.nav_system, Icons.Rounded.Tune, Icons.Outlined.Tune)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory Firebase App Check wiring with launch intent BEFORE UI/ViewModels
        configureAppCheck(this, intent)

        // STEP 2: Edge-to-edge display
        enableEdgeToEdge()

        setContent {
            MacroHarlerTheme {
                MacroHarlerApp()
            }
        }
    }
}

@Composable
private fun MacroHarlerApp(
    vm: MacroHarlerViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "dashboard"
    val snackbarHostState = remember { SnackbarHostState() }

    val macros by vm.macros.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val schedules by vm.schedules.collectAsStateWithLifecycle()
    val logs by vm.logs.collectAsStateWithLifecycle()
    val allKv by vm.allKv.collectAsStateWithLifecycle()
    val aiMessages by vm.aiMessages.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val runtime by vm.runtimeState.collectAsStateWithLifecycle()
    val routerState by vm.routerState.collectAsStateWithLifecycle()
    val selectedMacroId by vm.selectedMacroId.collectAsStateWithLifecycle()
    val aiUiState by vm.aiUiState.collectAsStateWithLifecycle()
    val pendingImageUri by vm.pendingAiImageUri.collectAsStateWithLifecycle()
    val pendingImageTag by vm.pendingAiImageTag.collectAsStateWithLifecycle()
    val visionState by vm.visionState.collectAsStateWithLifecycle()
    val violations by vm.studioViolations.collectAsStateWithLifecycle()
    val toastMessage by vm.toastMessage.collectAsStateWithLifecycle()
    val ssrfTestOutput by vm.ssrfTestOutput.collectAsStateWithLifecycle()

    var systemInitialTab by remember { mutableIntStateOf(0) }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        vm.handleMediaProjectionResult(result.resultCode, result.data)
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.showToast(if (granted) "Bildirim izni verildi" else "Bildirim izni reddedildi")
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearToast()
    }

    LaunchedEffect(currentRoute) {
        vm.refreshSystemServiceStatus()
    }

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo("dashboard") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val toggleOverlay: () -> Unit = {
        if (!FloatingOverlayService.canDraw(context)) {
            vm.showToast("Kayan panel için 'Diğer uygulamaların üzerinde göster' iznini açın")
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
            )
        } else if (runtime.overlayActive) {
            vm.stopFloatingOverlay()
        } else {
            vm.startFloatingOverlay()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        NAV_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        NAV_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(navController = navController, startDestination = "dashboard") {
                        composable("dashboard") {
                            DashboardScreen(
                                macros = macros,
                                schedules = schedules,
                                runtime = runtime,
                                routerState = routerState,
                                onRunMacro = { vm.runMacro(it) },
                                onStopMacro = { vm.stopMacro() },
                                onEditMacro = {
                                    vm.selectMacro(it.id)
                                    navigateTo("studio")
                                },
                                onCloneMacro = { vm.cloneMacro(it) },
                                onShareMacro = { macro ->
                                    val json = vm.exportMacroJson(macro)
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_SUBJECT, "Macro Harler - ${macro.name}")
                                        putExtra(Intent.EXTRA_TEXT, json)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Makroyu Paylaş"))
                                },
                                onDeleteMacro = { vm.deleteMacro(it) },
                                onCreateMacro = { name, desc -> vm.createNewMacro(name, desc) },
                                onImportMacroJson = { vm.importMacroJson(it) },
                                onToggleOverlay = toggleOverlay,
                                onOpenAiWizard = { navigateTo("ai_wizard") },
                                onOpenSystemSettings = {
                                    systemInitialTab = 0
                                    navigateTo("system")
                                }
                            )
                        }
                        composable("ai_wizard") {
                            AiWizardScreen(
                                messages = aiMessages,
                                aiUiState = aiUiState,
                                routerState = routerState,
                                pendingImageUri = pendingImageUri,
                                pendingImageTag = pendingImageTag,
                                onAttachImage = { uri, tag -> vm.attachAiImage(uri, tag) },
                                onSendPrompt = { vm.sendAiWizardPrompt(it) },
                                onApplyPlan = { plan ->
                                    vm.applyAiPlan(plan) { navigateTo("studio") }
                                },
                                onOpenModelPanel = {
                                    systemInitialTab = 1
                                    navigateTo("system")
                                },
                                onResetChat = { vm.resetAiChat() },
                                onClearError = { vm.clearAiError() }
                            )
                        }
                        composable("studio") {
                            StudioScreen(
                                macros = macros,
                                selectedMacroId = selectedMacroId,
                                violations = violations,
                                logs = logs,
                                runtime = runtime,
                                onSelectMacro = { vm.selectMacro(it) },
                                onLuaChanged = { vm.scanLua(it) },
                                onSaveMacro = { vm.saveMacro(it) },
                                onRunMacro = { vm.runMacro(it) },
                                onTogglePause = { vm.togglePauseMacro() },
                                onStopMacro = { vm.stopMacro() },
                                onClearLogs = { vm.clearLogs() }
                            )
                        }
                        composable("vision_lab") {
                            VisionLabScreen(
                                visionState = visionState,
                                templates = templates,
                                onLoadTestFrame = { vm.loadVisionTestFrame(it) },
                                onLoadLiveCapture = { vm.loadLiveCaptureToVisionLab() },
                                onAddTemplate = { uri, name, score -> vm.addVisualTemplate(uri, name, score) },
                                onCropTemplate = { l, t, r, b, name, score ->
                                    vm.cropAndSaveTemplate(l, t, r, b, name, score)
                                },
                                onApplyRoi = { l, t, r, b -> vm.applyRoiToSelectedTemplate(l, t, r, b) },
                                onTestHpBar = { x1, y, x2, hex -> vm.testHpBarPercent(x1, y, x2, hex) },
                                onUpdateTemplateScore = { tpl, score -> vm.updateTemplateScore(tpl, score) },
                                onSelectTemplate = { vm.selectTemplateForTest(it) },
                                onDeleteTemplate = { vm.deleteTemplate(it) },
                                onUpdateOcrKeyword = { vm.updateOcrKeyword(it) },
                                onSamplePixel = { nx, ny -> vm.samplePixelAtNormalized(nx, ny) },
                                onRunOcrTest = { vm.runVisionOcrTest() },
                                onRunTemplateTest = { vm.runTemplateMatchTest() }
                            )
                        }
                        composable("system") {
                            SystemScreen(
                                initialTab = systemInitialTab,
                                macros = macros,
                                kvEntries = allKv,
                                schedules = schedules,
                                settings = settings,
                                runtime = runtime,
                                routerState = routerState,
                                ssrfTestOutput = ssrfTestOutput,
                                onRequestMediaProjection = {
                                    val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                    mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
                                },
                                onRequestNotificationPerm = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        vm.showToast("Bu Android sürümünde bildirim izni otomatik açıktır")
                                    }
                                },
                                onToggleOverlay = toggleOverlay,
                                onStartFgs = { vm.startForegroundService() },
                                onStopFgs = { vm.stopForegroundService() },
                                onSetMaxCps = { vm.setGlobalMaxCps(it) },
                                onSetHudEnabled = { vm.setHudEnabled(it) },
                                onSetHudOpacity = { vm.setHudOpacity(it) },
                                onPinModel = { vm.modelRouter.pinModel(it) },
                                onToggleModelEnabled = { vm.modelRouter.toggleModelEnabled(it) },
                                onMoveModelPriority = { id, dir -> vm.modelRouter.moveModelPriority(id, dir) },
                                onPingAllModels = { vm.modelRouter.pingAllModels() },
                                onResetCooldowns = { vm.modelRouter.resetCooldowns() },
                                onUpsertKv = { m, k, v, t -> vm.upsertKv(m, k, v, t) },
                                onDeleteKv = { m, k -> vm.deleteKv(m, k) },
                                onUpsertSchedule = { n, m, s, e, kw -> vm.upsertSchedule(n, m, s, e, kw) },
                                onToggleSchedule = { id, en -> vm.toggleSchedule(id, en) },
                                onDeleteSchedule = { vm.deleteSchedule(it) },
                                onTestSsrf = { vm.testSsrfGuard(it) }
                            )
                        }
                    }

                    // In-app Floating HUD Pill when a macro is actively running
                    androidx.compose.animation.AnimatedVisibility(
                        visible = settings.hudEnabled && runtime.isRunning && !runtime.activeMacroName.isNullOrBlank(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp, start = 16.dp, end = 16.dp)
                    ) {
                        FloatingHudBadge(
                            macroName = runtime.activeMacroName.orEmpty(),
                            cps = runtime.currentCps,
                            maxCps = runtime.maxCpsLimit,
                            opacity = settings.hudOpacity,
                            onStopClick = { vm.stopMacro() }
                        )
                    }
                }
            }
        }
    }
}
