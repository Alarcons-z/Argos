package com.argos.client

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.imageLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dayFmt = SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale("es", "ES"))
private val fullFmt = SimpleDateFormat("d MMM yyyy, HH:mm", Locale("es", "ES"))
fun day(ms: Long): String = dayFmt.format(Date(ms))
fun full(ms: Long): String = fullFmt.format(Date(ms))

@Composable
fun Home(onUnpair: () -> Unit, onTheme: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<Item>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var viewer by remember { mutableStateOf<Int?>(null) }
    var settings by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<List<Item>?>(null) }
    var info by remember { mutableStateOf<Item?>(null) }

    fun reload() {
        scope.launch {
            loading = true; error = ""
            runCatching { Api.list() }.onSuccess { items = it }.onFailure { error = "No se pudo conectar con el servidor" }
            loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(banner, busy) { if (!busy && banner.isNotEmpty()) { delay(3500); banner = "" } }

    val filtered = remember(items, query) {
        if (query.isBlank()) items else items.filter { it.name.contains(query, true) || day(it.date).contains(query, true) }
    }
    val groups = remember(filtered) { filtered.groupBy { day(it.date) } }

    fun doDelete(list: List<Item>) {
        scope.launch {
            busy = true; var ok = 0
            list.forEach { if (runCatching { Api.delete(it.id) }.getOrDefault(false)) ok++ }
            busy = false; banner = "Eliminados $ok"; selected = emptySet(); viewer = null; reload()
        }
    }
    fun doDownload(list: List<Item>) {
        scope.launch {
            busy = true; var ok = 0
            list.forEachIndexed { i, f ->
                banner = "Descargando ${i + 1}/${list.size}…"
                if (runCatching { Api.download(ctx, f) }.getOrDefault(false)) ok++
            }
            busy = false; banner = "Descargados $ok en tu galería (carpeta ARGOS)"; selected = emptySet()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true; var ok = 0; var last = ""
            uris.forEachIndexed { i, u ->
                banner = "Subiendo ${i + 1}/${uris.size}…"
                val r = runCatching { Api.upload(ctx, u) }
                val m = r.getOrElse { it.message ?: "error" }
                if (m == "") ok++ else last = m
            }
            busy = false
            banner = "Subidos $ok de ${uris.size}" + if (last.isNotEmpty()) " ($last)" else ""
            reload()
        }
    }

    BackHandler(enabled = selected.isNotEmpty() && viewer == null && !settings) { selected = emptySet() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selected.isEmpty()) {
                    Text("Biblioteca", fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { picker.launch(arrayOf("image/*", "video/*")) }) { Text("Subir") }
                    TextButton(onClick = { settings = true }) { Text("Ajustes") }
                } else {
                    Text("${selected.size} seleccionados", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { selected = emptySet() }) { Text("Cancelar") }
                }
            }
            val cs = MaterialTheme.colorScheme
            TextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Buscar") }, shape = RoundedCornerShape(12.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = cs.surfaceVariant, unfocusedContainerColor = cs.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(6.dp))
            when {
                loading && items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                error.isNotEmpty() -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text(error, color = cs.onSurfaceVariant)
                    TextButton(onClick = { reload() }) { Text("Reintentar") }
                }
                filtered.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text(if (items.isEmpty()) "Aún no hay nada. Pulsa Subir." else "Sin resultados", color = cs.onSurfaceVariant)
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 110.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    groups.forEach { (d, list) ->
                        item(key = "h$d", span = { GridItemSpan(maxLineSpan) }) {
                            Text(d, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.padding(16.dp, 18.dp, 16.dp, 8.dp))
                        }
                        items(list, key = { it.id }) { f ->
                            Thumb(f, selected = f.id in selected, onTap = {
                                if (selected.isNotEmpty()) selected = if (f.id in selected) selected - f.id else selected + f.id
                                else viewer = filtered.indexOf(f)
                            }, onLong = { selected = selected + f.id })
                        }
                    }
                }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (banner.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.inverseSurface) {
                    Text(banner, color = MaterialTheme.colorScheme.inverseOnSurface, fontSize = 14.sp, modifier = Modifier.padding(16.dp, 10.dp))
                }
                Spacer(Modifier.height(8.dp))
            }
            if (selected.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(22.dp), tonalElevation = 6.dp, shadowElevation = 6.dp) {
                    Row(Modifier.padding(horizontal = 8.dp)) {
                        TextButton(onClick = { doDownload(items.filter { it.id in selected }) }, enabled = !busy) { Text("Descargar") }
                        TextButton(onClick = { confirmDelete = items.filter { it.id in selected } }, enabled = !busy) {
                            Text("Eliminar", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        viewer?.let { start ->
            Viewer(filtered, start, onClose = { viewer = null },
                onInfo = { info = it }, onDownload = { doDownload(listOf(it)) }, onDelete = { confirmDelete = listOf(it) })
        }
        if (settings) Settings(onClose = { settings = false }, onRefresh = { reload() }, onUnpair = onUnpair, onTheme = onTheme)
    }

    confirmDelete?.let { l ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Eliminar del servidor") },
            text = { Text("Se eliminarán ${l.size} archivo(s) del servidor. No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { confirmDelete = null; doDelete(l) }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancelar") } }
        )
    }
    info?.let { f ->
        AlertDialog(
            onDismissRequest = { info = null },
            title = { Text(f.name) },
            text = {
                Column {
                    Text("Fecha: ${full(f.date)}")
                    Text("Tamaño: ${Formatter.formatShortFileSize(ctx, f.size)}")
                    Text("Formato: ${f.name.substringAfterLast('.').uppercase()}")
                    Text("Tipo: ${if (f.video) "Vídeo" else "Foto"}")
                }
            },
            confirmButton = { TextButton(onClick = { info = null }) { Text("Cerrar") } }
        )
    }
}

