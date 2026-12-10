package com.daydose.app

import android.app.Activity
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.daydose.app.ui.components.LocalWalkthrough
import com.daydose.app.ui.components.WalkthroughController
import com.daydose.app.ui.components.WalkthroughHost
import com.daydose.app.ui.components.walkTarget
import android.os.Bundle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.daydose.app.data.ContactKind
import com.daydose.app.ui.care.CareScreen
import com.daydose.app.ui.care.EditAppointmentScreen
import com.daydose.app.ui.care.EditContactScreen
import com.daydose.app.ui.splash.StudioSplash
import com.daydose.app.util.DeepLink
import java.time.LocalDate
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.daydose.app.ads.AdBanner
import com.daydose.app.ui.health.HealthScreen
import com.daydose.app.ui.settings.SettingsScreen
import com.daydose.app.ui.history.HistoryScreen
import com.daydose.app.ui.meds.EditMedScreen
import com.daydose.app.ui.meds.MedsScreen
import com.daydose.app.ui.scan.ScanScreen
import com.daydose.app.ui.theme.DaydoseTheme
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.today.TodayScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container.ads.gatherConsent(this)
        DeepLink.handle(intent)
        // The studio logo shows only when the app is opened from its home screen icon, not when a
        // reminder or another link opens it, and not when the screen is rebuilt after a rotation.
        val fromLauncher = savedInstanceState == null && intent?.action == Intent.ACTION_MAIN &&
            intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true && DeepLink.pending.value == null
        setContent {
            val settings by container.settings.state.collectAsState()
            val walkthrough = remember { WalkthroughController() }
            DaydoseTheme(easyMode = settings.easyMode) {
                CompositionLocalProvider(LocalWalkthrough provides walkthrough) {
                    Box(Modifier.fillMaxSize()) {
                        AppRoot(settings.onboardingDone, settings.easyMode)
                        WalkthroughHost(walkthrough)
                        StudioSplash(show = fromLauncher)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.fullScreenAds.onAppForeground()
    }

    override fun onResume() {
        super.onResume()
        // Back from sharing a report: this is where its full-screen ad may show.
        container.fullScreenAds.onAppResumed(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        DeepLink.handle(intent)
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val Tabs = listOf(
    Tab("today", "Today", Icons.Rounded.Home),
    Tab("meds", "Meds", Icons.Rounded.Medication),
    Tab("health", "Health", Icons.Rounded.Favorite),
    Tab("history", "History", Icons.Rounded.CalendarMonth),
    Tab("care", "Doctors", Icons.Rounded.MedicalServices),
)

// Health holds blood pressure entry, so it stays ad-free like Today, the alarm and the report.
private val AdRoutes = setOf("meds", "history", "care")

// Arriving on one of these in normal use is a natural break, where an alarm-earned full-screen ad may show.
private val BreakRoutes = AdRoutes

@Composable
private fun AppRoot(onboardingDone: Boolean, easyMode: Boolean) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    // Easy mode drops the History tab so there are fewer choices on screen.
    val tabs = if (easyMode) Tabs.filter { it.route != "history" } else Tabs
    val showTabs = tabs.any { it.route == route }
    LaunchedEffect(Unit) {
        // First launch: show the tour on top of Today, so finishing it lands on Today.
        if (!onboardingDone) nav.navigate("welcome")
    }

    val activity = LocalContext.current as? Activity
    val walkthrough = LocalWalkthrough.current
    var lastRoute by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(route) {
        val from = lastRoute
        lastRoute = route
        if (activity != null && from != null && from != route && route in BreakRoutes && walkthrough?.isShowing != true) {
            activity.container.fullScreenAds.onNaturalBreak(activity)
        }
    }

    val link by DeepLink.pending.collectAsState()
    LaunchedEffect(link, route) {
        val target = link ?: return@LaunchedEffect
        if (route == null || route == "welcome") return@LaunchedEffect
        DeepLink.pending.value = null
        when (target) {
            DeepLink.CARE -> nav.navigate("care") { launchSingleTop = true }
            DeepLink.BP_TIMER -> nav.navigate("health") {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Day.colors.background)) {
        Box(Modifier.weight(1f).statusBarsPadding()) {
            NavHost(nav, startDestination = "today") {
                composable("welcome") { com.daydose.app.ui.onboarding.OnboardingScreen(onFinish = { nav.popBackStack() }) }
                composable("tour") { com.daydose.app.ui.onboarding.OnboardingScreen(onFinish = { nav.popBackStack() }) }
                composable("help") { com.daydose.app.ui.welcome.WelcomeScreen(onFinish = { nav.popBackStack() }) }
                composable("today") {
                    TodayScreen(
                        onAddMed = { nav.navigate("scan") },
                        onOpenSettings = { nav.navigate("settings") },
                        onAddAppointment = { day -> nav.navigate("appointment/0/$day") },
                        onOpenAppointment = { id -> nav.navigate("appointment/$id/0") },
                        onOpenCare = { nav.navigate("care") },
                        onOpenTour = { nav.navigate("tour") },
                    )
                }
                composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }, onOpenTour = { nav.navigate("tour") }, onOpenHelp = { nav.navigate("help") }, onOpenAbout = { nav.navigate("about") }) }
                composable("about") { com.daydose.app.ui.about.AboutScreen(onBack = { nav.popBackStack() }) }
                composable("meds") {
                    MedsScreen(onEdit = { nav.navigate("edit/$it") }, onScan = { nav.navigate("scan") }, onOpenCare = { nav.navigate("care") })
                }
                composable("scan") {
                    ScanScreen(
                        onDone = { nav.popBackStack() },
                        onTypeIn = { nav.navigate("edit/0") { popUpTo("scan") { inclusive = true } } },
                        onFindReference = { id, refill -> nav.navigate("reference/$id/$refill") },
                    )
                }
                composable("care") {
                    CareScreen(
                        onBack = null,
                        onEditAppointment = { id -> nav.navigate("appointment/$id/${LocalDate.now().toEpochDay()}") },
                        onEditContact = { id, kind -> nav.navigate("contact/$id/${kind.name}") },
                    )
                }
                composable(
                    "appointment/{id}/{day}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType }, navArgument("day") { type = NavType.LongType }),
                ) { e ->
                    val day = e.arguments?.getLong("day")?.takeIf { it > 0 } ?: LocalDate.now().toEpochDay()
                    EditAppointmentScreen(appointmentId = e.arguments?.getLong("id") ?: 0L, initialDay = day, onDone = { nav.popBackStack() })
                }
                composable(
                    "contact/{id}/{kind}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType }, navArgument("kind") { type = NavType.StringType }),
                ) { e ->
                    val kind = runCatching { ContactKind.valueOf(e.arguments?.getString("kind") ?: "") }.getOrDefault(ContactKind.DOCTOR)
                    EditContactScreen(contactId = e.arguments?.getLong("id") ?: 0L, kind = kind, onDone = { nav.popBackStack() })
                }
                composable("health") { HealthScreen(onOpenReport = { nav.navigate("report") }) }
                composable("history") { HistoryScreen(onOpenReport = { nav.navigate("report") }) }
                composable("report") { com.daydose.app.ui.report.ReportScreen(onBack = { nav.popBackStack() }) }
                composable("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    EditMedScreen(
                        medId = e.arguments?.getLong("id") ?: 0L,
                        onDone = { nav.popBackStack() },
                        onFindReference = { id, refill -> nav.navigate("reference/$id/$refill") },
                    )
                }
                composable(
                    "reference/{id}/{refill}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType }, navArgument("refill") { type = NavType.BoolType }),
                ) { e ->
                    com.daydose.app.ui.scan.ReferencePhotoScreen(
                        medId = e.arguments?.getLong("id") ?: 0L,
                        refill = e.arguments?.getBoolean("refill") ?: false,
                        onDone = { nav.popBackStack() },
                    )
                }
            }
        }
        if (route in AdRoutes) {
            // Banners only on non-urgent screens. Never on Today, the alarm, or while editing.
            AdBanner()
        }
        if (showTabs) {
            BottomTabs(tabs, route) { tab ->
                nav.navigate(tab.route) {
                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }
}

@Composable
private fun BottomTabs(tabs: List<Tab>, current: String?, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Day.colors.card).navigationBarsPadding()) {
        HorizontalDivider(color = Day.colors.line)
        Row(Modifier.fillMaxWidth().heightIn(min = if (Day.easy) 84.dp else 72.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { tab ->
                val selected = tab.route == current
                val color = if (selected) Day.colors.ink else Day.colors.muted
                Column(
                    Modifier
                        .weight(1f)
                        .walkTarget("tab_${tab.route}")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                        ) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        Modifier
                            .width(56.dp)
                            .height(30.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(if (selected) Day.colors.accentSoft else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(tab.icon, contentDescription = null, tint = color, modifier = Modifier.size(if (Day.easy) 26.dp else 22.dp))
                    }
                    Text(
                        tab.label, style = if (Day.easy) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelSmall, color = color,
                        maxLines = 1, softWrap = false,
                    )
                }
            }
        }
    }
}
