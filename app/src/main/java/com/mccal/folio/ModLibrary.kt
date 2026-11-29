package com.mccal.folio

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.json.JSONArray
import org.json.JSONObject

/*
 * Tellerium: the App Library's own dock and its arranging.
 *
 * On the App Library the Home dock steps aside and a library dock takes its place: Search, Folders (put the library's
 * folders in your order), Apps (put the apps inside a folder in your order) and a List/Folders switch. Both orders are
 * saved here; the library lays its folders and their apps out by them, and Reset goes back to the automatic order.
 * Settings › Search & App Library turns the library dock off, and can hide the status pill on the App Library so the
 * library takes its room too.
 */
internal object ModLibrary {
    private const val PREFS = "tellerium_library"
    private var loaded = false

    /** The library dock shows on the App Library. */
    var dockOn by mutableStateOf(true); private set
    /** The status pill steps aside on the App Library, and the library widens into its room. */
    var hidePill by mutableStateOf(false); private set
    /** Your folder order, by category name; empty means automatic (most apps first). */
    var folderOrder by mutableStateOf<List<String>>(emptyList()); private set
    /** Your app order inside each folder, by category name; a folder that isn't here is A to Z. */
    var appOrder by mutableStateOf<Map<String, List<String>>>(emptyMap()); private set
    /** What the library shows right now, set by the library itself, so the arrange sheets list the real folders. */
    var shown by mutableStateOf<Map<LibraryCategory, List<AppEntry>>>(emptyMap())
    /** Bumped on every change, so the library lays itself out again. */
    val revision = mutableIntStateOf(0)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, 0)
        dockOn = p.getBoolean("dock", true)
        hidePill = p.getBoolean("hidePill", false)
        folderOrder = runCatching { JSONArray(p.getString("folders", "[]")).let { a -> (0 until a.length()).map(a::getString) } }.getOrDefault(emptyList())
        appOrder = runCatching {
            val o = JSONObject(p.getString("apps", "{}") ?: "{}")
            o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> (0 until a.length()).map(a::getString) } }
        }.getOrDefault(emptyMap())
    }

    private fun save(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, 0).edit()
            .putBoolean("dock", dockOn).putBoolean("hidePill", hidePill)
            .putString("folders", JSONArray(folderOrder).toString())
            .putString("apps", JSONObject(appOrder.mapValues { JSONArray(it.value) }).toString()).apply()
        revision.intValue++
    }

    fun setDockOn(context: Context, on: Boolean) { dockOn = on; save(context) }
    fun setHidePill(context: Context, on: Boolean) { hidePill = on; save(context) }
    fun setFolderOrder(context: Context, order: List<LibraryCategory>) { folderOrder = order.map { it.name }; save(context) }
    fun setAppOrder(context: Context, category: LibraryCategory, ids: List<String>) { appOrder = appOrder + (category.name to ids); save(context) }
    fun resetOrders(context: Context) { folderOrder = emptyList(); appOrder = emptyMap(); save(context) }

    /**
     * [auto] (the library's automatic order) laid out by your orders: folders you placed come first in your order, then
     * the rest as they were; inside a folder, apps you placed come first in your order, then the rest as they were.
     * Suggestions keep their own order (they change through the day).
     */
    fun arrange(auto: Map<LibraryCategory, List<AppEntry>>, folders: List<String> = folderOrder,
        apps: Map<String, List<String>> = appOrder): Map<LibraryCategory, List<AppEntry>> {
        val rank = folders.withIndex().associate { it.value to it.index }
        val keys = auto.keys.withIndex().sortedWith(compareBy({ rank[it.value.name] ?: Int.MAX_VALUE }, { it.index })).map { it.value }
        return keys.associateWith { cat ->
            val list = auto.getValue(cat)
            val mine = apps[cat.name]
            if (mine == null || cat == LibraryCategory.SUGGESTIONS) list
            else {
                val at = mine.withIndex().associate { it.value to it.index }
                list.withIndex().sortedWith(compareBy({ at[it.value.id] ?: Int.MAX_VALUE }, { it.index })).map { it.value }
            }
        }
    }

    /** [list] with the item at [from] moved one place up (-1) or down (+1). */
    fun <T> moved(list: List<T>, from: Int, by: Int): List<T> {
        val to = (from + by).coerceIn(0, list.lastIndex)
        if (to == from) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }
}

