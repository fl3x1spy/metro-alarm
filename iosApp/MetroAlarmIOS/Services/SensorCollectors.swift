import CoreLocation
import CoreMotion
import Foundation
import MetroShared

/// Инкапсулирует чтение датчиков движения (`CoreMotion`), барометра (`CMAltimeter`)
/// и наземного GPS / фонового режима (`CoreLocation`).
///
/// Примечание: в отличие от Android, iOS не предоставляет публичных API для сканирования
/// Wi-Fi BSSID и Cell-ID, поэтому позиционирование в тоннеле опирается на акселерометр,
/// барометр, адаптивную модель перегонов и GPS на открытых станциях.
final class SensorCollectors: NSObject, CLLocationManagerDelegate {
    private let motionManager = CMMotionManager()
    private let altimeter = CMAltimeter()
    private let locationManager = CLLocationManager()
    private let motionQueue = OperationQueue()

    private let onAccelSample: (_ ax: Float, _ ay: Float, _ az: Float, _ gx: Float, _ gy: Float, _ gz: Float, _ tsMs: Int64) -> Void
    private let onPressureSample: (_ pressureHpa: Float, _ tsMs: Int64) -> Void
    private let onGpsFix: (_ lat: Double, _ lon: Double, _ accuracyM: Float, _ tsMs: Int64) -> Void
    private var onOneShotLocation: ((CLLocation?) -> Void)?

    private let gravityToMs2: Double = 9.80665
    private var isRunning = false

    init(
        onAccelSample: @escaping (_ ax: Float, _ ay: Float, _ az: Float, _ gx: Float, _ gy: Float, _ gz: Float, _ tsMs: Int64) -> Void,
        onPressureSample: @escaping (_ pressureHpa: Float, _ tsMs: Int64) -> Void,
        onGpsFix: @escaping (_ lat: Double, _ lon: Double, _ accuracyM: Float, _ tsMs: Int64) -> Void
    ) {
        self.onAccelSample = onAccelSample
        self.onPressureSample = onPressureSample
        self.onGpsFix = onGpsFix
        super.init()

        motionQueue.name = "com.metroalarm.ios.motion"
        motionQueue.maxConcurrentOperationCount = 1
        motionQueue.qualityOfService = .userInitiated

        locationManager.delegate = self
        locationManager.desiredAccuracy = kCLLocationAccuracyHundredMeters
        locationManager.distanceFilter = 50
        locationManager.pausesLocationUpdatesAutomatically = false
    }

    var locationAuthorizationStatus: CLAuthorizationStatus {
        locationManager.authorizationStatus
    }

    var isLocationServicesEnabled: Bool {
        CLLocationManager.locationServicesEnabled()
    }

    var isMotionAuthorized: Bool {
        let status = CMMotionActivityManager.authorizationStatus()
        return status != .denied && status != .restricted
    }

    func requestPermissions() {
        locationManager.requestWhenInUseAuthorization()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
            guard let self else { return }
            if self.locationManager.authorizationStatus == .authorizedWhenInUse {
                self.locationManager.requestAlwaysAuthorization()
            }
        }
    }

    func requestCurrentLocation(completion: @escaping (CLLocation?) -> Void) {
        onOneShotLocation = completion
        let status = locationManager.authorizationStatus
        guard status == .authorizedWhenInUse || status == .authorizedAlways else {
            completion(nil)
            onOneShotLocation = nil
            return
        }
        locationManager.requestLocation()
    }

    func start() {
        guard !isRunning else { return }
        isRunning = true

        if motionManager.isDeviceMotionAvailable {
            motionManager.deviceMotionUpdateInterval = 0.02 // 50 Гц (аналог SENSOR_DELAY_GAME)
            motionManager.startDeviceMotionUpdates(using: .xArbitraryZVertical, to: motionQueue) { [weak self] motion, _ in
                guard let self, let motion else { return }
                let ua = motion.userAcceleration
                let g = motion.gravity
                let ts = PlatformClock.shared.currentTimeMillis()
                // CoreMotion отдаёт ускорение в g — переводим в м/с² под пороги Android/KMP-детектора
                self.onAccelSample(
                    Float(ua.x * self.gravityToMs2),
                    Float(ua.y * self.gravityToMs2),
                    Float(ua.z * self.gravityToMs2),
                    Float(g.x * self.gravityToMs2),
                    Float(g.y * self.gravityToMs2),
                    Float(g.z * self.gravityToMs2),
                    ts
                )
            }
        }

        if CMAltimeter.isRelativeAltitudeAvailable() {
            altimeter.startRelativeAltitudeUpdates(to: motionQueue) { [weak self] data, _ in
                guard let self, let data else { return }
                // CMAltitudeData.pressure в кПа -> переводим в гПа (* 10)
                let hpa = Float(data.pressure.doubleValue * 10.0)
                self.onPressureSample(hpa, PlatformClock.shared.currentTimeMillis())
            }
        }

        let status = locationManager.authorizationStatus
        if status == .authorizedWhenInUse || status == .authorizedAlways {
            locationManager.allowsBackgroundLocationUpdates = true
            locationManager.showsBackgroundLocationIndicator = true
            locationManager.startUpdatingLocation()
        }
    }

    func stop() {
        guard isRunning else { return }
        isRunning = false
        motionManager.stopDeviceMotionUpdates()
        altimeter.stopRelativeAltitudeUpdates()
        locationManager.stopUpdatingLocation()
        locationManager.allowsBackgroundLocationUpdates = false
    }

    // MARK: - CLLocationManagerDelegate

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let loc = locations.last else { return }
        if let callback = onOneShotLocation {
            onOneShotLocation = nil
            callback(loc)
        }
        guard loc.horizontalAccuracy >= 0 else { return }
        onGpsFix(
            loc.coordinate.latitude,
            loc.coordinate.longitude,
            Float(loc.horizontalAccuracy),
            PlatformClock.shared.currentTimeMillis()
        )
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        if let callback = onOneShotLocation {
            onOneShotLocation = nil
            callback(nil)
        }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        if isRunning && (status == .authorizedWhenInUse || status == .authorizedAlways) {
            manager.allowsBackgroundLocationUpdates = true
            manager.showsBackgroundLocationIndicator = true
            manager.startUpdatingLocation()
        }
    }
}
