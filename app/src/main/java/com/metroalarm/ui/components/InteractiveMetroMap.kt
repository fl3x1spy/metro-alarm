package com.metroalarm.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metroalarm.R
import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.domain.model.MetroCityPack
import com.metroalarm.domain.model.RoutePlan
import com.metroalarm.domain.model.SavedRoutePreset
import com.metroalarm.domain.model.Station
import com.metroalarm.domain.model.WaterPathSpec
import com.metroalarm.ui.MapSelectionHint
import com.metroalarm.ui.MapViewportState
import com.metroalarm.ui.theme.MetroTheme
import com.metroalarm.ui.theme.contrastContentColorFor
import com.metroalarm.ui.theme.parseLineColor
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private data class LabelCacheKey(
    val stationId: String,
    val scaleBucket: Int,
    val highlight: Boolean,
    val dimmed: Boolean,
    val closed: Boolean,
    val textArgb: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InteractiveMetroMap(
    modifier: Modifier = Modifier,
    pack: MetroCityPack,
    originStation: Station?,
    destinationStation: Station?,
    computedPlan: RoutePlan?,
    alternativePlans: List<RoutePlan> = emptyList(),
    selectedPlanIndex: Int = 0,
    favoriteRoutes: List<SavedRoutePreset> = emptyList(),
    viewportState: MapViewportState = MapViewportState(),
    onViewportChanged: (MapViewportState) -> Unit = {},
    selectionHint: MapSelectionHint? = null,
    onClearSelectionHint: () -> Unit = {},
    focusOriginNonce: Int = 0,
    openFavoritesSheetNonce: Int = 0,
    isDetectingLocation: Boolean = false,
    readinessIssuesCount: Int = 0,
    onOpenReadinessSettings: () -> Unit = {},
    onSelectPlan: (Int) -> Unit = {},
    previewRouteFromOrigin: (Station) -> RoutePlan?,
    onSelectOrigin: (String) -> Unit,
    onSelectDestination: (String) -> Unit,
    onSwapStations: () -> Unit,
    onStartRide: () -> Unit,
    onDetectNearestStation: (() -> Unit)? = null,
    onToggleStationClosed: ((String) -> Unit)? = null,
    onSaveFavorite: (() -> Unit)? = null,
    onApplyFavorite: ((SavedRoutePreset) -> Unit)? = null,
    onDeleteFavorite: ((Long) -> Unit)? = null,
    onOpenRouteSettings: (() -> Unit)? = null
) {
    val ext = MetroTheme.extended
    val selectedRingColor = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    val linesById = remember(pack) { pack.lines.associateBy { it.id } }
    val stationsById = remember(pack) { pack.stations.associateBy { it.id } }
    val useSchematic = remember(pack) {
        pack.stations.isNotEmpty() && pack.stations.all { it.mapX != null && it.mapY != null }
    }

    val transferNeighbors = remember(pack) {
        val map = HashMap<String, MutableList<Station>>()
        for (tr in pack.transfers) {
            val a = stationsById[tr.stationAId]
            val b = stationsById[tr.stationBId]
            if (a != null && b != null) {
                map.getOrPut(a.id) { mutableListOf() }.add(b)
                map.getOrPut(b.id) { mutableListOf() }.add(a)
            }
        }
        map
    }

    // Конечные станции линий для номерных бейджей (без хардкода под конкретные города/станции).
    val lineTermini = remember(pack) {
        val degree = HashMap<String, Int>()
        val neighborOffset = HashMap<String, Pair<Float, Float>>()
        for (e in pack.edges) {
            degree[e.fromStationId] = (degree[e.fromStationId] ?: 0) + 1
            degree[e.toStationId] = (degree[e.toStationId] ?: 0) + 1
            val eBendX = e.bendX
            val eBendY = e.bendY
            if (eBendX != null && eBendY != null) {
                neighborOffset[e.fromStationId] = eBendX to eBendY
                neighborOffset[e.toStationId] = eBendX to eBendY
            } else {
                stationsById[e.toStationId]?.let { s ->
                    val sX = s.mapX
                    val sY = s.mapY
                    if (sX != null && sY != null) neighborOffset[e.fromStationId] = sX to sY
                }
                stationsById[e.fromStationId]?.let { s ->
                    val sX = s.mapX
                    val sY = s.mapY
                    if (sX != null && sY != null) neighborOffset[e.toStationId] = sX to sY
                }
            }
        }
        pack.stations.mapNotNull { st ->
            if (degree[st.id] == 1 && st.id !in transferNeighbors) {
                val adjPos = neighborOffset[st.id]
                val line = linesById[st.lineId]
                if (adjPos != null && line != null) Triple(st, adjPos, line) else null
            } else null
        }
    }

    // Группы совпадающих по координатам станций (например, Владимирская / Достоевская).
    val overlappingGroups = remember(pack, useSchematic) {
        val groups = HashMap<String, List<Station>>()
        if (useSchematic) {
            val byKey = pack.stations.filter { it.mapX != null && it.mapY != null }
                .groupBy { st ->
                    val gx = (st.mapX!! * 1000f).toInt()
                    val gy = (st.mapY!! * 1000f).toInt()
                    gx to gy
                }
            byKey.values.filter { it.size >= 2 }.forEach { list ->
                list.forEach { st -> groups[st.id] = list }
            }
        }
        groups
    }

    val directedRouteEdges = remember(computedPlan) {
        computedPlan?.legs?.flatMap { it.edges }.orEmpty()
    }
    val routeEdgesSet = remember(directedRouteEdges) {
        val set = HashSet<Pair<String, String>>()
        directedRouteEdges.forEach { edge ->
            set.add(edge.fromStationId to edge.toStationId)
            set.add(edge.toStationId to edge.fromStationId)
        }
        set
    }
    val routeStationIds = remember(computedPlan) {
        computedPlan?.legs?.flatMap { it.stations }?.map { it.id }?.toSet().orEmpty()
    }

    var scale by remember(pack.id) { mutableFloatStateOf(viewportState.scale.coerceIn(0.95f, 3.8f)) }
    var offset by remember(pack.id) { mutableStateOf(Offset(viewportState.offsetX, viewportState.offsetY)) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var tappedStationId by rememberSaveable(pack.id) { mutableStateOf<String?>(null) }
    var tappedCandidateIds by rememberSaveable(pack.id) { mutableStateOf<List<String>>(emptyList()) }
    var pickingForOrigin by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var legendExpanded by rememberSaveable { mutableStateOf(true) }
    var highlightedLineId by rememberSaveable(pack.id) { mutableStateOf<String?>(null) }
    var showFavoritesSheet by rememberSaveable { mutableStateOf(false) }
    var showCardMenu by remember { mutableStateOf(false) }

    val tappedStation = tappedStationId?.let { stationsById[it] }
    val tappedCandidates = remember(tappedCandidateIds, stationsById) {
        tappedCandidateIds.mapNotNull { stationsById[it] }
    }

    val textMeasurer = rememberTextMeasurer()
    val layoutCache = remember(pack.id) { HashMap<LabelCacheKey, TextLayoutResult>() }
    val canvasPadPx = with(density) { 24.dp.toPx() }
    val tapRadiusPx = with(density) { 26.dp.toPx() }

    val geoBounds = remember(pack) {
        val lats = pack.stations.mapNotNull { it.lat }
        val lons = pack.stations.mapNotNull { it.lon }
        if (lats.isEmpty() || lons.isEmpty()) {
            MapBounds(59.82f, 60.08f, 30.20f, 30.52f)
        } else {
            MapBounds(
                minLat = lats.min().toFloat(),
                maxLat = lats.max().toFloat(),
                minLon = lons.min().toFloat(),
                maxLon = lons.max().toFloat()
            )
        }
    }

    val favoriteStationIds = remember(favoriteRoutes) {
        favoriteRoutes.flatMap { listOf(it.originStationId, it.destinationStationId) }.toSet()
    }

    // Системная кнопка «Назад» сначала закрывает карточку станции (NAV-03).
    BackHandler(enabled = tappedStationId != null) {
        tappedStationId = null
        tappedCandidateIds = emptyList()
    }

    fun clampOffset(candidate: Offset, targetScale: Float): Offset {
        val w = canvasSize.width.toFloat().coerceAtLeast(100f)
        val h = canvasSize.height.toFloat().coerceAtLeast(100f)
        val side = min(w, h)
        val maxPanX = (side * 0.48f * targetScale).coerceAtLeast(60f)
        val maxPanY = (side * 0.48f * targetScale).coerceAtLeast(60f)
        return Offset(
            x = candidate.x.coerceIn(-maxPanX, maxPanX),
            y = candidate.y.coerceIn(-maxPanY, maxPanY)
        )
    }

    fun updateViewport(nextScale: Float, nextOffset: Offset) {
        val clampedS = nextScale.coerceIn(0.95f, 3.8f)
        val clampedO = clampOffset(nextOffset, clampedS)
        scale = clampedS
        offset = clampedO
        onViewportChanged(MapViewportState(clampedS, clampedO.x, clampedO.y))
    }

    fun toBaseOffset(nx: Float, ny: Float): Offset {
        val w = canvasSize.width.toFloat().coerceAtLeast(1f)
        val h = canvasSize.height.toFloat().coerceAtLeast(1f)
        val side = min(w - canvasPadPx * 2, h - canvasPadPx * 2).coerceAtLeast(100f)
        val left = (w - side) / 2f
        val top = (h - side) / 2f
        return Offset(left + nx * side, top + ny * side)
    }

    fun toScreenOffset(nx: Float, ny: Float): Offset {
        val w = canvasSize.width.toFloat().coerceAtLeast(1f)
        val h = canvasSize.height.toFloat().coerceAtLeast(1f)
        val base = toBaseOffset(nx, ny)
        val center = Offset(w / 2f, h / 2f)
        return (base - center) * scale + center + offset
    }

    fun stationNormalizedPos(station: Station): Pair<Float, Float>? {
        if (useSchematic) {
            val mx = station.mapX ?: return null
            val my = station.mapY ?: return null
            return mx to my
        }
        val lat = station.lat?.toFloat() ?: return null
        val lon = station.lon?.toFloat() ?: return null
        val nx = (lon - geoBounds.minLon) / (geoBounds.maxLon - geoBounds.minLon).coerceAtLeast(0.01f)
        val ny = 1f - (lat - geoBounds.minLat) / (geoBounds.maxLat - geoBounds.minLat).coerceAtLeast(0.01f)
        return nx to ny
    }

    fun stationScreenPos(station: Station): Offset? {
        val norm = stationNormalizedPos(station) ?: return null
        return toScreenOffset(norm.first, norm.second)
    }

    fun focusOnStation(station: Station, targetScale: Float = 1.8f) {
        val norm = stationNormalizedPos(station) ?: return
        val w = canvasSize.width.toFloat().coerceAtLeast(100f)
        val h = canvasSize.height.toFloat().coerceAtLeast(100f)
        val base = toBaseOffset(norm.first, norm.second)
        val center = Offset(w / 2f, h / 2f)
        val nextOffset = -((base - center) * targetScale)
        updateViewport(targetScale, nextOffset)
    }

    LaunchedEffect(focusOriginNonce) {
        if (focusOriginNonce > 0 && originStation != null && canvasSize.width > 1) {
            focusOnStation(originStation, targetScale = scale.coerceAtLeast(1.75f))
        }
    }

    LaunchedEffect(openFavoritesSheetNonce) {
        if (openFavoritesSheetNonce > 0) {
            showFavoritesSheet = true
        }
    }

    val canvasSemanticsText = stringResource(R.string.map_canvas_semantics)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ext.mapBackground)
    ) {
        // Компактная сворачиваемая легенда линий с фильтрацией/подсветкой по тапу (STR-06)
        Surface(color = ext.mapPanelSurface, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        pack.lines.forEach { line ->
                            val lineColor = parseLineColor(line.colorHex)
                            val isSelected = highlightedLineId == line.id
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) lineColor.copy(alpha = 0.25f)
                                        else ext.mapPillSurface
                                    )
                                    .then(
                                        if (isSelected) Modifier.border(1.dp, lineColor, RoundedCornerShape(12.dp))
                                        else Modifier
                                    )
                                    .clickable(role = Role.Button) {
                                        highlightedLineId = if (isSelected) null else line.id
                                    }
                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(lineColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = line.number,
                                        color = contrastContentColorFor(lineColor),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (legendExpanded) {
                                    Text(
                                        text = line.name,
                                        color = ext.mapLabelText,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    IconButton(
                        onClick = { legendExpanded = !legendExpanded },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (legendExpanded) Icons.Default.UnfoldLess else Icons.Default.UnfoldMore,
                            contentDescription = if (legendExpanded) "Свернуть легенду" else "Развернуть легенду",
                            tint = ext.mapLabelDimmed,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (selectionHint != null || readinessIssuesCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selectionHint != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (selectionHint == MapSelectionHint.ORIGIN) "Выберите станцию отправления"
                                        else "Выберите станцию назначения",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Скрыть подсказку",
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { onClearSelectionHint() }
                                    )
                                }
                            }
                        }
                        if (readinessIssuesCount > 0) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.clickable(role = Role.Button) { onOpenReadinessSettings() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Разрешения ($readinessIssuesCount)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Интерактивный Canvas со всплывающими оверлеями (максимальная площадь схемы, STR-06)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { canvasSize = it }
                .semantics { contentDescription = canvasSemanticsText }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        updateViewport(scale * zoom, offset + pan)
                    }
                }
                .pointerInput(pack, scale, offset, canvasSize, tapRadiusPx) {
                    detectTapGestures(
                        onDoubleTap = { tap ->
                            if (scale < 1.6f) {
                                val nextScale = 2.0f
                                val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
                                val nextOffset = (center - tap) * (nextScale / scale - 1f) + offset
                                updateViewport(nextScale, nextOffset)
                            } else {
                                updateViewport(1.0f, Offset.Zero)
                            }
                        },
                        onTap = { tap ->
                            // Собираем ВСЕ станции в радиусе 26.dp.toPx() (решает выбор Владимирской/Достоевской, UX-02).
                            val candidates = pack.stations.mapNotNull { st ->
                                val pos = stationScreenPos(st) ?: return@mapNotNull null
                                val d = hypot(pos.x - tap.x, pos.y - tap.y)
                                if (d <= tapRadiusPx) st to d else null
                            }.sortedWith(compareBy({ it.second }, { it.first.name }))
                                .map { it.first }

                            val best = candidates.firstOrNull()
                            if (best != null) {
                                // Также добавляем совпадающие по координатам станции узла.
                                val overlap = overlappingGroups[best.id].orEmpty()
                                val merged = (candidates + overlap).distinctBy { it.id }
                                tappedStationId = best.id
                                tappedCandidateIds = merged.map { it.id }
                            } else {
                                tappedStationId = null
                                tappedCandidateIds = emptyList()
                            }
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val hasActiveRoute = routeStationIds.isNotEmpty()
                val hasLineFilter = highlightedLineId != null
                val scaleFactor = scale.coerceIn(0.85f, 1.8f)

                val baseEdgeStroke = 2.6.dp.toPx() * scaleFactor
                val activeEdgeStroke = 4.2.dp.toPx() * scaleFactor
                val glowStroke = 8.5.dp.toPx() * scaleFactor
                val transferStroke = 2.4.dp.toPx() * scaleFactor
                val transferActiveStroke = 3.6.dp.toPx() * scaleFactor
                val stationRadius = 2.3.dp.toPx() * scaleFactor.coerceAtMost(1.45f)
                val transferRadius = 3.0.dp.toPx() * scaleFactor.coerceAtMost(1.45f)
                val routeRadius = 3.2.dp.toPx() * scaleFactor.coerceAtMost(1.45f)
                val selectedRadius = 4.8.dp.toPx() * scaleFactor.coerceAtMost(1.35f)
                val badgeRadius = 6.8.dp.toPx()
                val badgeOffsetPx = 15.dp.toPx()
                val pinRadius = 7.5.dp.toPx()
                val pinOffsetX = (-8).dp.toPx()
                val pinOffsetY = (-13).dp.toPx()
                val outdoorDash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f)
                val closedDash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f)

                // 0. Водоёмы из данных пакета города (VIS-06, без хардкода СПб)
                if (useSchematic && pack.waterPolygons.isNotEmpty()) {
                    drawWaterPolygons(pack.waterPolygons, ext.mapWater, ::toScreenOffset)
                }

                // 1. Все обычные перегоны
                for (edge in pack.edges) {
                    val from = stationsById[edge.fromStationId] ?: continue
                    val to = stationsById[edge.toStationId] ?: continue
                    val p1 = stationScreenPos(from) ?: continue
                    val p2 = stationScreenPos(to) ?: continue
                    if ((from.id to to.id) in routeEdgesSet) continue

                    val color = parseLineColor(linesById[from.lineId]?.colorHex ?: "#4DA3FF")
                    val lineMatch = highlightedLineId == null || from.lineId == highlightedLineId
                    val alpha = when {
                        !lineMatch -> 0.25f
                        hasActiveRoute -> 0.45f
                        else -> 0.92f
                    }
                    val bendX = edge.bendX
                    val bendY = edge.bendY
                    val bend = if (useSchematic && bendX != null && bendY != null) {
                        toScreenOffset(bendX, bendY)
                    } else null

                    if (edge.isOutdoor) {
                        drawEdgePath(
                            p1, p2, bend,
                            color.copy(alpha = alpha * 0.55f),
                            strokeWidth = baseEdgeStroke + 2.dp.toPx(),
                            pathEffect = outdoorDash
                        )
                    }
                    drawEdgePath(p1, p2, bend, color.copy(alpha = alpha), strokeWidth = baseEdgeStroke)
                }

                // 2. Пересадки
                for (tr in pack.transfers) {
                    val a = stationsById[tr.stationAId] ?: continue
                    val b = stationsById[tr.stationBId] ?: continue
                    val p1 = stationScreenPos(a) ?: continue
                    val p2 = stationScreenPos(b) ?: continue
                    val inRoute = a.id in routeStationIds && b.id in routeStationIds
                    val alpha = if (hasActiveRoute && !inRoute) 0.45f else 0.92f
                    drawLine(
                        color = ext.mapTransferBridge.copy(alpha = alpha),
                        start = p1,
                        end = p2,
                        strokeWidth = if (inRoute) transferActiveStroke else transferStroke,
                        cap = StrokeCap.Round
                    )
                }

                // 3. Подсветка активного маршрута (пунктир через закрытые станции + стрелки направления, VIS-07)
                for (dirEdge in directedRouteEdges) {
                    val from = stationsById[dirEdge.fromStationId] ?: continue
                    val to = stationsById[dirEdge.toStationId] ?: continue
                    val p1 = stationScreenPos(from) ?: continue
                    val p2 = stationScreenPos(to) ?: continue
                    val rawEdge = pack.edges.firstOrNull {
                        (it.fromStationId == from.id && it.toStationId == to.id) ||
                            (it.fromStationId == to.id && it.toStationId == from.id)
                    }
                    val rawBendX = rawEdge?.bendX
                    val rawBendY = rawEdge?.bendY
                    val bend = if (useSchematic && rawBendX != null && rawBendY != null) {
                        toScreenOffset(rawBendX, rawBendY)
                    } else null
                    val color = parseLineColor(linesById[from.lineId]?.colorHex ?: "#4DA3FF")
                    val crossesClosed = from.isClosedForRepair || to.isClosedForRepair

                    drawEdgePath(p1, p2, bend, color.copy(alpha = 0.28f), strokeWidth = glowStroke)
                    drawEdgePath(
                        p1, p2, bend, color,
                        strokeWidth = activeEdgeStroke,
                        pathEffect = if (crossesClosed) closedDash else null
                    )

                    // Направленный шеврон хода движения по длинному перегону
                    val segMid = bend ?: Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
                    val dirVec = if (bend != null) p2 - p1 else p2 - p1
                    if (hypot(dirVec.x, dirVec.y) >= 18.dp.toPx()) {
                        drawDirectionChevron(
                            center = segMid,
                            angleRad = atan2(dirVec.y, dirVec.x),
                            sizePx = 3.2.dp.toPx(),
                            color = contrastContentColorFor(color)
                        )
                    }
                }

                // 4. Номерные кружочки линий на конечных (геометрический выбор стороны без хардкода, VIS-06)
                for ((term, adjCoords, line) in lineTermini) {
                    val pTerm = stationScreenPos(term) ?: continue
                    val pAdj = toScreenOffset(adjCoords.first, adjCoords.second)
                    val dx = pTerm.x - pAdj.x
                    val dy = pTerm.y - pAdj.y
                    val len = hypot(dx, dy).coerceAtLeast(1f)
                    var ux = dx / len
                    var uy = dy / len

                    // Если бейдж попадает на сторону подписи, сдвигаем перпендикулярно к свободной стороне.
                    val labelConflictsLeft = term.labelPos.contains("LEFT") && ux < -0.5f
                    val labelConflictsRight = term.labelPos.contains("RIGHT") && ux > 0.5f
                    if (labelConflictsLeft || labelConflictsRight) {
                        val tmp = ux
                        ux = -uy
                        uy = tmp
                    }
                    val badgeCenter = Offset(pTerm.x + ux * badgeOffsetPx, pTerm.y + uy * badgeOffsetPx)
                    val badgeColor = parseLineColor(line.colorHex)
                    drawCircle(color = badgeColor, radius = badgeRadius, center = badgeCenter)
                    val numLayout = textMeasurer.measure(
                        text = line.number,
                        style = TextStyle(
                            color = contrastContentColorFor(badgeColor),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    drawText(
                        numLayout,
                        topLeft = Offset(
                            badgeCenter.x - numLayout.size.width / 2f,
                            badgeCenter.y - numLayout.size.height / 2f
                        )
                    )
                }

                // Собираем AABB пинов А/Б, чтобы подписи не перекрывались с ними (VIS-04).
                val placedRects = ArrayList<Rect>(pack.stations.size + 4)

                // 5. Точки станций + пины А/Б
                val drawnOverlapCoords = HashSet<Pair<Int, Int>>()
                for (st in pack.stations) {
                    val pos = stationScreenPos(st) ?: continue
                    val lineColor = parseLineColor(linesById[st.lineId]?.colorHex ?: "#4DA3FF")
                    val isOrigin = st.id == originStation?.id
                    val isDest = st.id == destinationStation?.id
                    val isTapped = st.id == tappedStation?.id
                    val inRoute = st.id in routeStationIds
                    val isTransfer = st.id in transferNeighbors
                    val lineMatch = highlightedLineId == null || st.lineId == highlightedLineId
                    val alpha = when {
                        isTapped || isOrigin || isDest || inRoute -> 1f
                        !lineMatch -> 0.35f
                        hasActiveRoute -> 0.55f
                        else -> 1f
                    }

                    val radius = when {
                        isOrigin || isDest || isTapped -> selectedRadius
                        inRoute -> routeRadius
                        isTransfer -> transferRadius
                        else -> stationRadius
                    }

                    // Двойное/разделённое кольцо для совпадающих пересадочных узлов (Владимирская/Достоевская, VIS-07)
                    val overlap = overlappingGroups[st.id]
                    val stMapX = st.mapX
                    val stMapY = st.mapY
                    if (overlap != null && stMapX != null && stMapY != null) {
                        val key = (stMapX * 1000f).toInt() to (stMapY * 1000f).toInt()
                        if (drawnOverlapCoords.add(key) && overlap.size >= 2) {
                            val c1 = parseLineColor(linesById[overlap[0].lineId]?.colorHex ?: "#4DA3FF")
                            val c2 = parseLineColor(linesById[overlap[1].lineId]?.colorHex ?: "#4DA3FF")
                            val outerR = radius + 2.2.dp.toPx()
                            val arcStroke = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Butt)
                            drawArc(
                                color = c1.copy(alpha = alpha),
                                startAngle = 90f,
                                sweepAngle = 180f,
                                useCenter = false,
                                topLeft = Offset(pos.x - outerR, pos.y - outerR),
                                size = Size(outerR * 2, outerR * 2),
                                style = arcStroke
                            )
                            drawArc(
                                color = c2.copy(alpha = alpha),
                                startAngle = -90f,
                                sweepAngle = 180f,
                                useCenter = false,
                                topLeft = Offset(pos.x - outerR, pos.y - outerR),
                                size = Size(outerR * 2, outerR * 2),
                                style = arcStroke
                            )
                        }
                    }

                    if (st.isOutdoor && !isOrigin && !isDest) {
                        drawCircle(
                            color = lineColor.copy(alpha = alpha * 0.7f),
                            radius = radius + 2.0.dp.toPx(),
                            center = pos,
                            style = Stroke(width = 1.dp.toPx(), pathEffect = outdoorDash)
                        )
                    }

                    drawCircle(
                        color = when {
                            isOrigin -> ext.mapOriginPin
                            isDest -> ext.mapDestinationPin
                            st.isClosedForRepair -> ext.mapClosedStation
                            else -> Color.White.copy(alpha = alpha)
                        },
                        radius = radius,
                        center = pos
                    )
                    drawCircle(
                        color = if (isTapped) selectedRingColor else ext.mapStationStroke,
                        radius = radius + 0.8.dp.toPx(),
                        center = pos,
                        style = Stroke(width = if (isOrigin || isDest || isTapped) 1.6.dp.toPx() else 0.9.dp.toPx())
                    )

                    if (st.isClosedForRepair) {
                        val r = 2.4.dp.toPx()
                        drawLine(Color.White, Offset(pos.x - r, pos.y - r), Offset(pos.x + r, pos.y + r), strokeWidth = 1.4.dp.toPx())
                        drawLine(Color.White, Offset(pos.x - r, pos.y + r), Offset(pos.x + r, pos.y - r), strokeWidth = 1.4.dp.toPx())
                    }

                    if (isOrigin || isDest) {
                        val pinText = if (isOrigin) "А" else "Б"
                        val pinColor = if (isOrigin) ext.mapOriginPin else ext.mapDestinationPin
                        val pinCenter = Offset(pos.x + pinOffsetX, pos.y + pinOffsetY)
                        drawCircle(color = pinColor, radius = pinRadius, center = pinCenter)
                        val pinLayout = textMeasurer.measure(
                            text = pinText,
                            style = TextStyle(color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                        )
                        drawText(
                            pinLayout,
                            topLeft = Offset(
                                pinCenter.x - pinLayout.size.width / 2f,
                                pinCenter.y - pinLayout.size.height / 2f
                            )
                        )
                        placedRects.add(
                            Rect(
                                pinCenter.x - pinRadius,
                                pinCenter.y - pinRadius,
                                pinCenter.x + pinRadius,
                                pinCenter.y + pinRadius
                            )
                        )
                    }
                }

                // 6. Подписи станций с приоритетом выбранных/пересадочных и жадным AABB-детектором коллизий (VIS-04)
                val sortedStations = pack.stations.sortedBy { st ->
                    when {
                        st.id == originStation?.id || st.id == destinationStation?.id || st.id == tappedStation?.id -> 0
                        st.id in routeStationIds -> 1
                        st.id in transferNeighbors -> 2
                        else -> 3
                    }
                }
                val scaleBucket = (scale * 5f).toInt()
                val labelGapPx = 5.dp.toPx()
                val padHaloX = 2.dp.toPx()
                val padHaloY = 1.dp.toPx()

                for (st in sortedStations) {
                    val pos = stationScreenPos(st) ?: continue
                    val isOrigin = st.id == originStation?.id
                    val isDest = st.id == destinationStation?.id
                    val isTapped = st.id == tappedStation?.id
                    val inRoute = st.id in routeStationIds
                    val isTransfer = st.id in transferNeighbors
                    val lineMatch = highlightedLineId == null || st.lineId == highlightedLineId
                    val highlight = isOrigin || isDest || isTapped || inRoute
                    val dimmed = (hasActiveRoute && !inRoute && !isTapped) || (hasLineFilter && !lineMatch)

                    val textColor = when {
                        st.isClosedForRepair -> ext.mapClosedStation
                        highlight -> ext.mapLabelText
                        dimmed -> ext.mapLabelDimmed.copy(alpha = 0.58f)
                        else -> ext.mapLabelText
                    }

                    val fontSize = (7.6f * scale.coerceIn(0.95f, 1.65f)).sp
                    val cacheKey = LabelCacheKey(
                        stationId = st.id,
                        scaleBucket = scaleBucket,
                        highlight = highlight,
                        dimmed = dimmed,
                        closed = st.isClosedForRepair,
                        textArgb = textColor.hashCode()
                    )
                    val layout = layoutCache.getOrPut(cacheKey) {
                        textMeasurer.measure(
                            text = autoWrapStationName(st.name),
                            style = TextStyle(
                                color = textColor,
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.05f,
                                fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
                                textDecoration = if (st.isClosedForRepair) TextDecoration.LineThrough else null
                            )
                        )
                    }

                    val tw = layout.size.width.toFloat()
                    val th = layout.size.height.toFloat()

                    val preferredTopLeft = computeLabelTopLeft(st.labelPos, pos, tw, th, labelGapPx)
                    val preferredRect = Rect(
                        preferredTopLeft.x - padHaloX,
                        preferredTopLeft.y - padHaloY,
                        preferredTopLeft.x + tw + padHaloX,
                        preferredTopLeft.y + th + padHaloY
                    )

                    val finalTopLeft: Offset? = when {
                        placedRects.none { it.overlaps(preferredRect) } -> preferredTopLeft
                        else -> {
                            // Пробуем противоположную сторону (LEFT ↔ RIGHT, TOP ↔ BOTTOM)
                            val altPos = flipLabelPos(st.labelPos)
                            val altTopLeft = computeLabelTopLeft(altPos, pos, tw, th, labelGapPx)
                            val altRect = Rect(
                                altTopLeft.x - padHaloX,
                                altTopLeft.y - padHaloY,
                                altTopLeft.x + tw + padHaloX,
                                altTopLeft.y + th + padHaloY
                            )
                            when {
                                placedRects.none { it.overlaps(altRect) } -> altTopLeft
                                highlight || isTransfer || scale >= 1.45f -> preferredTopLeft
                                else -> null
                            }
                        }
                    }

                    if (finalTopLeft != null &&
                        finalTopLeft.x in -tw..(size.width + 20f) &&
                        finalTopLeft.y in -th..(size.height + 20f)
                    ) {
                        val rect = Rect(
                            finalTopLeft.x - padHaloX,
                            finalTopLeft.y - padHaloY,
                            finalTopLeft.x + tw + padHaloX,
                            finalTopLeft.y + th + padHaloY
                        )
                        placedRects.add(rect)
                        drawRoundRect(
                            color = if (highlight) ext.mapLabelHalo else ext.mapBackground.copy(alpha = 0.78f),
                            topLeft = Offset(rect.left, rect.top),
                            size = Size(rect.width, rect.height),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                        )
                        drawText(layout, topLeft = finalTopLeft)
                    }
                }
            }

            // Кнопки масштабирования и GPS 48.dp (UX-02)
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalIconButton(
                    onClick = { updateViewport(scale * 1.3f, offset) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Приблизить")
                }
                FilledTonalIconButton(
                    onClick = { updateViewport(scale / 1.3f, offset) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = "Отдалить")
                }
                FilledTonalIconButton(
                    onClick = { updateViewport(1.0f, Offset.Zero) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.CenterFocusStrong, contentDescription = "Сбросить масштаб")
                }
                if (onDetectNearestStation != null) {
                    FilledTonalIconButton(
                        onClick = onDetectNearestStation,
                        enabled = !isDetectingLocation,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (isDetectingLocation) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.MyLocation, contentDescription = "Ближайшая станция")
                        }
                    }
                }
            }

            // Плавающий ряд альтернативных маршрутов (когда не перекрыт карточкой станции, STR-06)
            if (alternativePlans.size > 1 && tappedStation == null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    alternativePlans.forEachIndexed { idx, alt ->
                        val altMins = (alt.totalEstimatedSec / 60).coerceAtLeast(1)
                        FilterChip(
                            selected = idx == selectedPlanIndex,
                            onClick = { onSelectPlan(idx) },
                            label = { Text("Вар. ${idx + 1}: ~$altMins м (${alt.transfersCount} пер.)") }
                        )
                    }
                }
            }

            // Всплывающая оверлей-карточка выбранной станции (не сжимает Canvas, STR-06, UX-02, UX-03)
            val activeTap = tappedStation
            if (activeTap != null) {
                val line = linesById[activeTap.lineId]
                val lineColor = parseLineColor(line?.colorHex ?: "#4DA3FF")
                val transfers = transferNeighbors[activeTap.id].orEmpty()
                val previewPlan = if (originStation != null && originStation.id != activeTap.id) {
                    previewRouteFromOrigin(activeTap)
                } else null

                Card(
                    colors = CardDefaults.cardColors(containerColor = ext.mapCardSurface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(10.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Переключатель совпадающих / близких станций узла (Владимирская | Достоевская, UX-02)
                        if (tappedCandidates.size >= 2) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                tappedCandidates.forEach { cand ->
                                    val cLine = linesById[cand.lineId]
                                    val cColor = parseLineColor(cLine?.colorHex ?: "#4DA3FF")
                                    FilterChip(
                                        selected = cand.id == activeTap.id,
                                        onClick = { tappedStationId = cand.id },
                                        leadingIcon = {
                                            Box(
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(cColor),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = cLine?.number ?: "",
                                                    color = contrastContentColorFor(cColor),
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        },
                                        label = { Text(cand.name, maxLines = 1) }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(lineColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = line?.number ?: "",
                                        color = contrastContentColorFor(lineColor),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = activeTap.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ext.mapLabelText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (activeTap.isOutdoor) {
                                            Surface(
                                                color = ext.successContainer,
                                                shape = RoundedCornerShape(4.dp)
                                            ) {
                                                Text(
                                                    text = "GPS",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ext.onSuccessContainer,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    val details = buildString {
                                        if (line != null) append(line.name)
                                        if (activeTap.isClosedForRepair) append(" • закрыта на ремонт")
                                        if (transfers.isNotEmpty()) {
                                            append(" • пересадка: ")
                                            append(transfers.joinToString(", ") {
                                                "Л${linesById[it.lineId]?.number ?: "?"}"
                                            })
                                        }
                                    }
                                    Text(
                                        text = details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (activeTap.isClosedForRepair) ext.mapClosedStation
                                        else ext.mapLabelDimmed,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (previewPlan != null) {
                                Text(
                                    text = "~${(previewPlan.totalEstimatedSec / 60).coerceAtLeast(1)} м",
                                    fontWeight = FontWeight.Bold,
                                    color = ext.success,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            if (onToggleStationClosed != null) {
                                Box {
                                    IconButton(
                                        onClick = { showCardMenu = true },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Действия со станцией")
                                    }
                                    DropdownMenu(
                                        expanded = showCardMenu,
                                        onDismissRequest = { showCardMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (activeTap.isClosedForRepair) "Открыть станцию"
                                                    else "Отметить закрытой на ремонт"
                                                )
                                            },
                                            onClick = {
                                                showCardMenu = false
                                                onToggleStationClosed(activeTap.id)
                                            }
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = {
                                    tappedStationId = null
                                    tappedCandidateIds = emptyList()
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Закрыть карточку")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onSelectOrigin(activeTap.id)
                                    if (destinationStation != null && destinationStation.id != activeTap.id) {
                                        tappedStationId = null
                                        tappedCandidateIds = emptyList()
                                    }
                                },
                                enabled = !activeTap.isClosedForRepair,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Отсюда (А)")
                            }
                            Button(
                                onClick = {
                                    onSelectDestination(activeTap.id)
                                    if (originStation != null && originStation.id != activeTap.id) {
                                        tappedStationId = null
                                        tappedCandidateIds = emptyList()
                                    }
                                },
                                enabled = !activeTap.isClosedForRepair,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Сюда (Б)")
                            }
                        }
                    }
                }
            }
        }

        // Компактный постоянный док снизу (STR-06, UX-02, UX-10)
        Surface(
            color = ext.mapPanelSurface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Строка пилюль А / Б + Swap (с minimumInteractiveComponentSize без сжатия на 360 dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StationPill(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(role = Role.Button) { pickingForOrigin = true },
                        dotColor = parseLineColor(originStation?.let { linesById[it.lineId]?.colorHex } ?: "#E53935"),
                        text = originStation?.name ?: "Откуда",
                        roleDescription = "Станция отправления: ${originStation?.name ?: "не выбрана"}",
                        bgColor = ext.mapPillSurface,
                        textColor = ext.mapLabelText
                    )
                    IconButton(
                        onClick = onSwapStations,
                        modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = "Поменять станции местами",
                            tint = ext.mapLabelText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    StationPill(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(role = Role.Button) { pickingForOrigin = false },
                        dotColor = parseLineColor(destinationStation?.let { linesById[it.lineId]?.colorHex } ?: "#2196F3"),
                        text = destinationStation?.name ?: "Куда",
                        roleDescription = "Станция назначения: ${destinationStation?.name ?: "не выбрана"}",
                        bgColor = ext.mapPillSurface,
                        textColor = ext.mapLabelText
                    )
                }

                // Сводка + Избранное + Настроить + Поехали
                if (computedPlan != null) {
                    val mins = (computedPlan.totalEstimatedSec / 60).coerceAtLeast(1)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "~$mins мин • ${pluralStringResource(R.plurals.stops_short, computedPlan.totalStops, computedPlan.totalStops)}",
                                fontWeight = FontWeight.Bold,
                                color = ext.success,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1
                            )
                            Text(
                                text = computedPlan.legs.joinToString(" → ") { "Л${it.line.number}" },
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mapLabelDimmed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (onSaveFavorite != null) {
                            IconButton(
                                onClick = onSaveFavorite,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    Icons.Default.StarBorder,
                                    contentDescription = "Сохранить в избранное",
                                    tint = ext.warning
                                )
                            }
                        }
                        if (favoriteRoutes.isNotEmpty() && onApplyFavorite != null) {
                            IconButton(
                                onClick = { showFavoritesSheet = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    Icons.Default.Star,
                                    contentDescription = "Избранные маршруты",
                                    tint = ext.warning
                                )
                            }
                        }
                        if (onOpenRouteSettings != null) {
                            IconButton(
                                onClick = onOpenRouteSettings,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = "Настройки маршрута")
                            }
                        }
                        Button(
                            onClick = onStartRide,
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Поехали")
                        }
                    }
                } else {
                    val emptyText = when {
                        originStation != null && destinationStation != null && originStation.id != destinationStation.id ->
                            stringResource(R.string.route_empty_closed)
                        else -> "Нажмите на станцию на схеме, чтобы выбрать маршрут"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = emptyText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (originStation != null && destinationStation != null && originStation.id != destinationStation.id) {
                                MaterialTheme.colorScheme.error
                            } else {
                                ext.mapLabelDimmed
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (favoriteRoutes.isNotEmpty() && onApplyFavorite != null) {
                            IconButton(onClick = { showFavoritesSheet = true }) {
                                Icon(Icons.Default.Star, contentDescription = "Избранные маршруты", tint = ext.warning)
                            }
                        }
                    }
                }
            }
        }
    }

    // Лист избранных маршрутов прямо поверх карты (STR-02)
    if (showFavoritesSheet && onApplyFavorite != null) {
        ModalBottomSheet(onDismissRequest = { showFavoritesSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Избранные маршруты",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (favoriteRoutes.isEmpty()) {
                    Text(
                        text = "Пока нет сохранённых маршрутов.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    favoriteRoutes.forEach { fav ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) {
                                        onApplyFavorite(fav)
                                        showFavoritesSheet = false
                                    }
                                    .padding(start = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Star,
                                    contentDescription = null,
                                    tint = ext.warning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = fav.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (onDeleteFavorite != null) {
                                    IconButton(
                                        onClick = { onDeleteFavorite(fav.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Удалить маршрут ${fav.title}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val pickerTarget = pickingForOrigin
    if (pickerTarget != null) {
        StationPickerDialog(
            title = if (pickerTarget) "Станция посадки" else "Станция выхода",
            stations = pack.stations,
            linesById = linesById,
            lines = pack.lines,
            currentOriginId = originStation?.id,
            currentDestinationId = destinationStation?.id,
            favoriteStationIds = favoriteStationIds,
            onDetectNearestStation = if (pickerTarget) onDetectNearestStation else null,
            onDismiss = { pickingForOrigin = null },
            onSelect = { st ->
                if (pickerTarget) onSelectOrigin(st.id) else onSelectDestination(st.id)
                pickingForOrigin = null
            }
        )
    }
}

@Composable
private fun StationPill(
    modifier: Modifier = Modifier,
    dotColor: Color,
    text: String,
    roleDescription: String,
    bgColor: Color,
    textColor: Color
) {
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .semantics {
                role = Role.Button
                contentDescription = roleDescription
            }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = text,
            color = textColor,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class MapBounds(
    val minLat: Float,
    val maxLat: Float,
    val minLon: Float,
    val maxLon: Float
)

private fun DrawScope.drawEdgePath(
    p1: Offset,
    p2: Offset,
    bend: Offset?,
    color: Color,
    strokeWidth: Float,
    pathEffect: PathEffect? = null
) {
    if (bend == null) {
        drawLine(
            color = color,
            start = p1,
            end = p2,
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
            pathEffect = pathEffect
        )
    } else {
        val path = Path().apply {
            moveTo(p1.x, p1.y)
            lineTo(bend.x, bend.y)
            lineTo(p2.x, p2.y)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = strokeWidth,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = pathEffect
            )
        )
    }
}

private fun DrawScope.drawDirectionChevron(
    center: Offset,
    angleRad: Float,
    sizePx: Float,
    color: Color
) {
    val back1 = angleRad + 2.45f
    val back2 = angleRad - 2.45f
    val tip = Offset(center.x + cos(angleRad) * sizePx, center.y + sin(angleRad) * sizePx)
    val wing1 = Offset(center.x + cos(back1) * sizePx, center.y + sin(back1) * sizePx)
    val wing2 = Offset(center.x + cos(back2) * sizePx, center.y + sin(back2) * sizePx)
    val path = Path().apply {
        moveTo(wing1.x, wing1.y)
        lineTo(tip.x, tip.y)
        lineTo(wing2.x, wing2.y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawWaterPolygons(
    waterPolygons: List<WaterPathSpec>,
    waterColor: Color,
    toScreen: (Float, Float) -> Offset
) {
    for (spec in waterPolygons) {
        if (spec.points.size < 2) continue
        val path = Path().apply {
            val first = toScreen(spec.points[0].x, spec.points[0].y)
            moveTo(first.x, first.y)
            for (i in 1 until spec.points.size) {
                val p = toScreen(spec.points[i].x, spec.points[i].y)
                lineTo(p.x, p.y)
            }
            if (spec.closed) close()
        }
        if (spec.closed) {
            drawPath(path = path, color = waterColor)
        } else {
            drawPath(
                path = path,
                color = waterColor,
                style = Stroke(
                    width = spec.strokeWidthDp.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

/**
 * Алгоритмический перенос длинных названий станций (поддерживает любые города и языки, VIS-06).
 */
private fun autoWrapStationName(name: String, maxSingleLineChars: Int = 14): String {
    val trimmed = name.trim()
    if (trimmed.length <= maxSingleLineChars || !trimmed.contains(' ')) return trimmed
    val mid = trimmed.length / 2
    val spaces = trimmed.mapIndexedNotNull { idx, c -> if (c == ' ') idx else null }
    val splitAt = spaces.minByOrNull { kotlin.math.abs(it - mid) } ?: return trimmed
    return trimmed.substring(0, splitAt) + "\n" + trimmed.substring(splitAt + 1)
}

private fun computeLabelTopLeft(
    labelPos: String,
    pos: Offset,
    tw: Float,
    th: Float,
    gap: Float
): Offset = when (labelPos) {
    "LEFT" -> Offset(pos.x - tw - gap, pos.y - th / 2f)
    "TOP" -> Offset(pos.x - tw / 2f, pos.y - th - gap)
    "BOTTOM" -> Offset(pos.x - tw / 2f, pos.y + gap)
    "TOP_LEFT" -> Offset(pos.x - tw - gap * 0.7f, pos.y - th - gap * 0.5f)
    "TOP_RIGHT" -> Offset(pos.x + gap * 0.8f, pos.y - th - gap * 0.5f)
    "BOTTOM_LEFT" -> Offset(pos.x - tw - gap * 0.7f, pos.y + gap * 0.5f)
    "BOTTOM_RIGHT" -> Offset(pos.x + gap * 0.8f, pos.y + gap * 0.5f)
    else -> Offset(pos.x + gap, pos.y - th / 2f)
}

private fun flipLabelPos(labelPos: String): String = when (labelPos) {
    "LEFT" -> "RIGHT"
    "RIGHT" -> "LEFT"
    "TOP" -> "BOTTOM"
    "BOTTOM" -> "TOP"
    "TOP_LEFT" -> "TOP_RIGHT"
    "TOP_RIGHT" -> "TOP_LEFT"
    "BOTTOM_LEFT" -> "BOTTOM_RIGHT"
    "BOTTOM_RIGHT" -> "BOTTOM_LEFT"
    else -> "LEFT"
}
