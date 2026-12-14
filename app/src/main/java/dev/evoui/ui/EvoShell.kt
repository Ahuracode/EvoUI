package dev.evoui.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Water
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Water
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.evoui.evolution.genome.IconStyle
import dev.evoui.evolution.genome.NavigationStyle
import dev.evoui.evolution.genome.Transition
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.evolution.registry.DestinationId
import dev.evoui.ui.screens.EvolutionScreen
import dev.evoui.ui.screens.FocusScreen
import dev.evoui.ui.screens.HistoryScreen
import dev.evoui.ui.screens.HomeScreen
import dev.evoui.ui.screens.InspectorScreen
import dev.evoui.ui.screens.LabScreen
import dev.evoui.ui.screens.NotesScreen
import dev.evoui.ui.screens.PondScreen
import dev.evoui.ui.screens.SettingsScreen
import dev.evoui.ui.screens.TasksScreen
import dev.evoui.ui.theme.EvoTheme
import dev.evoui.ui.theme.LocalEvoSpacing
import kotlinx.coroutines.launch

@Composable
fun EvoApp(viewModel: EvoViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val phenotype by viewModel.phenotype.collectAsStateWithLifecycle()

    EvoTheme(phenotype) {
        val snackbarHostState = remember { SnackbarHostState() }
        androidx.compose.runtime.LaunchedEffect(state.message) {
            val message = state.message
            if (message != null) {
                snackbarHostState.showSnackbar(message)
                viewModel.consumeMessage()
            }
        }
        EvoShell(phenotype = phenotype, viewModel = viewModel, snackbarHostState = snackbarHostState)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EvoShell(
    phenotype: UiPhenotype,
    viewModel: EvoViewModel,
    snackbarHostState: SnackbarHostState,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: DestinationId.HOME.route
    val currentDestination = DestinationId.entries.firstOrNull { it.route == currentRoute } ?: DestinationId.HOME
    val items = phenotype.navigation.items
    val state by viewModel.state.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val onSelect: (DestinationId) -> Unit = { destination ->
        viewModel.onDestinationOpened(destination.name)
        navController.navigate(destination.route) {
            launchSingleTop = true
            popUpTo(DestinationId.HOME.route) { saveState = true }
            restoreState = true
        }
        scope.launch { drawerState.close() }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp
        val style = phenotype.navigation.style
        val useDrawer = style == NavigationStyle.DRAWER
        val useTabs = style == NavigationStyle.SCROLLABLE_TABS
        // On wide windows a bottom bar becomes a rail: the navigation *content* still
        // comes from the genome, only the placement adapts to the available space.
        val useRail = style == NavigationStyle.NAVIGATION_RAIL || (wide && (style == NavigationStyle.BOTTOM_BAR))

        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = useDrawer,
            drawerContent = {
                ModalDrawerSheet {
                    Text(
                        "EvoUI",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(LocalEvoSpacing.current.m),
                    )
                    items.forEach { item ->
                        NavigationDrawerItem(
                            selected = item.destination == currentDestination,
                            onClick = { onSelect(item.destination) },
                            icon = { Icon(iconFor(item.destination, phenotype.navigation.iconStyle), contentDescription = item.label) },
                            label = { Text(item.label) },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
            },
        ) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(currentDestination.label, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "نسل ${state.generation} · ${phenotype.typography.family.label} · ${if (phenotype.palette.dark) "تیره" else "روشن"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        navigationIcon = {
                            if (useDrawer) {
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    Icon(Icons.Filled.Menu, contentDescription = "باز کردن ناوبری")
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                },
                bottomBar = {
                    if (!useRail && !useTabs) {
                        NavigationBar {
                            items.forEach { item ->
                                NavigationBarItem(
                                    selected = item.destination == currentDestination,
                                    onClick = { onSelect(item.destination) },
                                    icon = { Icon(iconFor(item.destination, phenotype.navigation.iconStyle), contentDescription = item.label) },
                                    label = { if (phenotype.navigation.showLabels) Text(item.label) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                Row(Modifier.padding(padding).fillMaxSize()) {
                    if (useRail) {
                        NavigationRail {
                            items.forEach { item ->
                                NavigationRailItem(
                                    selected = item.destination == currentDestination,
                                    onClick = { onSelect(item.destination) },
                                    icon = { Icon(iconFor(item.destination, phenotype.navigation.iconStyle), contentDescription = item.label) },
                                    label = { if (phenotype.navigation.showLabels) Text(item.label) },
                                )
                            }
                        }
                        VerticalDivider()
                    }
                    Column(Modifier.weight(1f).fillMaxSize()) {
                        if (useTabs) {
                            ScrollableTabRow(selectedTabIndex = items.indexOfFirst { it.destination == currentDestination }.coerceAtLeast(0), edgePadding = 0.dp) {
                                items.forEach { item ->
                                    Tab(
                                        selected = item.destination == currentDestination,
                                        onClick = { onSelect(item.destination) },
                                        text = { Text(item.label) },
                                    )
                                }
                            }
                        }
                        EvoNavHost(navController, viewModel, phenotype)
                    }
                }
            }
        }
    }
}

@Composable
private fun EvoNavHost(
    navController: NavHostController,
    viewModel: EvoViewModel,
    phenotype: UiPhenotype,
) {
    val motion = phenotype.motion
    val enter = if (!motion.enabled) {
        EnterTransition.None
    } else {
        when (motion.transition) {
            Transition.NONE -> EnterTransition.None
            Transition.SLIDE, Transition.SHARED_AXIS -> slideInHorizontally(tween(motion.pageTransitionMillis)) { it / 6 } + fadeIn(tween(motion.pageTransitionMillis))
            Transition.FADE -> fadeIn(tween(motion.pageTransitionMillis))
        }
    }
    val exit = if (!motion.enabled) {
        ExitTransition.None
    } else {
        when (motion.transition) {
            Transition.NONE -> ExitTransition.None
            Transition.SLIDE, Transition.SHARED_AXIS -> slideOutHorizontally(tween(motion.pageTransitionMillis)) { -it / 6 } + fadeOut(tween(motion.pageTransitionMillis))
            Transition.FADE -> fadeOut(tween(motion.pageTransitionMillis))
        }
    }

    NavHost(
        navController = navController,
        startDestination = DestinationId.HOME.route,
        enterTransition = { enter },
        exitTransition = { exit },
    ) {
        composable(DestinationId.HOME.route) { HomeScreen(viewModel, phenotype) { destination -> navController.navigate(destination.route) } }
        composable(DestinationId.POND.route) { PondScreen(viewModel, phenotype) }
        composable(DestinationId.NOTES.route) { NotesScreen(viewModel, phenotype) }
        composable(DestinationId.TASKS.route) { TasksScreen(viewModel, phenotype) }
        composable(DestinationId.FOCUS.route) { FocusScreen(viewModel, phenotype) }
        composable(DestinationId.LAB.route) { LabScreen(viewModel, phenotype) }
        composable(DestinationId.HISTORY.route) { HistoryScreen(viewModel, phenotype) }
        composable(DestinationId.INSPECTOR.route) { InspectorScreen(viewModel, phenotype) }
        composable(DestinationId.SETTINGS.route) { SettingsScreen(viewModel, phenotype) }
    }
}

/** Maps a destination to an icon in the style the genome selected. */
private fun iconFor(destination: DestinationId, style: IconStyle): ImageVector = when (style) {
    IconStyle.FILLED -> when (destination) {
        DestinationId.HOME -> Icons.Filled.Home
        DestinationId.POND -> Icons.Filled.Water
        DestinationId.NOTES -> Icons.Filled.Description
        DestinationId.TASKS -> Icons.Filled.CheckCircle
        DestinationId.FOCUS -> Icons.Filled.Timer
        DestinationId.LAB -> Icons.Filled.Science
        DestinationId.HISTORY -> Icons.Filled.History
        DestinationId.INSPECTOR -> Icons.Filled.Insights
        DestinationId.SETTINGS -> Icons.Filled.Settings
    }
    else -> when (destination) {
        DestinationId.HOME -> Icons.Outlined.Home
        DestinationId.POND -> Icons.Outlined.Water
        DestinationId.NOTES -> Icons.Outlined.Description
        DestinationId.TASKS -> Icons.Outlined.CheckCircle
        DestinationId.FOCUS -> Icons.Outlined.Timer
        DestinationId.LAB -> Icons.Outlined.Science
        DestinationId.HISTORY -> Icons.Outlined.History
        DestinationId.INSPECTOR -> Icons.Outlined.Insights
        DestinationId.SETTINGS -> Icons.Outlined.Settings
    }
}
