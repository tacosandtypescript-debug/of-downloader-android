package com.tacosandtypescript.ofdownloader.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import com.tacosandtypescript.ofdownloader.ui.screens.ImportScreen
import com.tacosandtypescript.ofdownloader.ui.screens.VaultLocked
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.People
import com.tacosandtypescript.ofdownloader.ui.screens.SubscriptionsScreen
import com.tacosandtypescript.ofdownloader.ui.screens.CreatorScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.gallery.SortOrder
import com.tacosandtypescript.ofdownloader.ui.screens.ConnectScreen
import com.tacosandtypescript.ofdownloader.ui.screens.CreatorGalleryScreen
import com.tacosandtypescript.ofdownloader.ui.screens.DownloadsScreen
import com.tacosandtypescript.ofdownloader.ui.screens.GalleryScreen
import com.tacosandtypescript.ofdownloader.ui.screens.HomeScreen
import com.tacosandtypescript.ofdownloader.ui.screens.LockScreen
import com.tacosandtypescript.ofdownloader.ui.screens.OnboardingScreen
import com.tacosandtypescript.ofdownloader.ui.screens.IntrusionAlertHost
import com.tacosandtypescript.ofdownloader.ui.screens.SecurityHistoryScreen
import com.tacosandtypescript.ofdownloader.ui.screens.SettingsScreen
import com.tacosandtypescript.ofdownloader.ui.screens.ViewerScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

object Routes {
    const val HOME = "home"
    const val SUBSCRIPTIONS = "subscriptions"
    const val SUBSCRIPTION_PROFILE = "subscription/{username}"
    const val DOWNLOADS = "downloads"
    const val GALLERY = "gallery"
    const val SETTINGS = "settings"
    const val CONNECT = "connect"
    const val SECURITY_HISTORY = "security_history"
    const val CREATOR = "creator/{username}"
    const val CREATOR_GALLERY = "gallery/{creatorId}"
    const val VIEWER = "viewer/{creatorId}/{kind}/{sort}/{fileId}"

    fun creator(username: String) = "creator/$username"
    fun creatorGallery(creatorId: Long) = "gallery/$creatorId"
    fun viewer(creatorId: Long, kind: String, sort: SortOrder, fileId: Long) =
        "viewer/$creatorId/$kind/${sort.name}/$fileId"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val iconOff: ImageVector)

private val TABS = listOf(
    Tab(Routes.HOME, "Inicio", Icons.Default.Home, Icons.Outlined.Home),
    Tab(Routes.SUBSCRIPTIONS, "Creadores", Icons.Default.People, Icons.Outlined.People),
    Tab(Routes.DOWNLOADS, "Descargas", Icons.Default.Download, Icons.Outlined.Download),
    Tab(Routes.GALLERY, "Galería", Icons.Default.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    Tab(Routes.SETTINGS, "Ajustes", Icons.Default.Settings, Icons.Outlined.Settings),
)

private val TAB_ROUTES = TABS.map { it.route }.toSet()

/** Barra inferior propia: indicador en forma de píldora que se anima, icono relleno/contorno y etiqueta resaltada. */
@Composable
private fun AppNavigationBar(route: String, onSelect: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TABS.forEach { tab ->
                val selected = route == tab.route
                val pill by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent,
                    tween(250), label = "pill",
                )
                val tint by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    tween(250), label = "tint",
                )
                val pillWidth by animateDpAsState(if (selected) 60.dp else 36.dp, spring(stiffness = Spring.StiffnessMediumLow), label = "pillW")
                val scale by animateFloatAsState(if (selected) 1.08f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "iconScale")
                val source = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.large)
                        .clickable(interactionSource = source, indication = null, role = Role.Tab) { onSelect(tab.route) }
                        .pressScale(source, 0.92f)
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.width(pillWidth).height(30.dp).clip(RoundedCornerShape(50)).background(pill),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (selected) tab.icon else tab.iconOff,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(22.dp).scale(scale),
                        )
                    }
                    Text(
                        tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = tint,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

/** Riel lateral para pantallas anchas: mismas pestañas, en columna, sin quitar altura al contenido. */
@Composable
private fun AppNavigationRail(route: String, onSelect: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 3.dp, modifier = Modifier.fillMaxHeight().width(92.dp)) {
        Column(
            // Solo insets verticales y de inicio: en horizontal la barra de navegación va a un lado y no debe estrechar el riel.
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TABS.forEach { tab ->
                val selected = route == tab.route
                val pill by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent,
                    tween(250), label = "railPill",
                )
                val tint by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    tween(250), label = "railTint",
                )
                val source = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .width(76.dp)
                        .clip(MaterialTheme.shapes.large)
                        .clickable(interactionSource = source, indication = null, role = Role.Tab) { onSelect(tab.route) }
                        .pressScale(source, 0.92f)
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.width(60.dp).height(34.dp).clip(RoundedCornerShape(50)).background(pill),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (selected) tab.icon else tab.iconOff,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Text(
                        tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = tint,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun AppRoot(container: AppContainer, activity: FragmentActivity) {
    val unlocked by container.access.appUnlocked.collectAsState()
    // El asistente de bienvenida solo aparece en una instalación nueva y se decide una vez al arrancar.
    var onboarding by remember {
        mutableStateOf(
            OnboardingPolicy.shouldShow(
                done = container.settings.onboardingDone,
                hasSession = container.session.hasSession(),
                hasAppPin = container.access.isSetUp(com.tacosandtypescript.ofdownloader.security.AccessScope.APP),
            ).also { show -> if (!show && container.settings.onboardingDone == null) container.settings.onboardingDone = true },
        )
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            container.access.checkIdle()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        container.access.touch()
                    }
                }
            },
    ) {
        if (onboarding) {
            OnboardingScreen(container, onFinished = { container.settings.onboardingDone = true; onboarding = false })
        } else {
            // Transición suave entre la pantalla de bloqueo y la app, sin salto visual.
            androidx.compose.animation.AnimatedContent(
                targetState = unlocked,
                transitionSpec = {
                    if (targetState) (fadeIn(tween(380, delayMillis = 90)) + scaleIn(tween(420, delayMillis = 90, easing = Motion.Emphasized), initialScale = 0.96f)) togetherWith fadeOut(tween(200))
                    else fadeIn(tween(260)) togetherWith fadeOut(tween(220))
                },
                label = "lock-to-app",
            ) { isUnlocked ->
                if (isUnlocked) {
                    MainNavigation(container, activity)
                    // Archivos recibidos por «Compartir»: solo con la app desbloqueada; hasta entonces quedan en espera.
                    val shared by container.pendingImport.collectAsState()
                    // Lo recibido por «Compartir» también exige el PIN de la bóveda (muestra nombres de álbumes).
                    shared?.let { uris ->
                        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            VaultLocked(container, onSettings = { container.pendingImport.value = null }, onCancel = { container.pendingImport.value = null }) {
                                ImportScreen(container, uris, onClose = { container.pendingImport.value = null })
                            }
                        }
                    }
                } else LockScreen(container, activity)
            }
        }
    }
}

