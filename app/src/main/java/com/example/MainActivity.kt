package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.BetonRepository
import com.example.data.BonEntity
import com.example.data.BonStatusFilter
import com.example.firebase.BonScannerService
import com.example.firebase.configureAppCheck
import com.example.firebase.signOutUser
import com.example.ui.BetonViewModel
import com.example.ui.UiEvent
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BonFormSheet
import com.example.ui.screens.BonsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.PaymentsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.GestionBetonTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    DASHBOARD("dashboard", R.string.nav_dashboard, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    BONS("bons", R.string.nav_bons, Icons.Rounded.Description, Icons.Outlined.Description),
    PAYMENTS("payments", R.string.nav_payments, Icons.Rounded.Payments, Icons.Outlined.Payments),
    SETTINGS("settings", R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent BEFORE setContent, ViewModels, or any Firebase call.
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            AppRoot()
        }
    }
}

@Composable
private fun AppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val systemDark = isSystemInDarkTheme()
    val user = currentUser
    if (user == null) {
        GestionBetonTheme(darkTheme = systemDark) {
            AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
        }
    } else {
        val uid = user.uid
        key(uid) {
            val viewModel: BetonViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        BetonViewModel(
                            repository = BetonRepository(db, app.applicationContext),
                            scannerService = BonScannerService(),
                            currentUserId = uid,
                        )
                    }
                }
            )
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val useDark = when (state.settings.themeMode) {
                "DARK" -> true
                "LIGHT" -> false
                else -> systemDark
            }
            GestionBetonTheme(darkTheme = useDark) {
                GestionBetonApp(
                    viewModel = viewModel,
                    userEmail = user.email.orEmpty(),
                    userDisplayName = user.displayName.orEmpty(),
                )
            }
        }
    }
}

@Composable
private fun GestionBetonApp(
    viewModel: BetonViewModel,
    userEmail: String,
    userDisplayName: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { lazy { CredentialManager.create(context) } }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(AppTab.DASHBOARD) }
    var editingBon by remember { mutableStateOf<BonEntity?>(null) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.scanMultiplePhotos(uris)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is UiEvent.OpenBonEditor -> editingBon = event.bon
            }
        }
    }

    if (currentTab != AppTab.DASHBOARD) {
        BackHandler { currentTab = AppTab.DASHBOARD }
    }

    val launchAiScanner: () -> Unit = {
        multiPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (currentTab == AppTab.BONS) {
                    FloatingActionButton(
                        onClick = { editingBon = BonEntity() },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_new_bon"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.action_new_bon))
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val label = stringResource(tab.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.route}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail {
                        Spacer(modifier = Modifier.weight(1f))
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            val label = stringResource(tab.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("rail_${tab.route}"),
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        AppTab.DASHBOARD -> DashboardScreen(
                            state = state,
                            onNewBon = { editingBon = BonEntity() },
                            onScanPhotos = launchAiScanner,
                            onDismissScanError = viewModel::dismissScanError,
                            onOpenBonsAlerts = {
                                viewModel.updateFilters { it.copy(status = BonStatusFilter.ECARTS) }
                                currentTab = AppTab.BONS
                            },
                            onOpenBonDetail = { bc -> editingBon = bc.bon },
                            onExportCsv = { viewModel.exportReport(context) },
                        )
                        AppTab.BONS -> BonsScreen(
                            state = state,
                            onUpdateFilters = viewModel::updateFilters,
                            onResetFilters = viewModel::resetFilters,
                            onNewBon = { editingBon = BonEntity() },
                            onScanPhotos = launchAiScanner,
                            onEditBon = { bc -> editingBon = bc.bon },
                            onDeleteBon = { bc -> viewModel.deleteBon(bc.bon) },
                        )
                        AppTab.PAYMENTS -> PaymentsScreen(
                            state = state,
                            onSavePaiement = viewModel::savePaiement,
                            onDeletePaiement = viewModel::deletePaiement,
                        )
                        AppTab.SETTINGS -> SettingsScreen(
                            state = state,
                            userEmail = userEmail,
                            userDisplayName = userDisplayName,
                            onSignOut = {
                                signOutUser(credentialManager = credentialManager.value, scope = scope)
                            },
                            onSaveSettings = viewModel::saveSettings,
                            onToggleTheme = viewModel::toggleThemeMode,
                            onSaveTarif = viewModel::saveTarif,
                            onDeleteTarif = viewModel::deleteTarif,
                            onExportCsv = { viewModel.exportReport(context) },
                            onClearAll = viewModel::clearAllRecords,
                        )
                    }
                }
            }
        }
    }

    editingBon?.let { bon ->
        BonFormSheet(
            initialBon = bon,
            tarifs = state.tarifs,
            settings = state.settings,
            availableFournisseurs = state.availableFournisseurs,
            onCopyPhoto = viewModel::copyPhotoForEditor,
            onScanPhoto = viewModel::scanExistingPhotoPath,
            onSave = viewModel::saveBon,
            onDelete = if (bon.id.isNotBlank()) viewModel::deleteBon else null,
            onDismiss = { editingBon = null },
        )
    }
}
