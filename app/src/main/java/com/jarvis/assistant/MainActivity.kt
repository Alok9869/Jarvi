package com.jarvis.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import com.jarvis.assistant.data.prefs.SettingsRepository
import com.jarvis.assistant.engine.Section
import com.jarvis.assistant.ui.assistant.AssistantScreen
import com.jarvis.assistant.ui.assistant.AssistantViewModel
import com.jarvis.assistant.ui.dashboard.DashboardScreen
import com.jarvis.assistant.ui.finance.FinanceScreen
import com.jarvis.assistant.ui.adventure.AdventureScreen
import com.jarvis.assistant.ui.adventure.TripDetailScreen
import com.jarvis.assistant.ui.automations.AutomationsScreen
import com.jarvis.assistant.ui.developer.DeveloperScreen
import com.jarvis.assistant.ui.knowledge.KnowledgeScreen
import com.jarvis.assistant.ui.lifestyle.LifestyleScreen
import com.jarvis.assistant.ui.more.MoreScreen
import com.jarvis.assistant.ui.knowledge.NoteEditorScreen
import com.jarvis.assistant.ui.knowledge.NotesViewModel
import com.jarvis.assistant.ui.schedule.ScheduleScreen
import com.jarvis.assistant.ui.settings.MemoryScreen
import com.jarvis.assistant.ui.settings.SettingsScreen
import com.jarvis.assistant.ui.settings.SettingsViewModel
import com.jarvis.assistant.ui.theme.JarvisTheme
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.voice.SoundSynth
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("assistant", "JARVIS", Icons.Filled.AutoAwesome),
    Tab("center", "Center", Icons.Filled.Dashboard),
    Tab("schedule", "Schedule", Icons.Filled.CalendarMonth),
    Tab("finance", "Finance", Icons.Filled.AccountBalanceWallet),
    Tab("more", "More", Icons.Filled.Apps),
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settingsRepo: SettingsRepository

    private val routeRequest = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
        )
        routeRequest.value = intent?.getStringExtra(EXTRA_ROUTE)
        if (savedInstanceState == null) {
            lifecycleScope.launch { if (settingsRepo.current().startupSound) SoundSynth.playStartup() }
        }
        setContent {
            val assistant: AssistantViewModel = hiltViewModel()
            val settings by assistant.settings.collectAsStateWithLifecycle()
            LaunchedEffect(settings.immersive) { applyImmersive(settings.immersive) }
            JarvisTheme(settings.accent) {
                JarvisRoot(assistant, routeRequest)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_ROUTE)?.let { routeRequest.value = it }
    }

    private fun applyImmersive(on: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else controller.show(WindowInsetsCompat.Type.systemBars())
    }

    companion object {
        const val EXTRA_ROUTE = "route"
    }
}

