package com.iftalog.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.iftalog.ui.fuel.FuelDetailScreen
import com.iftalog.ui.fuel.FuelEditScreen
import com.iftalog.ui.fuel.FuelListScreen
import com.iftalog.ui.garage.GarageScreen
import com.iftalog.ui.home.HomeScreen
import com.iftalog.ui.quarter.QuarterScreen
import com.iftalog.ui.settings.SettingsScreen
import com.iftalog.ui.trip.TripDetailScreen
import com.iftalog.ui.trip.TripEditScreen
import com.iftalog.ui.trip.TripListScreen

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home),
    Tab("fuel", "Fuel", Icons.Filled.LocalGasStation),
    Tab("trips", "Trips", Icons.Filled.Route),
    Tab("quarter", "Quarter", Icons.Filled.Summarize),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IftaAppRoot(vm: LogbookViewModel) {
    val nav = rememberNavController()
    val snackbars = remember { SnackbarHostState() }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val showBar = route in tabs.map { it.route }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(vm) {
        vm.userMessages.collect { snackbars.showSnackbar(it) }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbars) },
        topBar = {
            if (showBar || route == "garage" || route == "settings") {
                TopAppBar(
                    title = {
                        Text(
                            when (route) {
                                "fuel" -> "Fuel"
                                "trips" -> "Trips"
                                "quarter" -> "Quarter"
                                "garage" -> "Trucks"
                                "settings" -> "Settings"
                                else -> "IFTA Log"
                            },
                        )
                    },
                    navigationIcon = {
                        if (route == "garage" || route == "settings") {
                            IconButton(onClick = { nav.popBackStack() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        if (route == "home") {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "More")
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Trucks") },
                                    onClick = { menu = false; nav.navigate("garage") },
                                )
                                DropdownMenuItem(
                                    text = { Text("Settings") },
                                    onClick = { menu = false; nav.navigate("settings") },
                                )
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") {
                HomeScreen(
                    vm = vm,
                    onLogFuel = { nav.navigate("fuel/new") },
                    onLogTrip = { nav.navigate("trip/new") },
                    onOpenStop = { nav.navigate("fuel/$it") },
                    onOpenQuarter = { nav.navigate("quarter") },
                )
            }
            composable("fuel") {
                FuelListScreen(vm, onOpen = { nav.navigate("fuel/$it") }, onCreate = { nav.navigate("fuel/new") })
            }
            composable("fuel/new") { FuelEditScreen(stopId = null, vm = vm, onBack = { nav.popBackStack() }) }
            composable(
                "fuel/{id}/edit",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                FuelEditScreen(entry.arguments?.getString("id"), vm) { nav.popBackStack() }
            }
            composable(
                "fuel/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                FuelDetailScreen(
                    stopId = id,
                    vm = vm,
                    onEdit = { nav.navigate("fuel/$id/edit") },
                    onBack = { nav.popBackStack() },
                    onLogTrip = { prefill ->
                        vm.tripPrefill = prefill
                        nav.navigate("trip/new")
                    },
                )
            }
            composable("trips") {
                TripListScreen(vm, onOpen = { nav.navigate("trip/$it") }, onCreate = { nav.navigate("trip/new") })
            }
            composable("trip/new") { TripEditScreen(tripId = null, vm = vm, onBack = { nav.popBackStack() }) }
            composable(
                "trip/{id}/edit",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                TripEditScreen(entry.arguments?.getString("id"), vm) { nav.popBackStack() }
            }
            composable(
                "trip/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                TripDetailScreen(id, vm, onEdit = { nav.navigate("trip/$id/edit") }, onBack = { nav.popBackStack() })
            }
            composable("quarter") { QuarterScreen(vm) }
            composable("garage") { GarageScreen(vm) }
            composable("settings") { SettingsScreen(vm) }
        }
    }
}
