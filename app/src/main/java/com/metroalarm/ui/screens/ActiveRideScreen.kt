package com.metroalarm.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metroalarm.R
import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.domain.positioning.AlertStage
import com.metroalarm.domain.positioning.MotionPhase
import com.metroalarm.domain.positioning.PositionConfidence
import com.metroalarm.service.RideSessionState
import com.metroalarm.ui.theme.MetroTheme
import com.metroalarm.ui.theme.contrastContentColorFor
import com.metroalarm.ui.theme.parseLineColor
import kotlin.math.abs

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ActiveRideScreen(
    rideState: RideSessionState,
    developerModeEnabled: Boolean = false,
    onCorrectStation: (Int) -> Unit,
    onConfirmTransfer: () -> Unit,
    onOpenMap: () -> Unit = {},
    onStopRide: () -> Unit
) {
    val snap = rideState.snapshot
    var showStopConfirm by rememberSaveable { mutableStateOf(false) }
    var calibrationMode by rememberSaveable { mutableStateOf(developerModeEnabled) }
    var pendingCorrectionIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    if (showStopConfirm) {
        AlertDialog(
            onDismissRequest = { showStopConfirm = false },
            title = { Text(stringResource(R.string.ride_stop_dialog_title)) },
            text = { Text(stringResource(R.string.ride_stop_dialog_text)) },
            confirmButton = {
                Button(
                    onClick = {
                        showStopConfirm = false
                        onStopRide()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.ride_stop_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Явное состояние загрузки при snapshot == null (NAV-02), никогда не рисуем пустой экран.
    if (snap == null) {
        Scaffold { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.loading_tracking),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(24.dp))
                OutlinedButton(onClick = { showStopConfirm = true }) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ride_stop_button))
                }
            }
        }
        return
    }

    val ext = MetroTheme.extended
    val lineColor = parseLineColor(snap.leg.line.colorHex)
    val plan = rideState.plan
    val totalLegs = plan?.legs?.size ?: 1
    val totalStopsOnLeg = (snap.leg.stations.size - 1).coerceAtLeast(1)
    val legProgress = (snap.mostLikelyStationIndex.toFloat() / totalStopsOnLeg.toFloat()).coerceIn(0f, 1f)
    val isTransferExit = snap.leg.exitAction is LegExitAction.Transfer
    val transferAction = snap.leg.exitAction as? LegExitAction.Transfer

    pendingCorrectionIndex?.let { idx ->
        val stName = snap.leg.stations.getOrNull(idx)?.name ?: ""
        AlertDialog(
            onDismissRequest = { pendingCorrectionIndex = null },
            title = { Text("Уточнить позицию?") },
            text = { Text("Перенести отслеживание на станцию «$stName»? Это изменит расчёт будильника.") },
            confirmButton = {
                Button(onClick = {
                    pendingCorrectionIndex = null
                    onCorrectStation(idx)
                }) {
                    Text("Я здесь")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCorrectionIndex = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Уровень 1: Верхняя панель маршрута
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = if (rideState.isSimulating) ext.warningContainer
                            else MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (rideState.isSimulating) "Симуляция" else "Поездка",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (rideState.isSimulating) ext.onWarningContainer
                                else MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (totalLegs > 1) {
                            Text(
                                text = "Этап ${rideState.currentLegIndex + 1} из $totalLegs",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = "Линия ${snap.leg.line.number} • ${snap.leg.line.name}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    plan?.destination?.name?.let { finalDest ->
                        Text(
                            text = "Конечная: $finalDest",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenMap) {
                        Icon(Icons.Default.Map, contentDescription = "Открыть схему")
                    }
                    IconButton(onClick = { showStopConfirm = true }) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Остановить поездку",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Закреплённая карточка пересадки
            if (rideState.awaitingTransferConfirmation) {
                val transferColor = transferAction?.let { parseLineColor(it.targetLine.colorHex) }
                    ?: MaterialTheme.colorScheme.primary
                Card(
                    colors = CardDefaults.cardColors(containerColor = transferColor.copy(alpha = 0.16f)),
                    border = BorderStroke(1.5.dp, transferColor),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = transferColor)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Пересадка",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (transferAction != null) {
                            Text(
                                text = "Перейдите на «${transferAction.targetStation.name}» (Линия ${transferAction.targetLine.number} — ${transferAction.targetLine.name}).",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            transferAction.recommendedCarHint?.let { hint ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Train, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Совет по вагону: $hint",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "~${(transferAction.walkSec / 60).coerceAtLeast(1)} мин пешком",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (rideState.settings.autoContinueTransfer) {
                                Text(
                                    text = "Авто-переход включён: продолжу отслеживание сам, как только поезд тронется.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            onClick = onConfirmTransfer,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = transferColor,
                                contentColor = contrastContentColorFor(transferColor)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Я пересел, продолжить отслеживание")
                        }
                    }
                }
            }

            // Баннер раннего предупреждения (AlertStage.PRE_ALERT)
            if (snap.alertStage == AlertStage.PRE_ALERT && !rideState.awaitingTransferConfirmation) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ext.warningContainer),
                    border = BorderStroke(1.dp, ext.warning)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = ext.onWarningContainer
                        )
                        Text(
                            text = if (isTransferExit) "Приготовьтесь к пересадке на «${snap.leg.targetStation.name}»"
                            else "Приготовьтесь к выходу на «${snap.leg.targetStation.name}»",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ext.onWarningContainer
                        )
                    }
                }
            }

            // Уровень 2: Карточка следующего ключевого события («Пульс поездки»)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Сейчас",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = snap.currentStationName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = pluralStringResource(R.plurals.stops_short, snap.stopsRemaining, snap.stopsRemaining),
                                style = MaterialTheme.typography.headlineSmall,
                                color = lineColor,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "~${(snap.estimatedSecondsRemaining / 60).coerceAtLeast(0)} мин",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { legProgress },
                        color = lineColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )

                    val nextEventLabel = if (transferAction != null) {
                        "Пересадка на Л${transferAction.targetLine.number}: ${snap.leg.targetStation.name}"
                    } else {
                        "Выход: ${snap.leg.targetStation.name}"
                    }
                    Text(
                        text = nextEventLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )

                    val phaseLabel = when (snap.motionPhase) {
                        MotionPhase.AT_STATION -> "На платформе"
                        MotionPhase.ACCELERATING -> "Разгон поезда"
                        MotionPhase.CRUISING -> "В перегоне"
                        MotionPhase.BRAKING -> "Торможение перед станцией"
                        MotionPhase.TUNNEL_STOP -> "Краткая остановка в тоннеле"
                    }

                    val (confLabel, confBg, confFg) = when (snap.confidence) {
                        PositionConfidence.HIGH -> Triple("Точно", ext.successContainer, ext.onSuccessContainer)
                        PositionConfidence.MEDIUM -> Triple("Средне", ext.warningContainer, ext.onWarningContainer)
                        PositionConfidence.LOW -> Triple(
                            "По таймеру",
                            MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.colorScheme.onErrorContainer
                        )
                    }

                    val sourceLabel = humanizeAnchorSource(snap.lastAnchorSource)

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusChip(
                            text = phaseLabel,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        StatusChip(
                            text = confLabel,
                            containerColor = confBg,
                            contentColor = confFg
                        )
                        StatusChip(
                            text = sourceLabel,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (calibrationMode || developerModeEnabled) {
                        Text(
                            text = "Диагностика: отфильтровано бортовых Wi-Fi = ${snap.filteredOnboardApsCount}" +
                                (snap.lastAnchorSource?.let { " • источник = $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (calibrationMode) "Выберите станцию, где вы сейчас:"
                    else "Станции маршрута",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(
                    selected = calibrationMode,
                    onClick = { calibrationMode = !calibrationMode },
                    leadingIcon = {
                        Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Калибровка") }
                )
            }

            // Уровень 3: Вертикальный трек станций текущего плеча
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                itemsIndexed(snap.leg.stations) { idx, station ->
                    val prob = snap.probabilities.getOrElse(idx) { 0f }
                    val isPassed = idx < snap.mostLikelyStationIndex
                    val isCurrent = idx == snap.mostLikelyStationIndex
                    val isTarget = idx == snap.leg.stations.lastIndex
                    val stopsFromHere = (snap.leg.stations.lastIndex - idx).coerceAtLeast(0)

                    val stateDesc = buildString {
                        append(station.name)
                        when {
                            isCurrent -> append(", текущая станция")
                            isTarget && isTransferExit -> append(", станция пересадки")
                            isTarget -> append(", станция выхода")
                            isPassed -> append(", пройдена")
                            station.isClosedForRepair -> append(", без остановки")
                            else -> append(", осталось $stopsFromHere остановок")
                        }
                    }

                    val triggerCorrection = {
                        if (abs(idx - snap.mostLikelyStationIndex) >= 2) {
                            pendingCorrectionIndex = idx
                        } else {
                            onCorrectStation(idx)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (isPassed && !calibrationMode) 0.52f else 1f)
                            .combinedClickable(
                                onClick = {
                                    if (calibrationMode) {
                                        triggerCorrection()
                                    }
                                },
                                onLongClick = { triggerCorrection() },
                                onLongClickLabel = "Уточнить, что я здесь"
                            )
                            .semantics(mergeDescendants = true) {
                                stateDescription = stateDesc
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Вертикальная линия трека и узел станции
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(if (calibrationMode && prob > 0.02f) 56.dp else 44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            // Верхний отрезок
                            if (idx > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .width(4.dp)
                                        .height(22.dp)
                                        .background(if (isPassed || isCurrent) lineColor.copy(alpha = 0.55f) else lineColor)
                                )
                            }
                            // Нижний отрезок
                            if (idx < snap.leg.stations.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .width(4.dp)
                                        .height(22.dp)
                                        .background(if (isPassed) lineColor.copy(alpha = 0.4f) else lineColor)
                                )
                            }
                            // Кружок станции
                            Box(
                                modifier = Modifier
                                    .size(if (isCurrent || isTarget) 16.dp else 10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            station.isClosedForRepair -> ext.mapClosedStation
                                            isCurrent -> Color.White
                                            isTarget -> lineColor
                                            else -> MaterialTheme.colorScheme.surface
                                        }
                                    )
                                    .border(
                                        width = if (isCurrent) 3.dp else 2.dp,
                                        color = if (station.isClosedForRepair) ext.mapClosedStation else lineColor,
                                        shape = CircleShape
                                    )
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    when {
                                        isCurrent -> lineColor.copy(alpha = 0.14f)
                                        isTarget -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                        else -> Color.Transparent
                                    }
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = station.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isCurrent || isTarget) FontWeight.Bold else FontWeight.Normal,
                                        textDecoration = if (station.isClosedForRepair) TextDecoration.LineThrough else null,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isTarget) {
                                        Icon(
                                            imageVector = if (isTransferExit) Icons.Default.SwapHoriz else Icons.Default.Flag,
                                            contentDescription = null,
                                            tint = lineColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else if (station.isClosedForRepair) {
                                        Text(
                                            text = "без ост.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mapClosedStation
                                        )
                                    }
                                }

                                if (calibrationMode) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${(prob * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        TextButton(
                                            onClick = { triggerCorrection() },
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Text("Я здесь", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                            if (calibrationMode && prob > 0.02f) {
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { prob.coerceIn(0f, 1f) },
                                    color = lineColor,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private fun humanizeAnchorSource(raw: String?): String = when {
    raw == null -> "По таймеру перегона"
    raw.contains("wifi", ignoreCase = true) || raw.contains("cell", ignoreCase = true) || raw.contains("radio", ignoreCase = true) ->
        "По Wi-Fi/сотам станции"
    raw.contains("gps", ignoreCase = true) -> "По GPS"
    raw.contains("manual", ignoreCase = true) -> "Уточнено вручную"
    raw.contains("motion", ignoreCase = true) || raw.contains("accel", ignoreCase = true) -> "По движению поезда"
    raw.contains("baro", ignoreCase = true) -> "По давлению"
    else -> "По таймеру перегона"
}