/** The library dock: four clear buttons in a glass bar. [visible] (0 to 1) follows the swipe into the App Library. */
@Composable
internal fun LibraryDockBar(visible: () -> Float, categoriesOn: Boolean, onSearch: () -> Unit, onToggleView: () -> Unit, modifier: Modifier = Modifier,
    /** In the Side Bar: a column under the status pill, where the Home dock sits, sliding in from the screen's edge. */
    vertical: Boolean = false, fromLeft: Boolean = false, glassAlpha: Float = .55f, outline: Color = Color.White.copy(alpha = .22f)) {
    var arrangingFolders by remember { mutableStateOf(false) }
    var arrangingApps by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(FolioRadius.RAIL.dp)
    val look = modifier.graphicsLayer {
        val v = visible()
        alpha = v
        if (vertical) translationX = (1f - v) * size.width * .6f * (if (fromLeft) -1f else 1f)
        else translationY = (1f - v) * size.height * .5f
        val s = .94f + .06f * v
        scaleX = s; scaleY = s
    }.clip(shape).background(Glass.copy(alpha = glassAlpha)).border(1.dp, outline, shape)
    val buttons: @Composable () -> Unit = {
        LibraryDockButton(Icons.Rounded.Search, stringResource(R.string.search), "library-dock-search", onClick = onSearch)
        LibraryDockButton(Icons.Rounded.SwapVert, stringResource(R.string.mod_library_folders), "library-dock-folders", enabled = categoriesOn) { arrangingFolders = true }
        LibraryDockButton(Icons.Rounded.Apps, stringResource(R.string.mod_library_apps), "library-dock-apps", enabled = categoriesOn) { arrangingApps = true }
        LibraryDockButton(if (categoriesOn) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
            stringResource(if (categoriesOn) R.string.mod_library_list else R.string.mod_library_folders_view), "library-dock-view", onClick = onToggleView)
    }
    if (vertical) Column(look.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.runtime.CompositionLocalProvider(LocalDockButtonSize provides Modifier.fillMaxWidth()) { buttons() }
    }
    else Row(look.padding(horizontal = 6.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) { buttons() }
    if (arrangingFolders) ArrangeFoldersDialog { arrangingFolders = false }
    if (arrangingApps) ArrangeAppsDialog { arrangingApps = false }
}

/** How wide a dock button is: a fixed width in the bar, the rail's width in the Side Bar. */
private val LocalDockButtonSize = androidx.compose.runtime.staticCompositionLocalOf<Modifier> { Modifier.width(68.dp) }

@Composable
private fun LibraryDockButton(icon: ImageVector, label: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(LocalDockButtonSize.current.liquidPress(source, .9f).clip(RoundedCornerShape(FolioRadius.GROUP.dp))
        .clickable(source, indication = null, enabled = enabled, role = androidx.compose.ui.semantics.Role.Button) {
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick); onClick()
        }.padding(vertical = 6.dp).graphicsLayer { alpha = if (enabled) 1f else .4f }
        .testTag(tag), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Text(label, color = Color.White, fontSize = FolioType.CAPTION.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A glass sheet with a title, a list, and Reset / Done. */
@Composable
private fun ArrangeSheet(title: String, onReset: () -> Unit, onDone: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDone) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(FolioRadius.SHEET_TOP.dp)).background(FolioColors.SecondaryBackground)
            .padding(vertical = 16.dp)) {
            Text(title, color = Color.White, fontSize = FolioType.TITLE3.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            Box(Modifier.weight(1f, fill = false).padding(top = 8.dp)) { content() }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                TextButton(onClick = onReset) { Text(stringResource(R.string.mod_library_reset)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDone) { Text(stringResource(R.string.done), fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** A row in an arrange list: its title and clear up and down arrows. Rows slide into their new place. */
@Composable
private fun ArrangeRow(title: String, detail: String?, first: Boolean, last: Boolean, onUp: () -> Unit, onDown: () -> Unit, onOpen: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
        .padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = FolioType.CALLOUT.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, color = Color.White.copy(alpha = .55f), fontSize = FolioType.GROUP_LABEL.sp, maxLines = 1) }
        }
        ArrowButton(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.move_up), !first, onUp)
        ArrowButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.move_down), !last, onDown)
        if (onOpen != null) Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = .45f), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ArrowButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Color.White.copy(alpha = if (enabled) .95f else .25f), modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun ArrangeFoldersDialog(onDone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var order by remember { mutableStateOf(ModLibrary.shown.keys.toList()) }
    ArrangeSheet(stringResource(R.string.mod_library_arrange_folders), onReset = { ModLibrary.resetOrders(context); onDone() }, onDone = { ModLibrary.setFolderOrder(context, order); onDone() }) {
        LazyColumn {
            itemsIndexed(order, key = { _, c -> c.name }) { i, cat ->
                Box(Modifier.animateItem()) {
                    ArrangeRow(stringResource(cat.title), ModLibrary.shown[cat]?.size?.let { androidx.compose.ui.res.pluralStringResource(R.plurals.mod_library_app_count, it, it) },
                        first = i == 0, last = i == order.lastIndex, onUp = { order = ModLibrary.moved(order, i, -1) }, onDown = { order = ModLibrary.moved(order, i, 1) })
                }
            }
        }
    }
}

