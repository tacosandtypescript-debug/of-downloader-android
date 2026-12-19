package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
import com.tacosandtypescript.ofdownloader.ui.appear
import com.tacosandtypescript.ofdownloader.ui.HeaderStyle
import com.tacosandtypescript.ofdownloader.ui.HeroHeader
import android.graphics.Bitmap
import com.tacosandtypescript.ofdownloader.ui.AppAlertDialog
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import com.tacosandtypescript.ofdownloader.share.ShareHelper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import com.tacosandtypescript.ofdownloader.ui.isWideLayout
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PhotoLibrary
import com.tacosandtypescript.ofdownloader.gallery.GalleryRepository
import com.tacosandtypescript.ofdownloader.ui.EmptyStateView
import com.tacosandtypescript.ofdownloader.ui.PremiumCard
import com.tacosandtypescript.ofdownloader.ui.ScreenHeader
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.data.CreatorSummary
import com.tacosandtypescript.ofdownloader.data.MediaFileEntity
import com.tacosandtypescript.ofdownloader.gallery.GallerySort
import com.tacosandtypescript.ofdownloader.gallery.SortKeys
import com.tacosandtypescript.ofdownloader.gallery.SortOrder
import com.tacosandtypescript.ofdownloader.security.AccessCheck
import com.tacosandtypescript.ofdownloader.security.AccessManager
import com.tacosandtypescript.ofdownloader.security.AccessScope
import com.tacosandtypescript.ofdownloader.ui.BiometricAuth
import com.tacosandtypescript.ofdownloader.ui.EmptyState
import com.tacosandtypescript.ofdownloader.ui.formatDate
import com.tacosandtypescript.ofdownloader.ui.formatDuration
import com.tacosandtypescript.ofdownloader.ui.SectionTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** Entrada a la galería: pide el PIN de la bóveda antes de mostrar nada. */
@Composable
fun GalleryScreen(container: AppContainer, onOpenCreator: (Long) -> Unit, onSettings: () -> Unit = {}) {
    VaultLocked(container, onSettings) { relock ->
        GalleryCreators(container = container, onLock = relock, onOpenCreator = onOpenCreator)
    }
}

@Composable
private fun GalleryCreators(
    container: AppContainer,
    onLock: () -> Unit,
    onOpenCreator: (Long) -> Unit,
) {
    val creatorsLoaded by container.gallery.creatorsState().collectAsState()
    val creators = creatorsLoaded ?: emptyList()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(SortOrder.NEWEST) }
    val creatorsGrid = rememberLazyGridState()
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selecting by remember { mutableStateOf(false) }
    var deleteTargets by remember { mutableStateOf<List<CreatorSummary>?>(null) }
    var shareTargets by remember { mutableStateOf<List<CreatorSummary>?>(null) }

    LaunchedEffect(Unit) { container.access.touchGallery() }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            if (!container.access.isGalleryUnlocked()) {
                onLock()
                break
            }
        }
    }

    val visible = creators
        .filter { GallerySort.matchesQuery(query, it.username, it.name) }
        .let { list ->
            when (sort) {
                SortOrder.NAME -> list.sortedBy { it.name.lowercase() }
                SortOrder.OLDEST -> list.sortedBy { it.lastDownloadedAt }
                else -> list.sortedByDescending { it.lastDownloadedAt }
            }
        }

    val favorites by container.gallery.favoritesState().collectAsState()
    val favoritesList = favorites ?: emptyList()
    val totalFiles = creators.sumOf { it.imageCount + it.videoCount }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HeroHeader("Galería privada", "$totalFiles archivos · ${creators.size} álbumes", Icons.Default.PhotoLibrary, HeaderStyle.SHIELD, status = "Bóveda desbloqueada") {
            if (creators.isNotEmpty()) {
                TextButton(onClick = { if (selecting) { selecting = false; selectedIds = emptySet() } else selecting = true }) {
                    Text(if (selecting) "Cancelar" else "Seleccionar")
                }
            }
            IconButton(onClick = onLock) { Icon(Icons.Default.Lock, contentDescription = "Bloquear galería") }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Buscar álbum") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        )
        SortChips(
            current = sort,
            options = listOf(SortOrder.NEWEST, SortOrder.OLDEST, SortOrder.NAME),
            onSelect = { sort = it },
        )

        if (selecting) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "${selectedIds.size} de ${creators.size} seleccionados",
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { selectedIds = visible.map { it.creatorId }.toSet() }) { Text("Seleccionar todo") }
                TextButton(onClick = { selectedIds = emptySet() }) { Text("Deseleccionar todo") }
            }
        }
        if (creators.isEmpty()) {
            PremiumCard {
                EmptyStateView(
                    Icons.Default.PhotoLibrary, "Tu galería está vacía",
                    "Lo que descargues aparecerá aquí en álbumes por creador, protegido por tu contraseña.",
                )
            }
        } else {
            LazyVerticalGrid(
                state = creatorsGrid,
                // Horizontal: los álbumes se reparten en columnas en vez de una tira estirada.
                columns = if (isWideLayout()) GridCells.Adaptive(300.dp) else GridCells.Fixed(1),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (query.isBlank() && !selecting) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        PremiumCard(onClick = { onOpenCreator(GalleryRepository.FAVORITES) }, container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Icon(Icons.Default.Favorite, contentDescription = null, tint = Palette.Danger, modifier = Modifier.size(28.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Favoritos", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (favoritesList.isEmpty()) "Marca archivos con el corazón para reunirlos aquí" else "${favoritesList.size} archivos de todos tus álbumes",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (visible.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        EmptyStateView(Icons.Default.Search, "Sin resultados", "Ningún álbum coincide con la búsqueda.")
                    }
                }
                items(visible, key = { it.creatorId }) { creator ->
 Box(Modifier.animateItem().appear(visible.indexOf(creator).coerceAtLeast(0))) {
                    CreatorCard(
                        creator = creator,
                        selecting = selecting,
                        selected = creator.creatorId in selectedIds,
                        onOpen = { onOpenCreator(creator.creatorId) },
                        onToggle = {
                            selectedIds = if (creator.creatorId in selectedIds) selectedIds - creator.creatorId else selectedIds + creator.creatorId
                        },
                        onLongPress = { selecting = true; selectedIds = selectedIds + creator.creatorId },
                        onShare = { shareTargets = listOf(creator) },
                        onDelete = { deleteTargets = listOf(creator) },
                    )
                
 }
}
            }
        }
        if (selecting) {
            val chosen = creators.filter { it.creatorId in selectedIds }
            SelectionActionBar(
                count = chosen.size,
                onShare = { shareTargets = chosen },
                onDelete = { deleteTargets = chosen },
            )
        }
    }
    deleteTargets?.let { targets ->
        DeleteCreatorsFlow(container, targets, onFinished = {
            deleteTargets = null
            selectedIds = emptySet(); selecting = false
        })
    }
    shareTargets?.let { targets ->
        ShareCreatorsFlow(container, targets, onFinished = { shareTargets = null })
    }
}

