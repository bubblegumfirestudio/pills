package com.daydose.app

import android.os.Bundle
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
import com.daydose.app.ui.theme.DaydoseTheme
import com.daydose.app.ui.theme.Day
import com.daydose.app.ui.today.TodayScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container.ads.gatherConsent(this)
        setContent {
            DaydoseTheme { AppRoot() }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val Tabs = listOf(
    Tab("today", "Today", Icons.Rounded.Home),
    Tab("meds", "Meds", Icons.Rounded.Medication),
    Tab("health", "Health", Icons.Rounded.Favorite),
    Tab("history", "History", Icons.Rounded.CalendarMonth),
)

private val AdRoutes = setOf("meds", "health", "history")

@Composable
private fun AppRoot() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showTabs = Tabs.any { it.route == route }

    Column(Modifier.fillMaxSize().background(Day.colors.background)) {
        Box(Modifier.weight(1f).statusBarsPadding()) {
            NavHost(nav, startDestination = "today") {
                composable("today") { TodayScreen(onAddMed = { nav.navigate("edit/0") }, onOpenSettings = { nav.navigate("settings") }) }
                composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
                composable("meds") { MedsScreen(onEdit = { nav.navigate("edit/$it") }) }
                composable("health") { HealthScreen() }
                composable("history") { HistoryScreen() }
                composable("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    EditMedScreen(medId = e.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
                }
            }
        }
        if (route in AdRoutes) {
            // Banners only on non-urgent screens. Never on Today, the alarm, or while editing.
            AdBanner()
        }
        if (showTabs) {
            BottomTabs(route) { tab ->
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
private fun BottomTabs(current: String?, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Day.colors.card).navigationBarsPadding()) {
        HorizontalDivider(color = Day.colors.line)
        Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
            Tabs.forEach { tab ->
                val selected = tab.route == current
                val color = if (selected) Day.colors.ink else Day.colors.muted
                Column(
                    Modifier
                        .weight(1f)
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
                        Icon(tab.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                    }
                    Text(tab.label, style = MaterialTheme.typography.labelSmall, color = color)
                }
            }
        }
    }
}