@Composable
private fun ArrangeAppsDialog(onDone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var folder by remember { mutableStateOf<LibraryCategory?>(null) }
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    val open = folder
    if (open == null) {
        // First, which folder.
        ArrangeSheet(stringResource(R.string.mod_library_arrange_apps), onReset = { ModLibrary.resetOrders(context); onDone() }, onDone = onDone) {
            LazyColumn {
                itemsIndexed(ModLibrary.shown.keys.filter { it != LibraryCategory.SUGGESTIONS }.toList(), key = { _, c -> c.name }) { _, cat ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { folder = cat; apps = ModLibrary.shown[cat].orEmpty() }
                        .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(cat.title), color = Color.White, fontSize = FolioType.CALLOUT.sp, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = .45f))
                    }
                }
            }
        }
    } else {
        ArrangeSheet(stringResource(open.title), onReset = { ModLibrary.setAppOrder(context, open, emptyList()); folder = null },
            onDone = { ModLibrary.setAppOrder(context, open, apps.map { it.id }); folder = null }) {
            LazyColumn {
                itemsIndexed(apps, key = { _, a -> a.id }) { i, app ->
                    Box(Modifier.animateItem()) {
                        ArrangeRow(app.label, null, first = i == 0, last = i == apps.lastIndex,
                            onUp = { apps = ModLibrary.moved(apps, i, -1) }, onDown = { apps = ModLibrary.moved(apps, i, 1) })
                    }
                }
            }
        }
    }
}

/** How far the pager is into the App Library at [libraryPage] (0 on the last Home page, 1 on the library), eased. */
internal fun libraryProgress(page: Int, offset: Float, libraryPage: Int): Float {
    val raw = (page + offset - (libraryPage - 1)).coerceIn(0f, 1f)
    val t = (raw * 1.35f).coerceAtMost(1f)
    return t * t * (3f - 2f * t)
}

@Composable
internal fun rememberLibraryWiden(target: Boolean): Float =
    animateFloatAsState(if (target) 1f else 0f, FolioMotion.spring(FolioMotion.Sheet), label = "library widen").value
