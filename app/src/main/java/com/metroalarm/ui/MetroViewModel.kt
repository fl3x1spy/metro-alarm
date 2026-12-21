package com.metroalarm.ui

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.metroalarm.AppContainer
import com.metroalarm.data.telemetry.TelemetryEntry
import com.metroalarm.domain.model.MetroCityPack
import com.metroalarm.domain.model.RoutePlan
import com.metroalarm.domain.model.SavedRoutePreset
import com.metroalarm.domain.model.Station
import com.metroalarm.domain.positioning.AlarmOutputMode
import com.metroalarm.domain.positioning.RideAlertSettings
import com.metroalarm.service.QuickLocationHelper
import com.metroalarm.service.RideSessionState
import com.metroalarm.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class MapSelectionHint {
    ORIGIN,
    DESTINATION
}

enum class UiNoticeAction {
    OPEN_MAP,
    OPEN_ROUTE,
    OPEN_FAVORITES,
    UNDO_DELETE_FAVORITE,
    SWAP_DEST_HINT
}

data class UiNotice(
    val message: String,
    val actionLabel: String? = null,
    val action: UiNoticeAction? = null,
    val deletedFavorite: SavedRoutePreset? = null
)

data class DeviceReadinessState(
    val missingPermissions: Boolean = false,
    val missingLocationPermission: Boolean = false,
    val missingNotificationPermission: Boolean = false,
    val locationEnabled: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = true,
    val canUseFullScreenIntent: Boolean = true
) {
    val issuesCount: Int
        get() = listOf(
            missingPermissions,
            !locationEnabled,
            !ignoringBatteryOptimizations,
            !canUseFullScreenIntent
        ).count { it }
}

