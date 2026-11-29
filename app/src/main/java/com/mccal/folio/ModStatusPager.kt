package com.mccal.folio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/*
 * Tellerium: the status pill as a vertical mini-pager. Swipe up or down on it to move between the time and battery (the
 * rail's own readout, unchanged), Now Playing with play/pause and next, and the next calendar event. A page shows only
 * when it has something to show, and the pill keeps the size of the time-and-battery page on every page, so nothing
 * beside it moves. A tap still does what it always did (opens Control Center).
 */

private enum class StatusPage { STATUS, MEDIA, EVENT }

@Composable
internal fun ModStatusPager(ink: Color, timeSize: TextUnit, detailSize: TextUnit, status: @Composable () -> Unit) {
    val context = LocalContext.current
    val reduce = LocalReduceMotion.current
    val media = IslandListenerService.media.collectAsStateWithLifecycle().value
    val tick by rememberMinuteTick()
    var event by remember { mutableStateOf<UpNextEvent?>(null) }
    // The next event: every 15 minutes and whenever Home comes back, not every minute (a calendar query costs battery).
    val visible by FolioForeground.visible.collectAsStateWithLifecycle()
    val quarter = tick.hashCode() / 15
    LaunchedEffect(quarter, visible) { if (visible) event = withContext(Dispatchers.IO) { UpNext.events(context, limit = 1).firstOrNull() } }
    // Always all three, so a swipe always goes somewhere; an empty page says so quietly.
    val pages = listOf(StatusPage.STATUS, StatusPage.MEDIA, StatusPage.EVENT)

    var current by remember { mutableIntStateOf(0) }
    if (current >= pages.size) current = pages.size - 1
    // Where the pages sit, in pages: 0 is the first page filling the pill. Follows the finger, then springs to a page.
    val position = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pages.size) { if (position.value > pages.size - 1) position.snapTo((pages.size - 1).toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    val dots by animateFloatAsState(if (dragging || abs(position.value - current) > .01f) 1f else 0f,
        FolioMotion.spring(FolioMotion.Quick), label = "status pager dots")
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

    Layout(content = {
        // Every page is measured at the status page's size, so the pill never changes shape.
        pages.forEachIndexed { index, page ->
            Box(Modifier.graphicsLayer {
                val away = (index - position.value)
                translationY = away * size.height
                // A page leaving shrinks a touch and fades, like a card sliding under glass.
                val d = abs(away).coerceIn(0f, 1f)
                alpha = 1f - d
                val s = 1f - .12f * d
                scaleX = s; scaleY = s
            }, contentAlignment = Alignment.Center) {
                when (page) {
                    StatusPage.STATUS -> status()
                    StatusPage.MEDIA -> media?.let { MediaPage(it, ink, detailSize) }
                        ?: EmptyPage(Icons.Rounded.MusicNote, androidx.compose.ui.res.stringResource(R.string.not_playing), ink, detailSize)
                    StatusPage.EVENT -> event?.let { EventPage(it, ink, timeSize, detailSize) }
                        ?: EmptyPage(Icons.Rounded.Event, androidx.compose.ui.res.stringResource(R.string.standby2_no_events), ink, detailSize)
                }
            }
        }
        if (pages.size > 1) Column(Modifier.graphicsLayer { alpha = dots }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            pages.indices.forEach { i ->
                Box(Modifier.size(4.dp).clip(CircleShape).graphicsLayer {
                    alpha = if (abs(position.value - i) < .5f) .95f else .35f
                }.background(ink, CircleShape))
            }
        }
    }, modifier = Modifier.fillMaxWidth().clipToBounds()
        .then(if (pages.size < 2) Modifier else Modifier.pointerInput(pages.size) {
            var travel = 0f
            detectVerticalDragGestures(
                onDragStart = { dragging = true; travel = 0f },
                onDragEnd = {
                    dragging = false
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val target = when {
                        travel <= -h * .18f -> current + 1
                        travel >= h * .18f -> current - 1
                        else -> current
                    }.coerceIn(0, pages.size - 1)
                    if (target != current) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                    current = target
                    scope.launch {
                        if (reduce) position.snapTo(target.toFloat()) else position.animateTo(target.toFloat(), FolioMotion.spring(.78f to 520f))
                    }
                },
                onDragCancel = { dragging = false; scope.launch { position.animateTo(current.toFloat(), FolioMotion.spring(FolioMotion.Quick)) } },
            ) { change, dy ->
                change.consume()
                travel += dy
                val h = size.height.toFloat().coerceAtLeast(1f)
                var p = current - travel / h
                // Rubber band past either end.
                if (p < 0f) p *= .3f
                if (p > pages.size - 1) p = (pages.size - 1) + (p - (pages.size - 1)) * .3f
                scope.launch { position.snapTo(p) }
            }
        })) { measurables, constraints ->
        val pageCount = pages.size
        val first = measurables.first().measure(constraints.copy(minHeight = 0))
        val w = first.width; val h = first.height
        val fixed = Constraints.fixed(w, h)
        val rest = measurables.subList(1, pageCount).map { it.measure(fixed) }
        val dotsPlaceable = if (measurables.size > pageCount) measurables[pageCount].measure(Constraints()) else null
        layout(w, h) {
            first.place(0, 0)
            rest.forEach { it.place(0, 0) }
            dotsPlaceable?.place(w - dotsPlaceable.width - 3.dp.roundToPx(), (h - dotsPlaceable.height) / 2)
        }
    }
}

@Composable
private fun MediaPage(media: IslandActivity.Media, ink: Color, detailSize: TextUnit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val art = media.art ?: media.icon
        if (art != null) Image(remember(art) { art.asImageBitmap() }, media.title, Modifier.size(30.dp).clip(RoundedCornerShape(FolioRadius.CONTROL.dp))
            .clickable { IslandListenerService.open(context, media) }, contentScale = ContentScale.Crop)
        Text(media.title, color = ink, fontSize = detailSize, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Clip, modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 900, velocity = 18.dp),
            textAlign = TextAlign.Center)
        Row(verticalAlignment = Alignment.CenterVertically) {
            MiniButton(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, ink, 22.dp) {
                ModMedia.send(context, media, ModMedia.Action.PLAY_PAUSE)
            }
            if (media.canSkipNext) MiniButton(Icons.Rounded.SkipNext, ink, 22.dp) { ModMedia.send(context, media, ModMedia.Action.NEXT) }
        }
    }
}