/** Galería de un creador con pestañas de imágenes y vídeos. */
@Composable
fun CreatorGalleryScreen(
    container: AppContainer,
    creatorId: Long,
    onBack: () -> Unit,
    onOpenViewer: (kind: String, sort: SortOrder, fileId: Long) -> Unit,
) {
    remember { com.tacosandtypescript.ofdownloader.ui.UiPerf.start("creator_gallery") }
    // Estado compartido en memoria: al volver del visor aparece al instante, sin pantalla vacía ni consulta nueva.
    val itemsLoaded by container.gallery.creatorMediaState(creatorId).collectAsState()
    val items = itemsLoaded ?: emptyList()
    androidx.compose.runtime.SideEffect { com.tacosandtypescript.ofdownloader.ui.UiPerf.milestone("creator_gallery", "composed", "items=${items.size}") }
    // rememberSaveable: pestaña, búsqueda, orden y filtro se conservan al abrir el visor y volver.
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(SortOrder.NEWEST) }
    val grid = rememberLazyGridState()
    val kind = when (tab) { 0 -> "IMAGE"; 1 -> "VIDEO"; else -> "ALL" }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.SideEffect { com.tacosandtypescript.ofdownloader.ui.UiPerf.milestone("creator_gallery", "state", "tab=$tab sort=$sort favs=$onlyFavorites idx=${grid.firstVisibleItemIndex}") }
    val gscope = rememberCoroutineScope()
    var askAuth by remember { mutableStateOf(false) }
    var warnShare by remember { mutableStateOf(false) }
    var shareNote by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(Unit) { container.access.touchGallery() }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            if (!container.access.isGalleryUnlocked()) {
                onBack()
                break
            }
        }
    }

    val images = items.count { it.kind == "IMAGE" }
    val videos = items.count { it.kind == "VIDEO" }
    val visible = items
        .filter { (kind == "ALL" || it.kind == kind) && (!onlyFavorites || it.favorite) && GallerySort.matchesQuery(query, it.fileName, it.creatorName, it.creatorUsername) }
        .let { list -> GallerySort.sortItems(list, sort) { it.sortKeys() } }
    val title = if (creatorId == GalleryRepository.FAVORITES) "Favoritos"
    else items.firstOrNull()?.let { it.creatorName.ifBlank { it.creatorUsername } } ?: "Creador"

    // Horizontal: cabecera, filtros y acciones a la izquierda (con desplazamiento) y la rejilla con todo el alto a la derecha.
    // Antes la columna completa dejaba a la rejilla sin espacio en horizontal y no se veía ningún archivo.
    val header: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButtonLike(text = "Volver", onClick = onBack)
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
        }
        val quality by container.gallery.observeQuality(creatorId).collectAsState(initial = emptyList())
        if (creatorId != GalleryRepository.FAVORITES && quality.isNotEmpty()) {
            fun n(q: String) = quality.filter { it.quality == q }.sumOf { it.total }
            val unknown = quality.filter { it.quality.isEmpty() }.sumOf { it.total }
            Text(
                "Calidad: ${n("ORIGINAL")} originales · ${n("FULL")} máxima disponible · ${n("ALTERNATIVE")} mejor alternativa" +
                    if (unknown > 0) " · $unknown sin comprobar" else "",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Imágenes ($images)") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Vídeos ($videos)") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Todo (${images + videos})") })
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Buscar archivo") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            FilterChip(
                selected = onlyFavorites, onClick = { onlyFavorites = !onlyFavorites },
                label = { Text("Favoritos") },
                leadingIcon = { Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
            SortOrder.entries.forEach { option ->
                FilterChip(selected = sort == option, onClick = { sort = option }, label = { Text(option.label) })
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (selected.isEmpty()) {
                Text(
                    "Mantén pulsado para elegir archivos y compartirlos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(enabled = visible.isNotEmpty(), onClick = { selected = visible.map { it.id }.toSet() }) {
                    Text("Seleccionar todo (${visible.size})")
                }
            } else {
                Text("${selected.size} seleccionados", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { selected = visible.map { it.id }.toSet() }) { Text("Todo (${visible.size})") }
                TextButton(onClick = { selected = emptySet() }) { Text("Cancelar") }
                val allFav = items.filter { it.id in selected }.all { it.favorite }
                IconButton(onClick = {
                    val ids = selected
                    gscope.launch { container.gallery.setFavorite(ids, !allFav) }
                }) {
                    Icon(if (allFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = "Favorito", tint = Palette.Danger)
                }
                Button(onClick = { warnShare = true }) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Text("  Compartir")
                }
            }
        }
        shareNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary) }
    }
    val gridArea: @Composable (Modifier) -> Unit = { gridModifier ->
        if (itemsLoaded != null && visible.isEmpty()) {
            EmptyState(when (tab) { 0 -> "No hay imágenes que mostrar."; 1 -> "No hay vídeos que mostrar."; else -> "No hay archivos que mostrar." })
        } else {
            // Precarga acotada: solo las ~2 filas siguientes a las visibles, nunca la galería entera.
            LaunchedEffect(grid, visible) {
                snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.collectLatest { last ->
                    if (last >= 0) for (i in (last + 1)..minOf(last + 6, visible.lastIndex)) container.mediaVault.thumbnail(visible[i].filePath)
                }
            }
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(110.dp),
                modifier = gridModifier,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(visible, key = { it.id }) { item ->
                    MediaTile(
                        item = item,
                        selected = item.id in selected,
                        onClick = {
                            if (selected.isNotEmpty()) selected = if (item.id in selected) selected - item.id else selected + item.id
                            else onOpenViewer(kind, sort, item.id)
                        },
                        onLongClick = { selected = if (item.id in selected) selected - item.id else selected + item.id },
                    )
                }
            }
        }
    }
    if (isWideLayout()) {
        Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(
                Modifier.weight(0.34f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = header,
            )
            Box(Modifier.weight(0.66f).fillMaxHeight()) { gridArea(Modifier.fillMaxSize()) }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            header()
            gridArea(Modifier.fillMaxWidth().weight(1f))
        }
    }

    if (warnShare) {
        AppAlertDialog(
            onDismissRequest = { warnShare = false },
            title = { Text("Compartir saca los archivos de la privacidad") },
            text = {
                Text(
                    "Los archivos están cifrados dentro de OF Media. Para compartirlos hay que crear una copia SIN CIFRAR " +
                        "(${selected.size}) y entregarla a otra app. Esa copia queda fuera del espacio privado y OF Media " +
                        "no puede controlarla ni borrarla en la app de destino. ¿Quieres continuar?",
                )
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { warnShare = false; askAuth = true }) { Text("Continuar") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { warnShare = false }) { Text("Cancelar") } },
        )
    }

    if (askAuth) {
        ShareAuthDialog(
            container = container,
            count = selected.size,
            onDismiss = { askAuth = false },
            onAuthorized = {
                askAuth = false
                val chosen = items.filter { it.id in selected }
                gscope.launch {
                    when (val prepared = ShareHelper.prepare(context, container.mediaVault, chosen, "Compartir desde OF Media")) {
                        is ShareHelper.Prepared.Ready -> {
                            container.access.beginShare()
                            shareNote = buildString {
                                append("Compartiendo ${prepared.count} ${if (prepared.count == 1) "archivo" else "archivos"}. La copia temporal se borrará de OF Media en unos minutos.")
                                if (prepared.skipped > 0) append(" ${prepared.skipped} no se pudieron preparar.")
                                if (prepared.count > ShareHelper.SUGGESTED_MAX) {
                                    append(" Algunas apps (p. ej. WhatsApp) aceptan unos ${ShareHelper.SUGGESTED_MAX} por envío: si falla, comparte en grupos.")
                                }
                            }
                            selected = emptySet()
                            try {
                                context.startActivity(prepared.chooser)
                            } catch (_: android.content.ActivityNotFoundException) {
                                shareNote = "No hay ninguna app que pueda recibir estos archivos."
                                ShareHelper.cleanup(context, 0L)
                            }
                        }
                        ShareHelper.Prepared.Nothing -> shareNote = "No se encontró ningún archivo válido para compartir."
                    }
                }
            },
        )
    }
}

