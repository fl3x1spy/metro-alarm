# НеПроспи (`MetroAlarm`)

Офлайн-будильник для метро (сейчас включена схема Санкт-Петербурга `spb_metro_pack.json`, v7) с общим **Kotlin Multiplatform (`:shared`)** модулем логики для Android и iOS.

## Структура проекта

- **`:shared`** — общий KMP-модуль (`RoutePlanner`, `NearestStationFinder`, `AccelerometerStopDetector`, `BarometerDetector`, `AlarmGate`, `MovingApFilter`, `RadioFingerprintMatcher`, `HybridPositionTracker`, `MetroPackCodec`, `PlatformClock` и 19 общих юнит-тестов).
- **`:app`** — Android-приложение (Jetpack Compose, Room, Foreground Service, Full-Screen Alarm).
- **`iosApp/`** — нативное iOS-приложение (SwiftUI, iOS 17+, `GRDB.swift`, `CoreMotion`, `CMAltimeter`, `CoreLocation`, `AVFoundation`, `CoreHaptics`, Live Activity / Dynamic Island через `ActivityKit` + `AppIntents`).
- **[ios-implementation-plan.md](ios-implementation-plan.md)** — план переноса на iOS.
- **[iosApp/TESTING_CHECKLIST.md](iosApp/TESTING_CHECKLIST.md)** — чеклист сборки и тестирования для друзей с iPhone.

## Команды

### Windows / Linux (Android + общий `:shared`)
```powershell
.\gradlew.bat :shared:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug
```

### macOS (iOS + KMP XCFramework)
```bash
./iosApp/build_on_mac.sh
```

### Облачная сборка iOS (GitHub Actions)
После пуша в репозиторий на GitHub автоматически запускается [`.github/workflows/ios-ci.yml`](.github/workflows/ios-ci.yml) на `macos-15`: прогоняет `:shared:iosSimulatorArm64Test`, собирает `MetroShared.xcframework`, генерирует `MetroAlarmIOS.xcodeproj` и компилирует приложение под симулятор.
