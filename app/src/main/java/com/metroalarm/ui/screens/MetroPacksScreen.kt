package com.metroalarm.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metroalarm.R
import com.metroalarm.data.telemetry.TelemetryEntry
import com.metroalarm.domain.model.MetroCityPack
import com.metroalarm.domain.positioning.AlarmOutputMode
import com.metroalarm.ui.MainUiState
import com.metroalarm.ui.theme.MetroTheme
import com.metroalarm.ui.theme.ThemePreference
import com.metroalarm.ui.theme.parseLineColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_SAF_READ_BYTES = 4 * 1024 * 1024L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetroPacksScreen(
    modifier: Modifier = Modifier,
    state: MainUiState,
    telemetryEntries: List<TelemetryEntry>,
    onSelectPack: (String) -> Unit,
    onImportJson: (String, (Result<MetroCityPack>) -> Unit) -> Unit,
    onToggleStationClosed: (String) -> Unit,
    onClearAllClosedStations: () -> Unit,
    onThemeChanged: (ThemePreference) -> Unit,
    onDeveloperModeChanged: (Boolean) -> Unit,
    onPreAlertChanged: (Int) -> Unit,
    onOutputModeChanged: (AlarmOutputMode) -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onRequestFullScreenIntent: () -> Unit,
    onClearFingerprints: () -> Unit,
    onExportFingerprints: ((String) -> Unit) -> Unit,
    onImportFingerprints: (String, (Result<Int>) -> Unit) -> Unit,
    onLoadLatestLogTextAsync: ((String) -> Unit) -> Unit,
    onReplayLatestTelemetry: () -> Unit,
    onClearTelemetryLogs: () -> Unit,
    onShowNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val ext = MetroTheme.extended

    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var importPackInput by rememberSaveable { mutableStateOf("") }
    var importPackError by rememberSaveable { mutableStateOf<String?>(null) }

    var showImportFpDialog by rememberSaveable { mutableStateOf(false) }
    var importFpInput by rememberSaveable { mutableStateOf("") }
    var importFpError by rememberSaveable { mutableStateOf<String?>(null) }

    var exportedFpDialogText by rememberSaveable { mutableStateOf<String?>(null) }
    var savedLogDialogText by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSaveText by remember { mutableStateOf<String?>(null) }

    var showClearFpConfirm by rememberSaveable { mutableStateOf(false) }
    var showClearLogsConfirm by rememberSaveable { mutableStateOf(false) }
    var diagnosticsExpanded by rememberSaveable { mutableStateOf(state.developerModeEnabled) }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    // SAF OpenDocument для импорта пакета города
    val openPackLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = readTextFromUri(context, uri)
            if (content.isSuccess) {
                importPackInput = content.getOrThrow()
                importPackError = null
                showImportDialog = true
            } else {
                onShowNotice("Не удалось прочитать файл: ${content.exceptionOrNull()?.message}")
            }
        }
    }

    // SAF OpenDocument для импорта отпечатков
    val openFpLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val content = readTextFromUri(context, uri)
            if (content.isSuccess) {
                importFpInput = content.getOrThrow()
                importFpError = null
                showImportFpDialog = true
            } else {
                onShowNotice("Не удалось прочитать файл: ${content.exceptionOrNull()?.message}")
            }
        }
    }

    // SAF CreateDocument для сохранения экспорта / логов
    val createDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val payload = pendingSaveText
        pendingSaveText = null
        if (uri == null || payload == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Не удалось открыть файл для записи")
                }
            }
            if (result.isSuccess) {
                onShowNotice("Файл сохранён")
            } else {
                onShowNotice("Ошибка сохранения: ${result.exceptionOrNull()?.message}")
            }
        }
    }

    fun shareText(title: String, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(send, title))
        }.onFailure {
            onShowNotice("Нет приложения для отправки")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        // Секция 1: Активный город и схемы
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Активный город и схемы", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                state.packs.forEach { pack ->
                    val isSelected = pack.id == state.selectedPack?.id
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                        onClick = { onSelectPack(pack.id) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pack.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${pack.lines.size} линий • ${pack.stations.size} станций • ${pack.transfers.size} пересадок",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (isSelected) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = ext.success,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Активна",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.success,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { openPackLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_open_file))
                    }
                    OutlinedButton(
                        onClick = {
                            importPackError = null
                            showImportDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Вставить JSON")
                    }
                }
            }
        }

        // Секция 2: Временно закрытые станции (STR-04)
        val activePack = state.selectedPack
        if (activePack != null && state.closedStationIds.isNotEmpty()) {
            val linesById = activePack.lines.associateBy { it.id }
            val closedStations = activePack.stations.filter { it.id in state.closedStationIds }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Временно закрытые станции (${closedStations.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearAllClosedStations) {
                            Text("Сбросить все")
                        }
                    }
                    closedStations.forEach { st ->
                        val line = linesById[st.lineId]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(parseLineColor(line?.colorHex ?: "#4DA3FF"))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(st.name, style = MaterialTheme.typography.bodyMedium)
                                if (line != null) {
                                    Text(
                                        text = "Линия ${line.number} • ${line.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(onClick = { onToggleStationClosed(st.id) }) {
                                Icon(Icons.Default.Close, contentDescription = "Открыть станцию ${st.name}")
                            }
                        }
                    }
                }
            }
        }

        // Секция 3: Параметры будильника, темы и разрешений (STR-04, VIS-01, STR-01)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Настройки приложения", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

                Text("Тема оформления", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val options = listOf(
                        ThemePreference.SYSTEM to "Система",
                        ThemePreference.LIGHT to "Светлая",
                        ThemePreference.DARK to "Тёмная"
                    )
                    options.forEachIndexed { index, (pref, label) ->
                        SegmentedButton(
                            selected = state.themePreference == pref,
                            onClick = { onThemeChanged(pref) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size)
                        ) {
                            Text(label)
                        }
                    }
                }

                HorizontalDivider()

                Text("Предпредупреждение по умолчанию", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Выкл", 1 to "За 1 ст.", 2 to "За 2 ст.", 3 to "За 3 ст.").forEach { (count, title) ->
                        FilterChip(
                            selected = state.settings.preAlertStationsBefore == count,
                            onClick = { onPreAlertChanged(count) },
                            label = { Text(title) }
                        )
                    }
                }

                Text("Звук будильника по умолчанию", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AlarmOutputMode.HEADPHONES_PREFERRED_WITH_SPEAKER_FALLBACK to "Наушники/динамик",
                        AlarmOutputMode.HEADPHONES_OR_VIBRATION_ONLY to "Только наушн./вибро",
                        AlarmOutputMode.ALWAYS_SPEAKER_AND_VIBRATION to "Всегда динамик",
                        AlarmOutputMode.VIBRATION_ONLY to "Только вибро"
                    ).forEach { (mode, title) ->
                        FilterChip(
                            selected = state.settings.outputMode == mode,
                            onClick = { onOutputModeChanged(mode) },
                            label = { Text(title) }
                        )
                    }
                }

                HorizontalDivider()

                val r = state.deviceReadiness
                Text("Готовность устройства", style = MaterialTheme.typography.labelLarge)
                ReadinessStatusLine(
                    label = "Разрешения локации и уведомлений",
                    ok = !r.missingPermissions,
                    actionLabel = "Выдать",
                    onAction = onRequestPermissions
                )
                ReadinessStatusLine(
                    label = "Геолокация Android",
                    ok = r.locationEnabled,
                    actionLabel = "Включить",
                    onAction = onOpenLocationSettings
                )
                ReadinessStatusLine(
                    label = "Работа без ограничений батареи",
                    ok = r.ignoringBatteryOptimizations,
                    actionLabel = "Настроить",
                    onAction = onRequestBatteryExemption
                )
                ReadinessStatusLine(
                    label = "Полноэкранный будильник (Android 14+)",
                    ok = r.canUseFullScreenIntent,
                    actionLabel = "Разрешить",
                    onAction = onRequestFullScreenIntent
                )

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Режим отладки и калибровки", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = "Показывает тест-симуляцию, вероятности станций, бортовые Wi-Fi AP и отладочные инструменты",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.developerModeEnabled,
                        onCheckedChange = {
                            onDeveloperModeChanged(it)
                            if (it) diagnosticsExpanded = true
                        }
                    )
                }
            }
        }

        // Секция 4: Диагностика и обучение (сворачиваемая, STR-01, STR-04, UX-04, UX-05, VIS-10)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                        Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Диагностика и обучение",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconButton(onClick = { diagnosticsExpanded = !diagnosticsExpanded }) {
                        Icon(
                            if (diagnosticsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (diagnosticsExpanded) "Свернуть" else "Развернуть"
                        )
                    }
                }

                AnimatedVisibility(visible = diagnosticsExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        // Блок радио-отпечатков
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Локальные радио-отпечатки (Wi-Fi + Cell-ID)", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Накоплено якорей для активного города: ${state.learnedFingerprintCount}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Якоря записываются автоматически при уверенном определении станции или при ручной корректировке во время поездки.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onExportFingerprints { exportedFpDialogText = it } },
                                    enabled = state.learnedFingerprintCount > 0,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Экспорт")
                                }
                                OutlinedButton(
                                    onClick = {
                                        importFpError = null
                                        showImportFpDialog = true
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Импорт")
                                }
                            }
                            OutlinedButton(
                                onClick = { showClearFpConfirm = true },
                                enabled = state.learnedFingerprintCount > 0,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Очистить базу отпечатков")
                            }
                        }

                        HorizontalDivider()

                        // Блок телеметрии поездки с цветными тегами (VIS-10) и Replay (NAV-09)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Журнал телеметрии поездки", fontWeight = FontWeight.SemiBold)
                            if (telemetryEntries.isEmpty()) {
                                Text(
                                    text = "Событий в текущей сессии пока нет. Запустите поездку или симуляцию, либо откройте сохранённый лог.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                telemetryEntries.takeLast(12).forEach { entry ->
                                    val tagColor = when (entry.kind) {
                                        "EXIT_ALARM" -> MaterialTheme.colorScheme.error
                                        "PRE_ALERT" -> ext.warning
                                        "MANUAL_CALIBRATION", "AUTO_TRANSFER" -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "[${timeFmt.format(Date(entry.timestampMs))}] ${entry.kind}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = tagColor,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = entry.message,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onLoadLatestLogTextAsync { raw ->
                                            savedLogDialogText = raw.ifBlank { "Сохранённых логов пока нет." }
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Последний файл")
                                }
                                OutlinedButton(
                                    onClick = { showClearLogsConfirm = true },
                                    enabled = state.hasSavedTelemetryLogs || telemetryEntries.isNotEmpty(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Очистить логи")
                                }
                            }

                            val replayRouteText = state.computedPlan?.let {
                                "${it.origin.name} → ${it.destination.name}"
                            } ?: "маршрут не выбран"
                            Text(
                                text = "Маршрут для повтора: $replayRouteText",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onReplayLatestTelemetry,
                                enabled = state.computedPlan != null && state.hasSavedTelemetryLogs,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Повтор последнего лога (Replay)")
                            }
                        }
                    }
                }
            }
        }
    }

    // Диалоги подтверждения деструктивных действий (UX-04)
    if (showClearFpConfirm) {
        AlertDialog(
            onDismissRequest = { showClearFpConfirm = false },
            title = { Text("Очистить базу отпечатков?") },
            text = {
                Text("Будут удалены все накопленные якоря (${state.learnedFingerprintCount}) для текущего города. Это действие необратимо.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearFpConfirm = false
                        onClearFingerprints()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Очистить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearFpConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showClearLogsConfirm) {
        AlertDialog(
            onDismissRequest = { showClearLogsConfirm = false },
            title = { Text("Очистить логи телеметрии?") },
            text = { Text("Все сохранённые файлы поездок будут удалены без возможности восстановления.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearLogsConfirm = false
                        onClearTelemetryLogs()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Очистить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogsConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    // Диалог импорта пакета города с inline-валидацией и буфером обмена (UX-05)
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Импорт MetroCityPack JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            openPackLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_open_file))
                        }
                        TextButton(onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isNotBlank()) {
                                importPackInput = clip
                                importPackError = null
                            }
                        }) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_paste_clipboard))
                        }
                    }
                    OutlinedTextField(
                        value = importPackInput,
                        onValueChange = {
                            importPackInput = it
                            importPackError = null
                        },
                        isError = importPackError != null,
                        supportingText = importPackError?.let { err -> { Text(err) } },
                        placeholder = { Text("Вставьте JSON-схему метро…") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportJson(importPackInput) { result ->
                            if (result.isSuccess) {
                                importPackInput = ""
                                importPackError = null
                                showImportDialog = false
                            } else {
                                importPackError = result.exceptionOrNull()?.message ?: "Некорректный JSON"
                            }
                        }
                    }
                ) {
                    Text("Импортировать")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    // Просмотр последнего лога с SelectionContainer, Копировать/Поделиться/Сохранить (UX-05)
    savedLogDialogText?.let { text ->
        ExportTextDialog(
            title = "Телеметрия последней поездки",
            text = text,
            suggestedFileName = "metro_telemetry_log.jsonl",
            onCopy = {
                clipboard.setText(AnnotatedString(text))
                onShowNotice("Скопировано в буфер обмена")
            },
            onShare = { shareText("Лог телеметрии НеПроспи", text) },
            onSaveFile = { name ->
                pendingSaveText = text
                createDocLauncher.launch(name)
            },
            onDismiss = { savedLogDialogText = null }
        )
    }

    // Просмотр экспортированных отпечатков с SelectionContainer, Копировать/Поделиться/Сохранить (UX-05)
    exportedFpDialogText?.let { text ->
        ExportTextDialog(
            title = "Экспорт радио-отпечатков (JSON)",
            text = text,
            suggestedFileName = "metro_fingerprints_${state.selectedPack?.id ?: "city"}.json",
            onCopy = {
                clipboard.setText(AnnotatedString(text))
                onShowNotice("Скопировано в буфер обмена")
            },
            onShare = { shareText("Радио-отпечатки НеПроспи", text) },
            onSaveFile = { name ->
                pendingSaveText = text
                createDocLauncher.launch(name)
            },
            onDismiss = { exportedFpDialogText = null }
        )
    }

    // Диалог импорта отпечатков с inline-валидацией и SAF (UX-05)
    if (showImportFpDialog) {
        AlertDialog(
            onDismissRequest = { showImportFpDialog = false },
            title = { Text("Импорт радио-отпечатков JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            openFpLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_open_file))
                        }
                        TextButton(onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isNotBlank()) {
                                importFpInput = clip
                                importFpError = null
                            }
                        }) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_paste_clipboard))
                        }
                    }
                    OutlinedTextField(
                        value = importFpInput,
                        onValueChange = {
                            importFpInput = it
                            importFpError = null
                        },
                        isError = importFpError != null,
                        supportingText = importFpError?.let { err -> { Text(err) } },
                        placeholder = { Text("Вставьте JSON отпечатков…") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportFingerprints(importFpInput) { result ->
                            if (result.isSuccess) {
                                importFpInput = ""
                                importFpError = null
                                showImportFpDialog = false
                            } else {
                                importFpError = result.exceptionOrNull()?.message ?: "Некорректный JSON"
                            }
                        }
                    }
                ) {
                    Text("Импортировать")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportFpDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun ReadinessStatusLine(
    label: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val ext = MetroTheme.extended
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
        if (ok) {
            Text(
                text = "Готово",
                style = MaterialTheme.typography.labelMedium,
                color = ext.success,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        } else {
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ExportTextDialog(
    title: String,
    text: String,
    suggestedFileName: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSaveFile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = onCopy) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_copy))
                    }
                    TextButton(onClick = onShare) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_share))
                    }
                    TextButton(onClick = { onSaveFile(suggestedFileName) }) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Файл")
                    }
                }
                SelectionContainer {
                    Text(
                        text = text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .height(280.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

private suspend fun readTextFromUri(context: android.content.Context, uri: android.net.Uri): Result<String> =
    withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val bytes = stream.readNBytes((MAX_SAF_READ_BYTES + 1).toInt())
                require(bytes.size <= MAX_SAF_READ_BYTES) { "Файл превышает 4 МБ" }
                String(bytes, Charsets.UTF_8)
            } ?: error("Не удалось открыть файл")
        }
    }
