package fr.vincent.monpoele

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import fr.vincent.monpoele.ui.HomeScreen
import fr.vincent.monpoele.ui.LoginScreen
import fr.vincent.monpoele.ui.PlanScreen
import fr.vincent.monpoele.ui.ProgramEditor
import fr.vincent.monpoele.ui.SettingsScreen
import fr.vincent.monpoele.ui.StoveTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model by viewModels<StoveViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { StoveTheme { Screen(model) } }
    }
}

private enum class Tab(val label: String, val icon: Int) {
    HOME("Poêle", R.drawable.ic_flame),
    PLAN("Programmes", R.drawable.ic_calendar),
    SETTINGS("Réglages", R.drawable.ic_settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Screen(model: StoveViewModel) {
    val ui by model.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var pulled by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val lifecycle = LocalLifecycleOwner.current
    val loggedIn = ui.email != null

    LaunchedEffect(loggedIn) {
        if (loggedIn) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) delay(if (model.refresh()) 15_000 else 60_000)
        }
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(loggedIn) {
        if (loggedIn && Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(ui.message) {
        ui.message?.let {
            snackbar.showSnackbar(it, duration = SnackbarDuration.Long)
            model.messageShown()
        }
    }
    BackHandler(model.editing != null || tab != Tab.HOME) { if (model.editing != null) model.editing = null else tab = Tab.HOME }

    val program = model.editing
    Scaffold(
        topBar = {
            if (loggedIn) TopAppBar(
                title = {
                    Text(
                        when {
                            program != null -> if (ui.plan.programs.any { it.id == program.id }) "Modifier le programme" else "Nouveau programme"
                            tab == Tab.HOME -> ui.stove?.name ?: "Mon poêle"
                            else -> tab.label
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = { if (program != null) IconButton({ model.editing = null }) { Icon(painterResource(R.drawable.ic_back), "Retour") } },
                actions = {
                    if (program == null && tab != Tab.SETTINGS) {
                        if (ui.refreshing || ui.sending) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                        else IconButton({ model.refreshNow() }) { Icon(painterResource(R.drawable.ic_refresh), "Actualiser") }
                    }
                },
            )
        },
        bottomBar = {
            if (loggedIn && program == null) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                for (item in Tab.entries) NavigationBarItem(tab == item, { tab = item }, { Icon(painterResource(item.icon), null) }, label = { Text(item.label) })
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(), Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 600.dp)) {
                if (loggedIn && program != null) ProgramEditor(
                    program, ui, { model.editing = it },
                    onSave = {
                        model.save(program.copy(name = program.name.trim().ifEmpty { "Programme" }))
                        model.editing = null
                    },
                    onDelete = ui.plan.programs.find { it.id == program.id }?.let { saved -> { model.delete(saved); model.editing = null } },
                ) else key(tab) {
                    val page = @Composable {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                            when {
                                !loggedIn -> LoginScreen(ui, model)
                                tab == Tab.PLAN -> PlanScreen(ui, model) { model.editing = it }
                                tab == Tab.SETTINGS -> SettingsScreen(ui, model)
                                else -> HomeScreen(ui, model)
                            }
                        }
                    }
                    if (!loggedIn || tab == Tab.SETTINGS) page()
                    else PullToRefreshBox(pulled, { scope.launch { pulled = true; model.refresh(); pulled = false } }) { page() }
                }
            }
        }
    }
}
