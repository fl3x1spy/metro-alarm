package com.metroalarm

import android.app.Application
import com.metroalarm.data.local.MetroDatabase
import com.metroalarm.data.preferences.PreferencesStore
import com.metroalarm.data.repository.CityPackRepository
import com.metroalarm.data.repository.FingerprintRepository
import com.metroalarm.data.repository.SavedRouteRepository
import com.metroalarm.data.telemetry.RideTelemetryLogger
import com.metroalarm.domain.routing.NearestStationFinder
import com.metroalarm.domain.routing.RoutePlanner
import com.metroalarm.service.AlarmController
import com.metroalarm.service.RideCoordinator

class AppContainer(application: Application) {
    private val database = MetroDatabase.getInstance(application)
    val preferencesStore = PreferencesStore(application)

    val cityPackRepository = CityPackRepository(
        context = application,
        cityPackDao = database.cityPackDao(),
        edgeTimingDao = database.edgeTimingDao()
    )

    val fingerprintRepository = FingerprintRepository(
        fingerprintDao = database.fingerprintDao()
    )

    val savedRouteRepository = SavedRouteRepository(
        savedRouteDao = database.savedRouteDao(),
        closedStationDao = database.closedStationDao()
    )

    val telemetryLogger = RideTelemetryLogger(application)
    val routePlanner = RoutePlanner()
    val nearestStationFinder = NearestStationFinder()
    val alarmController = AlarmController(application)

    val rideCoordinator = RideCoordinator(
        cityPackRepository = cityPackRepository,
        fingerprintRepository = fingerprintRepository,
        telemetryLogger = telemetryLogger,
        alarmController = alarmController
    )
}

class MetroAlarmApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
