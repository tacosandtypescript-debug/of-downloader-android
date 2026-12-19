package com.tacosandtypescript.ofdownloader.ui.screens

import com.tacosandtypescript.ofdownloader.ui.appear
import com.tacosandtypescript.ofdownloader.ui.HeaderStyle
import com.tacosandtypescript.ofdownloader.ui.HeroHeader
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.text.style.TextOverflow
import com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton
import com.tacosandtypescript.ofdownloader.ui.EmptyStateView
import com.tacosandtypescript.ofdownloader.ui.ErrorCard
import com.tacosandtypescript.ofdownloader.ui.PremiumCard
import com.tacosandtypescript.ofdownloader.ui.ScreenHeader
import com.tacosandtypescript.ofdownloader.ui.SkeletonCreatorCard
import com.tacosandtypescript.ofdownloader.ui.StatusPill
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import com.tacosandtypescript.ofdownloader.ui.isWideLayout
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.engine.*
import com.tacosandtypescript.ofdownloader.subscriptions.SubscriptionCreator
import com.tacosandtypescript.ofdownloader.subscriptions.httpsUrl
import com.tacosandtypescript.ofdownloader.ui.SectionCard
import com.tacosandtypescript.ofdownloader.ui.formatDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun SubscriptionsScreen(container: AppContainer, onConnect: () -> Unit, onOpenCreator: (String) -> Unit) {
    var creators by remember { mutableStateOf<List<SubscriptionCreator>?>(null) }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var verified by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("") }
    var request by remember { mutableIntStateOf(0) }

    LaunchedEffect(request) {
        val session = container.session.load()
        val account = session?.authId
        val cache = container.uiCache
        val cached = cache.subscriptions(account)
        // Datos ya obtenidos: se muestran al instante; solo se consulta la API si caducaron o se pide actualizar.
        if (cached != null && request == 0) {
            creators = cached.value; verified = true; error = null
            if (cache.isFresh(cached, com.tacosandtypescript.ofdownloader.ui.UiCache.SUBSCRIPTIONS_TTL_MS)) return@LaunchedEffect
        }
        val background = cached != null && request == 0
        if (!background) { busy = true; error = null; creators = null; verified = false }
        try {
            if (session == null) {
                error = "Conecta tu cuenta para consultar tus suscripciones."
            } else {
                val client = OfApiClient(session, container.rules)
                if (!background) {
                    stage = "Comprobando la cuenta con OnlyFans…"
                    client.me()
                    verified = true
                    stage = "Consultando todas las páginas de suscripciones activas…"
                }
                val list = client.subscriptions().map(SubscriptionCreator::from)
                cache.putSubscriptions(session.authId, list)
                creators = list; verified = true
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Una revalidación en segundo plano que falla no interrumpe: se conserva la lista anterior.
            if (!background) error = subscriptionError(failure)
        } finally { busy = false }
    }

    val visible = creators.orEmpty().filter {
        it.name.contains(query.trim(), true) || it.username.contains(query.trim().removePrefix("@"), true)
    }
    val cached by container.database.cache().observeAllCreators().collectAsState(initial = emptyList())
    val newCounts by container.database.cache().observeNewCounts().collectAsState(initial = emptyList())
    val savedLoaded by container.gallery.creatorsState().collectAsState()
    val saved = savedLoaded ?: emptyList()
    val postsById = remember(cached) { cached.associate { it.id to it.postsCount } }
    val newById = remember(newCounts) { newCounts.associate { it.creatorId to it.total } }
    val vaultOpen = container.access.isGalleryUnlocked()
    val savedById = remember(saved, vaultOpen) { if (vaultOpen) saved.associate { it.creatorId to (it.imageCount + it.videoCount) } else emptyMap() }

    // Horizontal: cabecera, búsqueda y estado a la izquierda; la lista de creadores a la derecha.
    val leadingItems: LazyListScope.() -> Unit = {
        item {
            HeroHeader("Creadores", "Tus suscripciones activas", Icons.Default.People, HeaderStyle.PULSE, status = if (busy) stage else null, busy = busy) {
                IconButton(onClick = { request++ }, enabled = !busy) {
                    Icon(Icons.Default.Refresh, contentDescription = "Actualizar lista")
                }
            }
        }
        item {
            OutlinedTextField(
                query, { query = it }, placeholder = { Text("Buscar creadores") }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(),
            )
        }
        if (busy) {
            item {
                Text(stage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(4) { SkeletonCreatorCard() }
        }
        error?.let { message ->
            item {
                ErrorCard(
                    message = message,
                    detail = if (verified) "La cuenta se verificó, pero no se pudo obtener la lista completa."
                    else "Autenticación sin verificar. No se ha cargado ninguna lista de suscripciones.",
                    onRetry = { request++ },
                )
            }
            item { AppOutlinedButton("Conectar cuenta", onConnect, Modifier.fillMaxWidth()) }
        }
        if (!busy && error == null && creators != null) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill("Cuenta verificada", Palette.Success)
                    Text("${creators!!.size} suscripciones activas", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (creators!!.isEmpty()) item {
                PremiumCard { EmptyStateView(Icons.Default.People, "Sin suscripciones activas", "No hay suscripciones activas accesibles en esta cuenta.") }
            } else if (visible.isEmpty()) item {
                PremiumCard { EmptyStateView(Icons.Default.Search, "Sin resultados", "Ningún creador coincide con «${query.trim()}».") }
            }
        }
    }
    val trailingItems: LazyListScope.() -> Unit = {
        items(visible, key = { it.id }) { creator ->
 Box(Modifier.animateItem().appear(visible.indexOf(creator).coerceAtLeast(0))) {
            CreatorCardItem(
                creator = creator,
                posts = postsById[creator.id] ?: 0,
                saved = (savedById[creator.id] ?: 0L).toInt(),
                fresh = newById[creator.id] ?: 0,
                onClick = { onOpenCreator(creator.username) },
            )
        
 }
}
    }
    if (isWideLayout()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LazyColumn(
                Modifier.weight(0.38f).fillMaxHeight(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = leadingItems,
            )
            LazyColumn(
                Modifier.weight(0.62f).fillMaxHeight(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = trailingItems,
            )
        }
    } else {
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            leadingItems()
            trailingItems()
        }
    }
}

@Composable
private fun CreatorCardItem(creator: SubscriptionCreator, posts: Int, saved: Int, fresh: Int, onClick: () -> Unit) {
    PremiumCard(onClick = onClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RemotePreview(
                creator.avatar,
                Modifier.size(68.dp).clip(CircleShape).border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape),
                "Foto de ${creator.name}",
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(creator.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${creator.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = buildList {
                    if (posts > 0) add(if (posts == 1) "1 publicación" else "$posts publicaciones")
                    if (saved > 0) add(if (saved == 1) "1 guardado" else "$saved guardados")
                }
                Text(
                    if (meta.isEmpty()) "Suscripción activa" else meta.joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (fresh > 0) StatusPill("$fresh nuevos", Palette.Info, Modifier.padding(top = 4.dp))
            }
            Icon(Icons.Default.ChevronRight, contentDescription = "Abrir perfil", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun previewUrl(media: JSONObject?): String? {
    val files = media?.optJSONObject("files") ?: return null
    return listOf("thumb", "preview", "squarePreview").firstNotNullOfOrNull { key ->
        val raw = files.opt(key)
        httpsUrl(if (raw is JSONObject) raw.optString("url") else raw as? String)
    }
}

@Composable
private fun RemotePreview(url: String?, modifier: Modifier, description: String) {
    var failed by remember(url) { mutableStateOf(false) }
    if (url == null || failed) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("Sin imagen", style = MaterialTheme.typography.labelSmall) }
    } else {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).diskCachePolicy(CachePolicy.DISABLED).build(),
            contentDescription = description, modifier = modifier, contentScale = ContentScale.Crop,
            onError = { failed = true },
        )
    }
}

private fun subscriptionError(error: Exception): String =
    if (error is ApiException) error.message ?: "OnlyFans rechazó la consulta."
    else "No se pudo procesar la respuesta de OnlyFans. Vuelve a intentarlo."