@Composable
private fun MiniButton(icon: androidx.compose.ui.graphics.vector.ImageVector, ink: Color, size: Dp, onClick: () -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(Modifier.size(size).clip(CircleShape).clickable { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick); onClick() },
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(size * .78f))
    }
}

@Composable
private fun EventPage(event: UpNextEvent, ink: Color, timeSize: TextUnit, detailSize: TextUnit) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val zone = java.time.ZoneId.systemDefault()
    val begin = java.time.Instant.ofEpochMilli(event.begin).atZone(zone)
    val today = java.time.LocalDate.now(zone)
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val time = when {
        event.allDay -> androidx.compose.ui.res.stringResource(R.string.all_day)
        event.begin <= now -> androidx.compose.ui.res.stringResource(R.string.nc_section_now)
        else -> begin.format(java.time.format.DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm"))
    }
    val day = when (begin.toLocalDate()) {
        today -> null
        else -> begin.format(java.time.format.DateTimeFormatter.ofPattern("EEE"))
    }
    val accent = event.color?.let { Color(it).copy(alpha = 1f) } ?: ink
    Column(Modifier.fillMaxWidth().clickable { UpNext.openEvent(context, event) }.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(Icons.Rounded.Event, null, tint = accent, modifier = Modifier.size(16.dp))
        Text(time, color = ink, fontSize = (timeSize.value * .86f).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Clip, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
        day?.let { Text(it, color = ink.copy(alpha = .7f), fontSize = detailSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip) }
        Text(event.title, color = ink, fontSize = detailSize, lineHeight = (detailSize.value * 1.2f).sp, fontWeight = FontWeight.Medium,
            maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EmptyPage(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, ink: Color, detailSize: TextUnit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = ink.copy(alpha = .55f), modifier = Modifier.size(20.dp))
        Text(text, color = ink.copy(alpha = .7f), fontSize = detailSize, lineHeight = (detailSize.value * 1.2f).sp, maxLines = 3,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