@Composable
private fun JarvisRoot(assistant: AssistantViewModel, routeRequest: MutableStateFlow<String?>) {
    val c = LocalJarvisColors.current
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    val requested by routeRequest.collectAsStateWithLifecycle()
    val voices by assistant.tts.voices.collectAsStateWithLifecycle()

    LaunchedEffect(requested) {
        requested?.let { r ->
            when {
                tabs.any { it.route == r } -> nav.switchTab(r)
                r in moreRoutes -> { nav.switchTab("more"); nav.navigate(r) }
            }
            routeRequest.value = null
        }
    }
    LaunchedEffect(Unit) {
        assistant.navigation.collect { section ->
            when (section) {
                Section.COMMAND_CENTER -> nav.switchTab("center")
                Section.SCHEDULE -> nav.switchTab("schedule")
                Section.FINANCE -> nav.switchTab("finance")
                Section.ASSISTANT -> nav.switchTab("assistant")
                Section.KNOWLEDGE -> nav.navigate("knowledge")
                Section.SETTINGS -> nav.navigate("settings")
                Section.MEMORY -> nav.navigate("memory")
                Section.DEVELOPER -> nav.navigate("developer")
                Section.LIFESTYLE -> nav.navigate("lifestyle")
                Section.ADVENTURE -> nav.navigate("adventure")
                Section.AUTOMATIONS -> nav.navigate("automations")
            }
        }
    }

    Scaffold(
        containerColor = Color.Black,
        bottomBar = {
            if (tabs.any { it.route == current }) {
                NavigationBar(containerColor = Color(0xFF03070D), tonalElevation = androidx.compose.ui.unit.Dp(0f)) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = current == t.route,
                            onClick = { nav.switchTab(t.route) },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = c.primary, selectedTextColor = c.primary,
                                indicatorColor = c.primary.copy(alpha = 0.16f),
                                unselectedIconColor = c.textSecondary, unselectedTextColor = c.textSecondary,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize()
                .background(Brush.radialGradient(listOf(c.primary.copy(alpha = 0.06f), Color.Black), radius = 1400f))
                .padding(padding),
        ) {
            NavHost(
                nav, startDestination = "assistant",
                enterTransition = { fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.97f) },
                exitTransition = { fadeOut(tween(180)) },
            ) {
                composable("assistant") { AssistantScreen(assistant, onOpenSettings = { nav.navigate("settings") }) }
                composable("center") {
                    DashboardScreen(
                        hiltViewModel(), assistant,
                        onOpenAssistant = { nav.switchTab("assistant") },
                        onOpenSchedule = { nav.switchTab("schedule") },
                        onOpenFinance = { nav.switchTab("finance") },
                        onOpenNotes = { nav.navigate("knowledge") },
                        onOpenSettings = { nav.navigate("settings") },
                        onOpenLifestyle = { nav.navigate("lifestyle") },
                        onOpenDeveloper = { nav.navigate("developer") },
                    )
                }
                composable("more") { MoreScreen(onOpen = { nav.navigate(it) }) }
                composable("developer") { DeveloperScreen(hiltViewModel(), onBack = { nav.popBackStack() }) }
                composable("lifestyle") { LifestyleScreen(hiltViewModel(), onBack = { nav.popBackStack() }) }
                composable("adventure") { AdventureScreen(hiltViewModel(), onOpenTrip = { nav.navigate("trip/$it") }, onBack = { nav.popBackStack() }) }
                composable("trip/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    TripDetailScreen(hiltViewModel(), entry.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
                }
                composable("automations") { AutomationsScreen(hiltViewModel(), onBack = { nav.popBackStack() }) }
                composable("schedule") { ScheduleScreen(hiltViewModel()) }
                composable("finance") { FinanceScreen(hiltViewModel()) }
                composable("knowledge") {
                    val vm: NotesViewModel = hiltViewModel()
                    KnowledgeScreen(vm, onOpenNote = { nav.navigate("note/$it") }, onOpenMemory = { nav.navigate("memory") })
                }
                composable("note/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    val vm: NotesViewModel = hiltViewModel()
                    val id = entry.arguments?.getLong("id") ?: 0L
                    NoteEditorScreen(vm, id, onBack = { nav.popBackStack() }, onOpenNote = { other -> nav.navigate("note/$other") })
                }
                composable("settings") {
                    val vm: SettingsViewModel = hiltViewModel()
                    SettingsScreen(
                        vm, voices,
                        onTestVoice = {
                            val s = assistant.settings.value
                            assistant.tts.speak("Good day. All systems are running on this device.", s.speechLanguage, s.speechRate, s.speechPitch, s.voiceName)
                        },
                        onBack = { nav.popBackStack() },
                        onOpenMemory = { nav.navigate("memory") },
                        onOpenAi = { nav.navigate("ai") },
                    )
                }
                composable("ai") { com.jarvis.assistant.ui.ai.AiScreen(hiltViewModel(), onBack = { nav.popBackStack() }) }
                composable("memory") { MemoryScreen(hiltViewModel(), onBack = { nav.popBackStack() }) }
            }
        }
    }
}

private val moreRoutes = setOf("developer", "knowledge", "lifestyle", "adventure", "automations", "memory", "settings")

private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
