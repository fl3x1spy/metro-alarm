package com.metroalarm.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.metroalarm.R
import com.metroalarm.domain.model.MetroLine
import com.metroalarm.domain.model.Station
import com.metroalarm.ui.theme.contrastContentColorFor
import com.metroalarm.ui.theme.parseLineColor

private fun normalizeSearchText(text: String): String =
    text.trim().lowercase().replace('ё', 'е')

@Composable
fun StationPickerDialog(
    title: String,
    stations: List<Station>,
    linesById: Map<String, MetroLine>,
    lines: List<MetroLine> = linesById.values.toList(),
    currentOriginId: String? = null,
    currentDestinationId: String? = null,
    favoriteStationIds: Set<String> = emptySet(),
    onDetectNearestStation: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSelect: (Station) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedLineId by rememberSaveable { mutableStateOf<String?>(null) }

    val normalizedQuery = remember(query) { normalizeSearchText(query) }
    val filtered = remember(normalizedQuery, selectedLineId, stations) {
        val byLine = if (selectedLineId == null) stations else stations.filter { it.lineId == selectedLineId }
        if (normalizedQuery.isEmpty()) {
            byLine
        } else {
            byLine.mapNotNull { st ->
                val normName = normalizeSearchText(st.name)
                val rank = when {
                    normName.startsWith(normalizedQuery) -> 0
                    normName.split(' ', '-').any { it.startsWith(normalizedQuery) } -> 1
                    normName.contains(normalizedQuery) -> 2
                    else -> -1
                }
                if (rank >= 0) st to rank else null
            }.sortedWith(compareBy({ it.second }, { it.first.name }))
                .map { it.first }
        }
    }

    val quickFavorites = remember(stations, favoriteStationIds, selectedLineId) {
        if (favoriteStationIds.isEmpty()) emptyList()
        else stations.filter { it.id in favoriteStationIds && (selectedLineId == null || it.lineId == selectedLineId) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Поиск станции…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Очистить поиск")
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            filtered.firstOrNull { !it.isClosedForRepair }?.let(onSelect)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (lines.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedLineId == null,
                            onClick = { selectedLineId = null },
                            label = { Text("Все") }
                        )
                        lines.forEach { line ->
                            val c = parseLineColor(line.colorHex)
                            FilterChip(
                                selected = selectedLineId == line.id,
                                onClick = {
                                    selectedLineId = if (selectedLineId == line.id) null else line.id
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(c),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = line.number,
                                            color = contrastContentColorFor(c),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                },
                                label = { Text("Л${line.number}") }
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.station_picker_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = {
                            query = ""
                            selectedLineId = null
                        }) {
                            Text(stringResource(R.string.station_picker_reset))
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 380.dp)
                    ) {
                        if (normalizedQuery.isEmpty() && (onDetectNearestStation != null || quickFavorites.isNotEmpty())) {
                            item(key = "__quick_header") {
                                Text(
                                    text = "Быстрый выбор",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                                )
                            }
                            if (onDetectNearestStation != null) {
                                item(key = "__nearest_gps") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(role = Role.Button) {
                                                onDetectNearestStation()
                                                onDismiss()
                                            }
                                            .padding(vertical = 10.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.MyLocation,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Ближайшая станция по GPS",
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            items(quickFavorites, key = { "fav_${it.id}" }) { station ->
                                StationPickerRow(
                                    station = station,
                                    line = linesById[station.lineId],
                                    isFavorite = true,
                                    isOrigin = station.id == currentOriginId,
                                    isDestination = station.id == currentDestinationId,
                                    onClick = { onSelect(station) }
                                )
                            }
                            item(key = "__quick_divider") {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            }
                        }

                        items(filtered, key = { it.id }) { station ->
                            StationPickerRow(
                                station = station,
                                line = linesById[station.lineId],
                                isFavorite = false,
                                isOrigin = station.id == currentOriginId,
                                isDestination = station.id == currentDestinationId,
                                onClick = { onSelect(station) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

@Composable
private fun StationPickerRow(
    station: Station,
    line: MetroLine?,
    isFavorite: Boolean,
    isOrigin: Boolean,
    isDestination: Boolean,
    onClick: () -> Unit
) {
    val closed = station.isClosedForRepair
    val lineColor = parseLineColor(line?.colorHex ?: "#4DA3FF")
    val endpointTag = when {
        isOrigin && isDestination -> "А / Б"
        isOrigin -> "Откуда"
        isDestination -> "Куда"
        else -> null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !closed, role = Role.Button, onClick = onClick)
            .semantics {
                if (closed) {
                    contentDescription = "${station.name}, закрыта на ремонт"
                }
            }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(if (closed) MaterialTheme.colorScheme.outline else lineColor)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isFavorite) {
                    Icon(
                        Icons.Default.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = station.name,
                    fontWeight = FontWeight.Medium,
                    color = if (closed) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            val subText = when {
                closed -> stringResource(R.string.station_picker_closed_hint)
                line != null -> "Линия ${line.number} (${line.name})"
                else -> null
            }
            if (subText != null) {
                Text(
                    text = subText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (closed) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (endpointTag != null) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = endpointTag,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}