@Composable
private fun MainNavigation(container: AppContainer, activity: FragmentActivity) {
    val navController = rememberNavController()
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val showBottomBar = TABS.any { it.route == route }
    // Zona de la bóveda: Galería, álbumes, visor y Descargas comparten el mismo PIN y el mismo estado de desbloqueo.
    val inGallery = route.startsWith("gallery") || route.startsWith("viewer") || route.startsWith(Routes.DOWNLOADS) ||
        route.startsWith(Routes.SUBSCRIPTIONS) || route.startsWith("subscription/") || route.startsWith("creator/")

    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        com.tacosandtypescript.ofdownloader.security.unlock.UnlockTrace.mark("main_first_frame")
    }

    // Calienta las consultas compartidas (álbumes, trabajos) una vez por desbloqueo, después del primer cuadro:
    // Inicio, Galería y Descargas encuentran ya los datos y no esperan a Room.
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        container.gallery.creatorsState().first { it != null }?.firstOrNull()?.let { container.gallery.creatorMediaState(it.creatorId).first { l -> l != null } }
        container.downloads.jobsState.first { it != null }
    }

    // La galería se vuelve a bloquear al salir de su sección.
    LaunchedEffect(route) {
        if (!inGallery && container.settings.galleryLockMinutes == 0) container.access.lockGallery()
    }

    // Aviso de intentos sospechosos: solo existe dentro de la app ya desbloqueada con el PIN correcto.
    IntrusionAlertHost(container, onDetails = { navController.navigate(Routes.SECURITY_HISTORY) })

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(activity, "android.permission.POST_NOTIFICATIONS") !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val wide = isWideLayout()
    val go: (String) -> Unit = { target ->
        navController.navigate(target) {
            popUpTo(Routes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    // En pantallas anchas el riel va a la izquierda y la barra inferior desaparece; el NavHost no cambia de posición
    // en el árbol, así que las pantallas no se reinician al girar el teléfono.
    Row(Modifier.fillMaxSize()) {
        if (wide && showBottomBar) AppNavigationRail(route = route, onSelect = go)
    Scaffold(
        modifier = Modifier.weight(1f),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar && !wide) AppNavigationBar(route = route, onSelect = go)
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding),
            enterTransition = {
                val from = initialState.destination.route
                val to = targetState.destination.route
                when {
                    // Entre pestañas: deslizamiento corto en la dirección de la barra + fundido.
                    from in TAB_ROUTES && to in TAB_ROUTES -> {
                        val dir = if (TABS.indexOfFirst { it.route == to } > TABS.indexOfFirst { it.route == from }) 1 else -1
                        fadeIn(tween(300, delayMillis = 70, easing = Motion.Emphasized)) + slideInHorizontally(tween(340, easing = Motion.Emphasized)) { dir * it / 10 }
                    }
                    // El visor se abre con un zoom suave desde la rejilla.
                    to?.startsWith("viewer") == true -> fadeIn(tween(260)) + scaleIn(tween(320, easing = Motion.Emphasized), initialScale = 0.92f)
                    else -> slideInHorizontally(tween(320, easing = Motion.Emphasized)) { it / 4 } + fadeIn(tween(300))
                }
            },
            exitTransition = {
                val from = initialState.destination.route
                val to = targetState.destination.route
                when {
                    from in TAB_ROUTES && to in TAB_ROUTES -> {
                        val dir = if (TABS.indexOfFirst { it.route == to } > TABS.indexOfFirst { it.route == from }) -1 else 1
                        fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { dir * it / 14 }
                    }
                    to?.startsWith("viewer") == true -> fadeOut(tween(200))
                    else -> slideOutHorizontally(tween(320, easing = Motion.Emphasized)) { -it / 6 } + fadeOut(tween(200))
                }
            },
            popEnterTransition = {
                if (initialState.destination.route?.startsWith("viewer") == true) fadeIn(tween(220))
                else slideInHorizontally(tween(320, easing = Motion.Emphasized)) { -it / 6 } + fadeIn(tween(300))
            },
            popExitTransition = {
                if (initialState.destination.route?.startsWith("viewer") == true) fadeOut(tween(200)) + scaleOut(tween(240), targetScale = 0.94f)
                else slideOutHorizontally(tween(320, easing = Motion.Emphasized)) { it / 4 } + fadeOut(tween(200))
            },
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    container = container,
                    onConnect = { navController.navigate(Routes.CONNECT) },
                    onDownloads = { navController.navigate(Routes.DOWNLOADS) },
                    onGallery = { navController.navigate(Routes.GALLERY) },
                    onSubscriptions = { navController.navigate(Routes.SUBSCRIPTIONS) },
                )
            }
            composable(Routes.SUBSCRIPTIONS) {
                // Creadores usa el mismo PIN de la bóveda que Galería y Descargas.
                VaultLocked(container, onSettings = {
                    navController.navigate(Routes.SETTINGS) { popUpTo(Routes.HOME) { saveState = true }; launchSingleTop = true; restoreState = true }
                }) {
                    SubscriptionsScreen(container,
                        onConnect = { navController.navigate(Routes.CONNECT) },
                        onOpenCreator = { navController.navigate("subscription/${android.net.Uri.encode(it)}") })
                }
            }
            composable(Routes.SUBSCRIPTION_PROFILE) { backStack ->
                VaultLocked(container, onSettings = { navController.popBackStack() }) {
                    CreatorScreen(container,
                        username = backStack.arguments?.getString("username").orEmpty(),
                        onBack = { navController.popBackStack() })
                }
            }
            composable(Routes.DOWNLOADS) {
                // Descargas usa exactamente el mismo PIN (y el mismo desbloqueo) que la Galería.
                VaultLocked(container, onSettings = {
                    navController.navigate(Routes.SETTINGS) { popUpTo(Routes.HOME) { saveState = true }; launchSingleTop = true; restoreState = true }
                }) {
                    DownloadsScreen(
                        container = container,
                        onOpenCreator = { username -> navController.navigate(Routes.creator(username)) },
                        onConnect = { navController.navigate(Routes.CONNECT) },
                    )
                }
            }
            composable(Routes.CREATOR) { backStack ->
                VaultLocked(container, onSettings = { navController.popBackStack() }) {
                    CreatorScreen(
                        container = container,
                        username = backStack.arguments?.getString("username").orEmpty(),
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(Routes.GALLERY) {
                GalleryScreen(
                    container = container,
                    onOpenCreator = { id -> navController.navigate(Routes.creatorGallery(id)) },
                    onSettings = {
                        navController.navigate(Routes.SETTINGS) {
                            popUpTo(Routes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            composable(Routes.CREATOR_GALLERY) { backStack ->
                CreatorGalleryScreen(
                    container = container,
                    creatorId = backStack.arguments?.getString("creatorId")?.toLongOrNull() ?: 0L,
                    onBack = { navController.popBackStack() },
                    onOpenViewer = { kind, sort, fileId ->
                        val creatorId = backStack.arguments?.getString("creatorId")?.toLongOrNull() ?: 0L
                        navController.navigate(Routes.viewer(creatorId, kind, sort, fileId))
                    },
                )
            }
            composable(Routes.VIEWER) { backStack ->
                val args = backStack.arguments
                ViewerScreen(
                    container = container,
                    creatorId = args?.getString("creatorId")?.toLongOrNull() ?: 0L,
                    kind = args?.getString("kind").orEmpty(),
                    sort = SortOrder.entries.firstOrNull { it.name == args?.getString("sort") } ?: SortOrder.NEWEST,
                    fileId = args?.getString("fileId")?.toLongOrNull() ?: 0L,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    container = container,
                    activity = activity,
                    onConnect = { navController.navigate(Routes.CONNECT) },
                    onSecurityHistory = { navController.navigate(Routes.SECURITY_HISTORY) },
                )
            }
            composable(Routes.SECURITY_HISTORY) {
                SecurityHistoryScreen(container = container, onBack = { navController.popBackStack() })
            }
            composable(Routes.CONNECT) {
                ConnectScreen(
                    container = container,
                    onDone = { navController.popBackStack() },
                )
            }
        }
    }
    }
}
