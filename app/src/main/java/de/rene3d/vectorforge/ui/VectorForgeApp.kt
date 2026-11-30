package de.rene3d.vectorforge.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import de.rene3d.vectorforge.data.ThemeMode
import de.rene3d.vectorforge.ui.screens.EditorScreen
import de.rene3d.vectorforge.ui.screens.HomeScreen
import de.rene3d.vectorforge.ui.screens.ProjectsScreen
import de.rene3d.vectorforge.ui.screens.SettingsScreen

private data class NavItem(val route: String, val label: String)

@Composable
fun VectorForgeApp(themeMode: ThemeMode, onThemeChange: (ThemeMode) -> Unit) {
    val navController = rememberNavController()
    val items = listOf(
        NavItem("home", "Start"),
        NavItem("projects", "Projekte"),
        NavItem("settings", "Einstellungen")
    )
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                items.forEach { item ->
                    val icon = when (item.route) {
                        "home" -> Icons.Default.Home
                        "projects" -> Icons.Default.Folder
                        else -> Icons.Default.Settings
                    }
                    NavigationBarItem(
                        selected = currentRoute == item.route,
                        onClick = {
                            navController.navigate(item.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(icon, contentDescription = item.label) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(navController = navController, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") {
                HomeScreen(
                    onOpenEditor = { navController.navigate("editor") },
                    onOpenProjects = { navController.navigate("projects") }
                )
            }
            composable("editor?projectId={projectId}", arguments = listOf(navArgument("projectId") { type = NavType.StringType; nullable = true; defaultValue = null })) { entry -> EditorScreen(projectId = entry.arguments?.getString("projectId")) }
            composable("projects") { ProjectsScreen(onOpenProject = { id -> navController.navigate("editor?projectId=$id") }) }
            composable("settings") { SettingsScreen(themeMode, onThemeChange) }
        }
    }
}
