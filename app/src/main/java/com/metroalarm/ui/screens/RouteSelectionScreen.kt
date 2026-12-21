package com.metroalarm.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metroalarm.R
import com.metroalarm.domain.model.LegExitAction
import com.metroalarm.domain.model.MetroLine
import com.metroalarm.domain.model.SavedRoutePreset
import com.metroalarm.domain.model.Station
import com.metroalarm.domain.positioning.AlarmOutputMode
import com.metroalarm.ui.MainUiState
import com.metroalarm.ui.components.StationPickerDialog
import com.metroalarm.ui.theme.MetroTheme
import com.metroalarm.ui.theme.contrastContentColorFor
import com.metroalarm.ui.theme.parseLineColor

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RouteSelectionScreen(
    modifier: Modifier = Modifier,
    state: MainUiState,
    onRequestPermissions: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onRequestFullScreenIntent: () -> Unit,
    onDetectNearestStation: () -> Unit,
    onOpenMap: () -> Unit,
    onSelectOrigin: (String) -> Unit,
    onSelectDestination: (String) -> Unit,
    onSwapStations: () -> Unit,
    onSelectPlan: (Int) -> Unit,
    onSaveFavorite: (String?) -> Unit,
    onApplyFavorite: (SavedRoutePreset) -> Unit,
    onDeleteFavorite: (Long) -> Unit,
    onPreAlertChanged: (Int) -> Unit,
    onOutputModeChanged: (AlarmOutputMode) -> Unit,
    onTtsChanged: (Boolean) -> Unit,
    onAutoTransferChanged: (Boolean) -> Unit,
    onQuickTestAlarm: () -> Unit,
    onStartRide: (simulate: Boolean) -> Unit
) {
    var pickingForOrigin by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var readinessExpanded by rememberSaveable { mutableStateOf(false) }
    var showAlertSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showSaveFavoriteDialog by rememberSaveable { mutableStateOf(false) }
    val linesById = state.selectedPack?.lines?.associateBy { it.id }.orEmpty()
    val readiness = state.deviceReadiness
    val isLargeFont = LocalConfiguration.current.fontScale >= 1.3f

    val favoriteStationIds = state.favoriteRoutes
        .flatMap { listOf(it.originStationId, it.destinationStationId) }
        .toSet()

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = state.selectedPack?.name ?: stringResource(R.string.loading_metro_pack),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Компактная сводная карточка готовности устройства (STR-03, NAV-08, UX-08)
            if (readiness.issuesCount > 0) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)),
                    onClick = { readinessExpanded = !readinessExpanded }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null)
                                Text(
                                    text = "Требует внимания (${readiness.issuesCount})",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            Icon(
                                if (readinessExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null
                            )
                        }
                        AnimatedVisibility(visible = readinessExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (readiness.missingPermissions) {
                                    ReadinessIssueRow(
                                        icon = Icons.Default.Warning,
                                        title = "Нет разрешений на локацию и уведомления",
                                        subtitle = "Нужны для Wi-Fi BSSID, Cell-ID и показа будильника",
                                        actionLabel = "Выдать",
                                        isLargeFont = isLargeFont,
                                        onAction = onRequestPermissions
                                    )
                                }
                                if (!readiness.locationEnabled) {
                                    ReadinessIssueRow(
                                        icon = Icons.Default.LocationOff,
                                        title = "Выключена геолокация Android",
                                        subtitle = "Без неё сканирование Wi-Fi и сотовых вышек не работает",
                                        actionLabel = "Включить",
                                        isLargeFont = isLargeFont,
                                        onAction = onOpenLocationSettings
                                    )
                                }
                                if (!readiness.ignoringBatteryOptimizations) {
                                    ReadinessIssueRow(
                                        icon = Icons.Default.BatteryChargingFull,
                                        title = "Оптимизация батареи активна",
                                        subtitle = "Отключите, чтобы система не усыпляла будильник",
                                        actionLabel = "Настроить",
                                        isLargeFont = isLargeFont,
                                        onAction = onRequestBatteryExemption
                                    )
                                }
                                if (!readiness.canUseFullScreenIntent) {
                                    ReadinessIssueRow(
                                        icon = Icons.Default.NotificationsActive,
                                        title = "Запрещён полноэкранный будильник",
                                        subtitle = "Разрешите на Android 14+, чтобы будильник открывался поверх блокировки",
                                        actionLabel = "Разрешить",
                                        isLargeFont = isLargeFont,
                                        onAction = onRequestFullScreenIntent
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Выбор станций А / Б
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StationSelectorRow(
                        label = stringResource(R.string.route_origin_label),
                        station = state.originStation,
                        line = state.originStation?.let { linesById[it.lineId] },
                        onClick = { pickingForOrigin = true }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = onDetectNearestStation,
                                enabled = !state.isDetectingLocation
                            ) {
                                if (state.isDetectingLocation) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.MyLocation,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                Text("Ближайшая")
                            }
                            TextButton(
                                onClick = onOpenMap,
                                enabled = state.selectedPack != null
                            ) {
                                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("На схеме")
                            }
                        }
                        IconButton(onClick = onSwapStations) {
                            Icon(Icons.Default.SwapVert, contentDescription = "Поменять местами")
                        }
                    }

                    StationSelectorRow(
                        label = stringResource(R.string.route_destination_label),
                        station = state.destinationStation,
                        line = state.destinationStation?.let { linesById[it.lineId] },
                        onClick = { pickingForOrigin = false }
                    )
                }
            }

            // Избранные маршруты с безопасным удалением (48.dp + Undo) и именованием (UX-02, UX-04)
            if (state.favoriteRoutes.isNotEmpty() || state.computedPlan != null) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Избранные маршруты", fontWeight = FontWeight.SemiBold)
                            }
                            if (state.computedPlan != null) {
                                TextButton(onClick = { showSaveFavoriteDialog = true }) {
                                    Text("Сохранить")
                                }
                            }
                        }
                        if (state.favoriteRoutes.isEmpty()) {
                            Text(
                                text = "Сохраните частый маршрут (например, «Дом → Работа») для запуска в 1 клик",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                state.favoriteRoutes.forEach { fav ->
                                    val selected = state.originStation?.id == fav.originStationId &&
                                        state.destinationStation?.id == fav.destinationStationId
                                    Surface(
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(role = Role.Button) { onApplyFavorite(fav) }
                                                .padding(start = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = fav.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { onDeleteFavorite(fav.id) },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .semantics {
                                                        contentDescription = "Удалить маршрут ${fav.title}"
                                                    }
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Детали маршрута в виде мини-таймлайна (VIS-08)
            state.computedPlan?.let { plan ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.alternativePlans.size > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                state.alternativePlans.forEachIndexed { idx, alt ->
                                    val altMin = (alt.totalEstimatedSec / 60).coerceAtLeast(1)
                                    FilterChip(
                                        selected = idx == state.selectedPlanIndex,
                                        onClick = { onSelectPlan(idx) },
                                        label = {
                                            Text("Вариант ${idx + 1}: ~$altMin мин (${alt.transfersCount} пер.)")
                                        }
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
                                text = "~${(plan.totalEstimatedSec / 60).coerceAtLeast(1)} мин",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = pluralStringResource(R.plurals.stops_count, plan.totalStops, plan.totalStops) +
                                    if (plan.transfersCount > 0) {
                                        " • " + pluralStringResource(
                                            R.plurals.transfers_count,
                                            plan.transfersCount,
                                            plan.transfersCount
                                        )
                                    } else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            plan.legs.forEach { leg ->
                                val color = parseLineColor(leg.line.colorHex)
                                val legMins = (leg.estimatedDurationSec / 60).coerceAtLeast(1)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Вертикальная полоса линии
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.width(24.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(color),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = leg.line.number,
                                                color = contrastContentColorFor(color),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .height(26.dp)
                                                .background(color)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(color)
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = leg.startStation.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "~$legMins мин",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = pluralStringResource(R.plurals.stops_count, leg.stopsCount, leg.stopsCount) +
                                                " → ${leg.targetStation.name}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val exit = leg.exitAction
                                        if (exit is LegExitAction.Transfer) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(top = 2.dp)
                                            ) {
                                                val targetColor = parseLineColor(exit.targetLine.colorHex)
                                                Surface(
                                                    color = targetColor.copy(alpha = 0.16f),
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.AutoMirrored.Filled.DirectionsWalk,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(13.dp),
                                                            tint = targetColor
                                                        )
                                                        Text(
                                                            text = "Л${exit.targetLine.number} (~${(exit.walkSec / 60).coerceAtLeast(1)} мин)",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }
                                                exit.recommendedCarHint?.let { hint ->
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Icon(
                                                                Icons.Default.Train,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(13.dp)
                                                            )
                                                            Text(
                                                                text = hint,
                                                                style = MaterialTheme.typography.labelSmall
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } ?: Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Text(
                    text = stringResource(
                        if (state.noRouteBecauseClosed) R.string.route_empty_closed
                        else R.string.route_empty_same
                    ),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(14.dp)
                )
            }

            // Компактная строка настроек будильника (раскрывается в ModalBottomSheet, STR-03)
            val preAlertText = if (state.settings.preAlertStationsBefore == 0) "Без предпредупр."
            else "За ${state.settings.preAlertStationsBefore} ст."
            val outputShort = when (state.settings.outputMode) {
                AlarmOutputMode.HEADPHONES_PREFERRED_WITH_SPEAKER_FALLBACK -> "Наушники / динамик"
                AlarmOutputMode.HEADPHONES_OR_VIBRATION_ONLY -> "Наушники / вибро"
                AlarmOutputMode.ALWAYS_SPEAKER_AND_VIBRATION -> "Динамик + вибро"
                AlarmOutputMode.VIBRATION_ONLY -> "Только вибро"
            }
            val ttsShort = if (state.settings.enableTtsAnnouncement && state.ttsAvailable) "TTS вкл"
            else if (state.settings.enableTtsAnnouncement && !state.ttsAvailable) "TTS нет голоса"
            else "TTS выкл"

            Card(
                modifier = Modifier.fillMaxWidth(),
                onClick = { showAlertSettingsSheet = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Настройки будильника", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "$preAlertText • $outputShort • $ttsShort",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Изменить",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Кнопка тест-симуляции показывается только в режиме разработчика (STR-01).
            if (state.developerModeEnabled) {
                OutlinedButton(
                    onClick = { onStartRide(true) },
                    enabled = state.computedPlan != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Science, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Запустить тест-симуляцию поездки")
                }
            }
        }

        // Закреплённая нижняя панель старта поездки (sticky CTA, STR-03)
        Surface(
            tonalElevation = 6.dp,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val plan = state.computedPlan
                if (plan != null) {
                    Column(modifier = Modifier.weight(0.9f)) {
                        Text(
                            text = "~${(plan.totalEstimatedSec / 60).coerceAtLeast(1)} мин",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MetroTheme.extended.success
                        )
                        Text(
                            text = pluralStringResource(R.plurals.stops_short, plan.totalStops, plan.totalStops),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Button(
                    onClick = { onStartRide(false) },
                    enabled = plan != null,
                    modifier = Modifier
                        .weight(1.6f)
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Начать поездку")
                }
            }
        }
    }

    if (showAlertSettingsSheet) {
        ModalBottomSheet(onDismissRequest = { showAlertSettingsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Настройки оповещения",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Text("Предварительное предупреждение:", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(0 to "Выкл", 1 to "За 1 ст.", 2 to "За 2 ст.", 3 to "За 3 ст.").forEach { (count, title) ->
                        FilterChip(
                            selected = state.settings.preAlertStationsBefore == count,
                            onClick = { onPreAlertChanged(count) },
                            label = { Text(title) }
                        )
                    }
                }

                Text("Звук будильника:", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        AlarmOutputMode.HEADPHONES_PREFERRED_WITH_SPEAKER_FALLBACK to
                            ("Наушники, иначе динамик" to "Рекомендуемый режим по умолчанию"),
                        AlarmOutputMode.HEADPHONES_OR_VIBRATION_ONLY to
                            ("Только наушники / вибро" to "Без наушников громкий звук не включится"),
                        AlarmOutputMode.ALWAYS_SPEAKER_AND_VIBRATION to
                            ("Всегда динамик + вибро" to "Максимальная надёжность пробуждения"),
                        AlarmOutputMode.VIBRATION_ONLY to
                            ("Только вибрация" to "Полностью бесшумный режим")
                    ).forEach { (mode, labels) ->
                        val selected = state.settings.outputMode == mode
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.RadioButton) { onOutputModeChanged(mode) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selected, onClick = { onOutputModeChanged(mode) })
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(labels.first, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        labels.second,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Голосовое объявление станции (TTS)", style = MaterialTheme.typography.bodyMedium)
                        if (!state.ttsAvailable) {
                            Text(
                                text = "Русский голосовой пакет TTS не установлен на устройстве",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Switch(
                        checked = state.settings.enableTtsAnnouncement,
                        onCheckedChange = onTtsChanged
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Авто-переход на пересадках", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Продолжать отслеживание автоматически при посадке на следующую линию",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.autoContinueTransfer,
                        onCheckedChange = onAutoTransferChanged
                    )
                }

                OutlinedButton(
                    onClick = onQuickTestAlarm,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Проверить звук и вибро (3 сек)")
                }
            }
        }
    }

    if (showSaveFavoriteDialog) {
        val defaultTitle = "${state.originStation?.name.orEmpty()} → ${state.destinationStation?.name.orEmpty()}"
        var customTitle by rememberSaveable { mutableStateOf(defaultTitle) }
        AlertDialog(
            onDismissRequest = { showSaveFavoriteDialog = false },
            title = { Text("Сохранить в избранное") },
            text = {
                OutlinedTextField(
                    value = customTitle,
                    onValueChange = { customTitle = it },
                    label = { Text("Название (например, «Дом → Работа»)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onSaveFavorite(customTitle)
                    showSaveFavoriteDialog = false
                }) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveFavoriteDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val pickerTarget = pickingForOrigin
    val pack = state.selectedPack
    if (pickerTarget != null && pack != null) {
        StationPickerDialog(
            title = if (pickerTarget) "Станция посадки" else "Станция выхода",
            stations = pack.stations,
            linesById = linesById,
            lines = pack.lines,
            currentOriginId = state.originStation?.id,
            currentDestinationId = state.destinationStation?.id,
            favoriteStationIds = favoriteStationIds,
            onDetectNearestStation = if (pickerTarget) onDetectNearestStation else null,
            onDismiss = { pickingForOrigin = null },
            onSelect = { station ->
                if (pickerTarget) onSelectOrigin(station.id) else onSelectDestination(station.id)
                pickingForOrigin = null
            }
        )
    }
}

@Composable
private fun ReadinessIssueRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    isLargeFont: Boolean,
    onAction: () -> Unit
) {
    if (isLargeFont) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun StationSelectorRow(
    label: String,
    station: Station?,
    line: MetroLine?,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(parseLineColor(line?.colorHex ?: "#4DA3FF"))
            )
            Column {
                Text(
                    text = station?.name ?: "Выбрать станцию",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (line != null) {
                    Text(
                        text = "Линия ${line.number} • ${line.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