@Composable
fun Thumb(item: Item, selected: Boolean, onTap: () -> Unit, onLong: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLong)
    Box(
        Modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(item.id) { detectTapGestures(onTap = { tap() }, onLongPress = { long() }) }
    ) {
        AsyncImage(model = Api.thumbUrl(item.id), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (item.video) Text("▶", color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomStart).padding(6.dp))
        if (selected) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)))
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), Alignment.Center) {
                Text("✓", color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun Viewer(items: List<Item>, start: Int, onClose: () -> Unit, onInfo: (Item) -> Unit, onDownload: (Item) -> Unit, onDelete: (Item) -> Unit) {
    BackHandler(onBack = onClose)
    val pager = rememberPagerState(initialPage = start.coerceIn(0, items.lastIndex)) { items.size }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pager, key = { items[it].id }, modifier = Modifier.fillMaxSize()) { p ->
            val f = items[p]
            if (f.video && pager.currentPage == p) VideoPlayer(f)
            else Box(Modifier.fillMaxSize()) {
                AsyncImage(Api.thumbUrl(f.id), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                if (!f.video) AsyncImage(Api.fileUrl(f.id), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                else Text("▶", color = Color.White, fontSize = 48.sp, modifier = Modifier.align(Alignment.Center))
            }
        }
        val cur = items[pager.currentPage.coerceIn(0, items.lastIndex)]
        Row(Modifier.fillMaxWidth().background(Color(0x66000000)).statusBarsPadding().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Cerrar", color = Color.White) }
            Text(full(cur.date), color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x66000000)).navigationBarsPadding(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            TextButton(onClick = { onInfo(cur) }) { Text("Info", color = Color.White) }
            TextButton(onClick = { onDownload(cur) }) { Text("Descargar", color = Color.White) }
            TextButton(onClick = { onDelete(cur) }) { Text("Eliminar", color = Color(0xFFFF6B60)) }
        }
    }
}

@Composable
fun VideoPlayer(item: Item) {
    val ctx = LocalContext.current
    val player = remember(item.id) {
        val ds = DefaultHttpDataSource.Factory().setDefaultRequestProperties(mapOf("Authorization" to "Bearer ${Cfg.token}"))
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(ds)).build().apply {
            setMediaItem(MediaItem.fromUri(Api.fileUrl(item.id))); prepare(); playWhenReady = true
        }
    }
    DisposableEffect(item.id) { onDispose { player.release() } }
    AndroidView(factory = { PlayerView(it).apply { this.player = player } }, modifier = Modifier.fillMaxSize())
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp, top = 22.dp, bottom = 8.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp), content = content)
}

@Composable
fun Settings(onClose: () -> Unit, onRefresh: () -> Unit, onUnpair: () -> Unit, onTheme: (String) -> Unit) {
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    val loader = ctx.imageLoader
    var st by remember { mutableStateOf<Status?>(null) }
    var theme by remember { mutableStateOf(Cfg.theme) }
    var cacheMb by remember { mutableStateOf(Cfg.cacheMb) }
    var cacheSize by remember { mutableStateOf(loader.diskCache?.size ?: 0L) }
    LaunchedEffect(Unit) { st = runCatching { Api.status() }.getOrNull() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ajustes", fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Listo") }
            }
            Section("SERVIDOR") {
                val s = st
                Text(if (s == null) "Consultando…" else "Usado: ${Formatter.formatShortFileSize(ctx, s.used)}")
                if (s != null) Text("Libre: ${Formatter.formatShortFileSize(ctx, s.free)} de ${Formatter.formatShortFileSize(ctx, s.total)}")
                Text(Cfg.base, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                TextButton(onClick = { onRefresh(); onClose() }) { Text("Actualizar biblioteca") }
            }
            Section("APARIENCIA") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "Sistema", "light" to "Claro", "dark" to "Oscuro").forEach { (k, n) ->
                        FilterChip(selected = theme == k, onClick = { theme = k; onTheme(k) }, label = { Text(n) })
                    }
                }
            }
            Section("CACHÉ TEMPORAL") {
                Text("En uso: ${Formatter.formatShortFileSize(ctx, cacheSize)}")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100 to "100 MB", 500 to "500 MB", 1000 to "1 GB", 2000 to "2 GB").forEach { (mb, n) ->
                        FilterChip(selected = cacheMb == mb, onClick = { cacheMb = mb; Cfg.cacheMb = mb }, label = { Text(n) })
                    }
                }
                Text("El límite nuevo se aplica al reiniciar la app.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                TextButton(onClick = { loader.diskCache?.clear(); loader.memoryCache?.clear(); cacheSize = loader.diskCache?.size ?: 0L }) { Text("Borrar caché") }
            }
            Section("CUENTA") {
                TextButton(onClick = onUnpair) { Text("Desvincular este teléfono", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