data class MapViewportState(
    val scale: Float = 1.0f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

data class MainUiState(
    val packs: List<MetroCityPack> = emptyList(),
    val selectedPack: MetroCityPack? = null,
    val originStation: Station? = null,
    val destinationStation: Station? = null,
    val alternativePlans: List<RoutePlan> = emptyList(),
    val selectedPlanIndex: Int = 0,
    val computedPlan: RoutePlan? = null,
    val favoriteRoutes: List<SavedRoutePreset> = emptyList(),
    val closedStationIds: Set<String> = emptySet(),
    val settings: RideAlertSettings = RideAlertSettings(),
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val developerModeEnabled: Boolean = false,
    val learnedFingerprintCount: Int = 0,
    val hasSavedTelemetryLogs: Boolean = false,
    val isDetectingLocation: Boolean = false,
    val ttsAvailable: Boolean = true,
    val deviceReadiness: DeviceReadinessState = DeviceReadinessState()
) {
    val noRouteBecauseClosed: Boolean
        get() = selectedPack != null &&
            originStation != null &&
            destinationStation != null &&
            originStation.id != destinationStation.id &&
            computedPlan == null
}

private data class SettingsSlice(
    val alertSettings: RideAlertSettings,
    val themePreference: ThemePreference,
    val developerModeEnabled: Boolean
)

private data class MiscUiSlice(
    val hasSavedLogs: Boolean,
    val isDetectingLocation: Boolean,
    val ttsAvailable: Boolean,
    val deviceReadiness: DeviceReadinessState
)

class MetroViewModel(
    private val container: AppContainer,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val prefs = container.preferencesStore

    private val selectedPackId = MutableStateFlow(
        savedStateHandle.get<String>(KEY_PACK_ID) ?: prefs.loadSelectedPackId()
    )
    private val originId = MutableStateFlow(
        if (savedStateHandle.contains(KEY_ORIGIN_ID)) savedStateHandle.get<String?>(KEY_ORIGIN_ID)
        else prefs.loadOriginId()
    )
    private val destinationId = MutableStateFlow(
        if (savedStateHandle.contains(KEY_DEST_ID)) savedStateHandle.get<String?>(KEY_DEST_ID)
        else prefs.loadDestinationId()
    )
    private val selectedPlanIdx = MutableStateFlow(savedStateHandle.get<Int>(KEY_PLAN_IDX) ?: 0)
    private val settings = MutableStateFlow(prefs.loadAlertSettings())
    private val themePreference = MutableStateFlow(prefs.loadThemePreference())
    private val developerModeEnabled = MutableStateFlow(prefs.loadDeveloperModeEnabled())
    private val hasSavedLogs = MutableStateFlow(container.telemetryLogger.hasSavedLogs())
    private val isDetectingLocation = MutableStateFlow(false)
    private val deviceReadiness = MutableStateFlow(DeviceReadinessState())

    private val _showTabsDuringRide = MutableStateFlow(false)
    val showTabsDuringRide: StateFlow<Boolean> = _showTabsDuringRide.asStateFlow()

    private val _mapViewport = MutableStateFlow(MapViewportState())
    val mapViewport: StateFlow<MapViewportState> = _mapViewport.asStateFlow()

    private val _mapSelectionHint = MutableStateFlow<MapSelectionHint?>(null)
    val mapSelectionHint: StateFlow<MapSelectionHint?> = _mapSelectionHint.asStateFlow()

    private val _mapFocusOriginNonce = MutableStateFlow(0)
    val mapFocusOriginNonce: StateFlow<Int> = _mapFocusOriginNonce.asStateFlow()

    private val _openFavoritesSheetNonce = MutableStateFlow(0)
    val openFavoritesSheetNonce: StateFlow<Int> = _openFavoritesSheetNonce.asStateFlow()

    private val _noticeChannel = Channel<UiNotice>(Channel.BUFFERED)
    val notices: Flow<UiNotice> = _noticeChannel.receiveAsFlow()

    val rideState: StateFlow<RideSessionState> = container.rideCoordinator.state
    val telemetryEntries: StateFlow<List<TelemetryEntry>> = container.telemetryLogger.entries

    @OptIn(ExperimentalCoroutinesApi::class)
    private val fingerprintCount = selectedPackId.flatMapLatest { packId ->
        if (packId.isBlank()) flowOf(0)
        else container.fingerprintRepository.observeFingerprintCount(packId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val favoritesFlow = selectedPackId.flatMapLatest { packId ->
        if (packId.isBlank()) flowOf(emptyList())
        else container.savedRouteRepository.observeFavorites(packId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val closedStationsFlow = selectedPackId.flatMapLatest { packId ->
        if (packId.isBlank()) flowOf(emptySet())
        else container.savedRouteRepository.observeClosedStationIds(packId)
    }

    private val settingsSliceFlow = combine(
        settings,
        themePreference,
        developerModeEnabled
    ) { alert, theme, dev ->
        SettingsSlice(alert, theme, dev)
    }

    private val miscSliceFlow = combine(
        hasSavedLogs,
        isDetectingLocation,
        container.alarmController.ttsAvailable,
        deviceReadiness
    ) { logs, detecting, tts, readiness ->
        MiscUiSlice(logs, detecting, tts, readiness)
    }

    val uiState: StateFlow<MainUiState> = combine(
        container.cityPackRepository.observeCityPacks(),
        selectedPackId,
        originId,
        destinationId,
        selectedPlanIdx,
        settingsSliceFlow,
        fingerprintCount,
        favoritesFlow,
        closedStationsFlow,
        miscSliceFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val packs = values[0] as List<MetroCityPack>
        val packId = values[1] as String
        val fromId = values[2] as String?
        val toId = values[3] as String?
        val planIdx = values[4] as Int
        val sSlice = values[5] as SettingsSlice
        val fpCount = values[6] as Int
        @Suppress("UNCHECKED_CAST")
        val favorites = values[7] as List<SavedRoutePreset>
        @Suppress("UNCHECKED_CAST")
        val closedIds = values[8] as Set<String>
        val misc = values[9] as MiscUiSlice

        val rawPack = packs.firstOrNull { it.id == packId } ?: packs.firstOrNull()
        // Синхронизируем selectedPackId с фактически существующим пакетом в БД (UX-06).
        if (rawPack != null && rawPack.id != packId) {
            selectedPackId.value = rawPack.id
            savedStateHandle[KEY_PACK_ID] = rawPack.id
            prefs.saveSelectedPackId(rawPack.id)
        }

        val activePack = rawPack?.let { p ->
            if (closedIds.isEmpty()) p
            else p.copy(
                stations = p.stations.map { st ->
                    if (st.id in closedIds) st.copy(isClosedForRepair = true) else st
                }
            )
        }

        val stationsById = activePack?.stations?.associateBy { it.id }.orEmpty()
        val origin = fromId?.let { stationsById[it] } ?: activePack?.stations?.firstOrNull()
        val destination = toId?.let { stationsById[it] } ?: activePack?.stations?.lastOrNull()

        val alternatives = if (activePack != null && origin != null && destination != null) {
            container.routePlanner.findAlternativeRoutes(
                pack = activePack,
                fromStationId = origin.id,
                toStationId = destination.id,
                closedStationIds = closedIds
            )
        } else {
            emptyList()
        }
        val clampedIdx = if (alternatives.isEmpty()) 0 else planIdx.coerceIn(0, alternatives.lastIndex)

        MainUiState(
            packs = packs,
            selectedPack = activePack,
            originStation = origin,
            destinationStation = destination,
            alternativePlans = alternatives,
            selectedPlanIndex = clampedIdx,
            computedPlan = alternatives.getOrNull(clampedIdx),
            favoriteRoutes = favorites,
            closedStationIds = closedIds,
            settings = sSlice.alertSettings,
            themePreference = sSlice.themePreference,
            developerModeEnabled = sSlice.developerModeEnabled,
            learnedFingerprintCount = fpCount,
            hasSavedTelemetryLogs = misc.hasSavedLogs,
            isDetectingLocation = misc.isDetectingLocation,
            ttsAvailable = misc.ttsAvailable,
            deviceReadiness = misc.deviceReadiness
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState(
            settings = prefs.loadAlertSettings(),
            themePreference = prefs.loadThemePreference(),
            developerModeEnabled = prefs.loadDeveloperModeEnabled()
        )
    )

    init {
        viewModelScope.launch {
            container.cityPackRepository.ensureDefaultPackLoaded()
            refreshSavedLogsFlag()
        }
    }

    fun updateDeviceReadiness(readiness: DeviceReadinessState) {
        deviceReadiness.value = readiness
    }

    fun setShowTabsDuringRide(show: Boolean) {
        _showTabsDuringRide.value = show
    }

    fun updateMapViewport(state: MapViewportState) {
        _mapViewport.value = state
    }

    fun setMapSelectionHint(hint: MapSelectionHint?) {
        _mapSelectionHint.value = hint
    }

    fun requestMapFocusOnOrigin() {
        _mapFocusOriginNonce.value += 1
    }

    fun requestOpenFavoritesSheet() {
        _openFavoritesSheetNonce.value += 1
    }

    fun selectCityPack(packId: String) {
        selectedPackId.value = packId
        savedStateHandle[KEY_PACK_ID] = packId
        prefs.saveSelectedPackId(packId)
        setPlanIdx(0)
        _mapViewport.value = MapViewportState()
        val pack = uiState.value.packs.firstOrNull { it.id == packId } ?: return
        setOriginInternal(pack.stations.firstOrNull()?.id)
        setDestinationInternal(pack.stations.lastOrNull()?.id)
        emitNotice(
            UiNotice(
                message = "Выбрана схема «${pack.name}»",
                actionLabel = "Открыть схему",
                action = UiNoticeAction.OPEN_MAP
            )
        )
    }

    fun selectOrigin(stationId: String) {
        setOriginInternal(stationId)
        setPlanIdx(0)
        if (_mapSelectionHint.value == MapSelectionHint.ORIGIN) {
            _mapSelectionHint.value = null
        }
    }

    fun selectDestination(stationId: String) {
        setDestinationInternal(stationId)
        setPlanIdx(0)
        if (_mapSelectionHint.value == MapSelectionHint.DESTINATION) {
            _mapSelectionHint.value = null
        }
    }

    fun selectAlternativePlan(index: Int) {
        setPlanIdx(index)
    }

    fun swapStations() {
        val currentFrom = originId.value
        val currentTo = destinationId.value
        setOriginInternal(currentTo)
        setDestinationInternal(currentFrom)
        setPlanIdx(0)
    }

    fun previewRouteFromOrigin(target: Station): RoutePlan? {
        val pack = uiState.value.selectedPack ?: return null
        val origin = uiState.value.originStation ?: return null
        return container.routePlanner.findRoute(
            pack = pack,
            fromStationId = origin.id,
            toStationId = target.id,
            closedStationIds = uiState.value.closedStationIds
        )
    }

    fun setPreAlertStations(count: Int) {
        val updated = settings.value.copy(preAlertStationsBefore = count.coerceIn(0, 3))
        settings.value = updated
        prefs.saveAlertSettings(updated)
    }

    fun setOutputMode(mode: AlarmOutputMode) {
        val updated = settings.value.copy(outputMode = mode)
        settings.value = updated
        prefs.saveAlertSettings(updated)
    }

    fun setTtsEnabled(enabled: Boolean) {
        val updated = settings.value.copy(enableTtsAnnouncement = enabled)
        settings.value = updated
        prefs.saveAlertSettings(updated)
    }

    fun setAutoContinueTransfer(enabled: Boolean) {
        val updated = settings.value.copy(autoContinueTransfer = enabled)
        settings.value = updated
        prefs.saveAlertSettings(updated)
    }

    fun setDeveloperModeEnabled(enabled: Boolean) {
        developerModeEnabled.value = enabled
        prefs.saveDeveloperModeEnabled(enabled)
    }

    fun setThemePreference(preference: ThemePreference) {
        themePreference.value = preference
        prefs.saveThemePreference(preference)
    }

    fun triggerQuickAlarmTest() {
        container.alarmController.triggerQuickTest(settings.value)
        emitNotice(UiNotice("Тест будильника (3 сек)"))
    }

    fun toggleStationClosed(stationId: String) {
        val state = uiState.value
        val packId = state.selectedPack?.id ?: return
        val currentlyClosed = stationId in state.closedStationIds
        val stName = state.selectedPack.stations.firstOrNull { it.id == stationId }?.name ?: stationId
        viewModelScope.launch {
            container.savedRouteRepository.setStationClosed(packId, stationId, !currentlyClosed)
            if (!currentlyClosed) {
                emitNotice(UiNotice("«$stName» отмечена как закрытая на ремонт"))
            } else {
                emitNotice(UiNotice("«$stName» снова открыта"))
            }
        }
    }

    fun clearAllClosedStations() {
        val packId = uiState.value.selectedPack?.id ?: return
        viewModelScope.launch {
            container.savedRouteRepository.clearAllClosedStations(packId)
            emitNotice(UiNotice("Все отметки о закрытии сняты"))
        }
    }

    fun saveCurrentRouteAsFavorite(customTitle: String? = null) {
        val state = uiState.value
        val pack = state.selectedPack ?: return
        val origin = state.originStation ?: return
        val dest = state.destinationStation ?: return
        if (origin.id == dest.id) return
        val title = customTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: "${origin.name} → ${dest.name}"

        viewModelScope.launch {
            container.savedRouteRepository.saveFavorite(
                cityPackId = pack.id,
                title = title,
                originId = origin.id,
                destinationId = dest.id,
                preAlertStationsBefore = state.settings.preAlertStationsBefore
            )
            emitNotice(
                UiNotice(
                    message = "Маршрут «$title» сохранён в избранное",
                    actionLabel = "К избранному",
                    action = UiNoticeAction.OPEN_FAVORITES
                )
            )
        }
    }

    fun applyFavorite(preset: SavedRoutePreset) {
        setOriginInternal(preset.originStationId)
        setDestinationInternal(preset.destinationStationId)
        setPlanIdx(0)
        val prevPreAlert = settings.value.preAlertStationsBefore
        if (preset.preAlertStationsBefore != prevPreAlert) {
            val updated = settings.value.copy(preAlertStationsBefore = preset.preAlertStationsBefore)
            settings.value = updated
            prefs.saveAlertSettings(updated)
            val preAlertText = if (preset.preAlertStationsBefore == 0) "выкл"
            else "за ${preset.preAlertStationsBefore} ст."
            emitNotice(UiNotice("Применён «${preset.title}» (предупреждение: $preAlertText)"))
        } else {
            emitNotice(UiNotice("Применён маршрут «${preset.title}»"))
        }
    }

    fun deleteFavorite(id: Long) {
        viewModelScope.launch {
            val existing = container.savedRouteRepository.getFavoriteById(id)
            container.savedRouteRepository.deleteFavorite(id)
            if (existing != null) {
                emitNotice(
                    UiNotice(
                        message = "Удалён маршрут «${existing.title}»",
                        actionLabel = "Отменить",
                        action = UiNoticeAction.UNDO_DELETE_FAVORITE,
                        deletedFavorite = existing
                    )
                )
            }
        }
    }

    fun undoDeleteFavorite(preset: SavedRoutePreset) {
        viewModelScope.launch {
            container.savedRouteRepository.restoreFavorite(preset)
        }
    }

    fun startRide(simulate: Boolean): Boolean {
        val plan = uiState.value.computedPlan ?: return false
        _showTabsDuringRide.value = false
        container.rideCoordinator.startRide(plan, settings.value, simulate = simulate)
        refreshSavedLogsFlag()
        return true
    }

    fun replayLatestTelemetry(): Boolean {
        val plan = uiState.value.computedPlan ?: return false
        _showTabsDuringRide.value = false
        val started = container.rideCoordinator.replayLatestTelemetry(plan, settings.value)
        if (!started) {
            emitNotice(UiNotice("Нет сохранённой телеметрии для повтора"))
        }
        return started
    }

    fun correctStation(stationIndex: Int) {
        val snap = rideState.value.snapshot
        val stName = snap?.leg?.stations?.getOrNull(stationIndex)?.name
        container.rideCoordinator.correctStation(stationIndex)
        if (stName != null) {
            emitNotice(UiNotice("Позиция уточнена: $stName"))
        }
    }

    fun confirmTransfer() {
        container.rideCoordinator.confirmTransferAndStartNextLeg()
    }

    fun stopRide() {
        _showTabsDuringRide.value = false
        container.rideCoordinator.stopRide(markCompleted = false)
        refreshSavedLogsFlag()
    }

    fun acknowledgeRideCompleted(reverseRoute: Boolean = false) {
        if (reverseRoute) {
            swapStations()
        }
        container.rideCoordinator.clearCompletedFlag()
        _showTabsDuringRide.value = false
        refreshSavedLogsFlag()
    }

    fun importPackJson(rawJson: String, onResult: (Result<MetroCityPack>) -> Unit = {}) {
        viewModelScope.launch {
            val result = container.cityPackRepository.importFromJson(rawJson)
            result.onSuccess { pack ->
                selectedPackId.value = pack.id
                savedStateHandle[KEY_PACK_ID] = pack.id
                prefs.saveSelectedPackId(pack.id)
                setOriginInternal(pack.stations.firstOrNull()?.id)
                setDestinationInternal(pack.stations.lastOrNull()?.id)
                setPlanIdx(0)
                _mapViewport.value = MapViewportState()
                emitNotice(
                    UiNotice(
                        message = "Пакет «${pack.name}» импортирован (${pack.stations.size} ст.)",
                        actionLabel = "Открыть схему",
                        action = UiNoticeAction.OPEN_MAP
                    )
                )
            }.onFailure { err ->
                emitNotice(UiNotice("Ошибка импорта: ${err.message ?: "неверный JSON"}"))
            }
            onResult(result)
        }
    }

    fun clearFingerprints() {
        viewModelScope.launch {
            container.fingerprintRepository.clearCityFingerprints(selectedPackId.value)
            emitNotice(UiNotice("База радио-отпечатков очищена"))
        }
    }

    fun exportFingerprintsJson(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val jsonText = container.fingerprintRepository.exportFingerprintsJson(selectedPackId.value)
            onReady(jsonText)
        }
    }

    fun importFingerprintsJson(rawJson: String, onResult: (Result<Int>) -> Unit = {}) {
        viewModelScope.launch {
            val result = container.fingerprintRepository.importFingerprintsJson(rawJson)
            result.onSuccess { count ->
                emitNotice(UiNotice("Импортировано отпечатков: $count"))
            }.onFailure { err ->
                emitNotice(UiNotice("Ошибка импорта отпечатков: ${err.message ?: "неверный JSON"}"))
            }
            onResult(result)
        }
    }

    fun detectNearestStation(context: Context) {
        if (isDetectingLocation.value) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            isDetectingLocation.value = true
            try {
                val latLon = withContext(Dispatchers.IO) {
                    QuickLocationHelper.fetchBestLatLon(appContext)
                }
                applyNearestLocation(latLon)
            } finally {
                isDetectingLocation.value = false
            }
        }
    }

    fun applyNearestLocation(latLon: Pair<Double, Double>?) {
        val pack = uiState.value.selectedPack ?: return
        if (latLon == null) {
            emitNotice(UiNotice("Не удалось получить координаты (проверьте GPS и разрешения)"))
            return
        }
        val openOnlyPack = pack.copy(stations = pack.stations.filter { !it.isClosedForRepair })
        val match = container.nearestStationFinder.findNearest(openOnlyPack, latLon.first, latLon.second)
        if (match == null) {
            emitNotice(UiNotice("Поблизости (> 5 км) открытых станций не найдено"))
        } else {
            val currentDest = destinationId.value
            setOriginInternal(match.station.id)
            setPlanIdx(0)
            requestMapFocusOnOrigin()
            if (currentDest == match.station.id) {
                emitNotice(
                    UiNotice(
                        message = "Ближайшая станция «${match.station.name}» совпадает с пунктом назначения — выберите другую конечную",
                        actionLabel = "На карту",
                        action = UiNoticeAction.SWAP_DEST_HINT
                    )
                )
            } else {
                emitNotice(
                    UiNotice("Найдена станция: ${match.station.name} (~${match.distanceMeters} м)")
                )
            }
        }
    }

    fun readLatestTelemetryLogAsync(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                container.telemetryLogger.readLatestLogText(120)
            }
            refreshSavedLogsFlag()
            onReady(text)
        }
    }

    fun clearTelemetryLogs() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.telemetryLogger.clearAllLogs()
            }
            refreshSavedLogsFlag()
            emitNotice(UiNotice("Журнал телеметрии очищен"))
        }
    }

    fun emitNotice(notice: UiNotice) {
        _noticeChannel.trySend(notice)
    }

    private fun refreshSavedLogsFlag() {
        viewModelScope.launch {
            hasSavedLogs.value = withContext(Dispatchers.IO) {
                container.telemetryLogger.hasSavedLogs()
            }
        }
    }

    private fun setOriginInternal(id: String?) {
        originId.value = id
        savedStateHandle[KEY_ORIGIN_ID] = id
        prefs.saveOriginId(id)
    }

    private fun setDestinationInternal(id: String?) {
        destinationId.value = id
        savedStateHandle[KEY_DEST_ID] = id
        prefs.saveDestinationId(id)
    }

    private fun setPlanIdx(idx: Int) {
        selectedPlanIdx.value = idx
        savedStateHandle[KEY_PLAN_IDX] = idx
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val handle = extras.createSavedStateHandle()
            return MetroViewModel(container, handle) as T
        }
    }

    companion object {
        private const val KEY_PACK_ID = "state_pack_id"
        private const val KEY_ORIGIN_ID = "state_origin_id"
        private const val KEY_DEST_ID = "state_dest_id"
        private const val KEY_PLAN_IDX = "state_plan_idx"
    }
}