@Composable
private fun SortChips(current: SortOrder, options: List<SortOrder>, onSelect: (SortOrder) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = current == option,
                onClick = { onSelect(option) },
                label = { Text(option.label) },
            )
        }
    }
}

@Composable
private fun CreatorTile(creator: CreatorSummary, onClick: () -> Unit) {
    PremiumCard(onClick = onClick) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            val cover = creator.coverPath
            if (cover != null) {
                VaultImage(path = cover, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(creator.name.ifBlank { creator.username }.take(1).uppercase(), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(56.dp)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))),
            )
            Text(
                "${creator.imageCount} ${if (creator.imageCount == 1L) "foto" else "fotos"} · ${creator.videoCount} ${if (creator.videoCount == 1L) "vídeo" else "vídeos"}",
                style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            )
        }
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(creator.name.ifBlank { creator.username }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${creator.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun MediaTile(item: MediaFileEntity, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    // Selección con respuesta física: la miniatura se encoge un poco, el borde se ilumina y la marca aparece con rebote.
    val pop by androidx.compose.animation.core.animateFloatAsState(if (selected) 0.92f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 500f), label = "tile-pop")
    val ring by androidx.compose.animation.animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, androidx.compose.animation.core.tween(180), label = "tile-ring")
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .graphicsLayer { scaleX = pop; scaleY = pop }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(3.dp, ring, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (item.favorite && !selected) {
            Icon(Icons.Default.Favorite, contentDescription = "Favorito", tint = Palette.Danger, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp))
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = selected, modifier = Modifier.align(Alignment.TopEnd),
            enter = androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 500f)) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)),
            exit = androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(120)) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
        ) {
            Icon(
                Icons.Default.CheckCircle, contentDescription = "Seleccionado", tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(6.dp).background(Color.White, androidx.compose.foundation.shape.CircleShape),
            )
        }
        if (item.kind == "VIDEO") {
            VideoThumbnail(path = item.filePath, modifier = Modifier.fillMaxSize())
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
            if (item.durationMs > 0) {
                Text(
                    text = formatDuration(item.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        } else {
            VaultImage(path = item.filePath, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Primer fotograma de un vídeo cifrado: miniatura cifrada, descifrada solo en memoria. */
@Composable
private fun VideoThumbnail(path: String, modifier: Modifier) {
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        VaultImage(path = path, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** Campos de orden de un archivo. */
internal fun MediaFileEntity.sortKeys(): SortKeys = SortKeys(
    name = fileName,
    creator = creatorName.ifBlank { creatorUsername },
    publishedAt = publishedAt,
    downloadedAt = downloadedAt,
)

@Composable
private fun TextButtonLike(text: String, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick) { Text(text) }
}

/** Aviso que sustituye a la galería hasta que se cree su contraseña en Ajustes. */
@Composable
internal fun NoGalleryPassword(onSettings: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center) {
        PremiumCard {
            EmptyStateView(
                Icons.Default.Lock, "Galería privada",
                "Crea un PIN de 6 dígitos para proteger la galería en Ajustes → Seguridad. Hasta entonces, la galería permanece cerrada.",
                actionLabel = "Ir a Ajustes", onAction = onSettings,
            )
        }
    }
}
