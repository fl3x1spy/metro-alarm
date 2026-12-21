# План реализации «НеПроспи» для iOS (KMP + SwiftUI)

## Goal
Перенести «НеПроспи» (`com.metroalarm`) на iOS с общим **Kotlin Multiplatform (`:shared`)** модулем бизнес-логики (маршрутизация, акселерометр, барометр, `AlarmGate`, `HybridPositionTracker`, парсинг JSON-пакетов) и нативным **SwiftUI**-интерфейсом, Live Activity и облачной сборкой на GitHub Actions (`macos-latest`) для тестирования друзьями на iPhone.

**Стек:** KMP (`:shared` → `MetroShared.xcframework`, Kotlin 2.1, `kotlinx-serialization-json`), Swift 5.10+ / SwiftUI (iOS 17+), `CoreMotion`, `CoreLocation`, `AVFoundation`, `CoreHaptics`, `UserNotifications`, `ActivityKit` + `AppIntents`, `GRDB.swift` (SQLite), `XcodeGen`, GitHub Actions (`macos-latest`).

## Tasks

- [x] **1. Вынести KMP-модуль `:shared`:** Настроить `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `shared/build.gradle.kts` (`androidTarget` + `iosX64/iosArm64/iosSimulatorArm64` → `MetroShared.xcframework`), перенести `domain/` и `SignalType`, заменить JVM-вызовы (`PriorityQueue`, `Math.toRadians`, `String.format`, `System.currentTimeMillis`) на мультиплатформенный Kotlin и `expect/actual` (`PlatformClock`). → Verify: `:shared:testDebugUnitTest :app:assembleDebug` проходят.
- [x] **2. Общие тесты и парсер пакетов:** Перенести 7 юнит-тестов в `shared/src/commonTest/` на `kotlin.test` и вынести валидацию `spb_metro_pack.json` в `MetroPackCodec`. → Verify: все 7 наборов тестов зелёные на JVM (`:shared:testDebugUnitTest`); в CI прогоняется `:shared:iosSimulatorArm64Test`.
- [x] **3. Каркас `iosApp/` и ресурсы:** Создать `iosApp/project.yml` (XcodeGen), `Info.plist`, `MetroAlarmIOS.entitlements` (`Background Modes: location`, `Time Sensitive Notifications`, `NSSupportsLiveActivities`), `Localizable.xcstrings` (русские плюралы), скопировать `spb_metro_pack.json` и сгенерировать `alarm.wav`. → Verify: `xcodegen generate` и сборка симулятора на `macos-15` в CI.
- [x] **4. Слой хранения и телеметрия iOS:** Реализовать `MetroDatabase.swift` (`GRDB`: `city_packs`, `edge_timing_stats`, `saved_routes`, `closed_stations`, `station_fingerprints`), `PreferencesStore.swift` (`UserDefaults`) и `RideTelemetryLogger.swift` (JSONL в `Application Support/telemetry/`). → Verify: проверить сохранение настроек/избранного на iPhone/симуляторе.
- [x] **5. Сенсоры и фоновая работа:** Реализовать `SensorCollectors.swift` (`CMMotionManager` 50 Гц `userAcceleration` + `gravity`, `CMAltimeter` `kPa * 10` → гПа, `CLLocationManager` с `allowsBackgroundLocationUpdates = true`). → Verify: на реальном iPhone при заблокированном экране 15+ мин пишутся события движения/давления в JSONL.
- [x] **6. Звук, TTS, вибрация и уведомления:** Реализовать `AlarmController.swift` (`AVAudioSession` с проверкой наушников, `AVAudioPlayer` crescendo, `AVSpeechSynthesizer` `ru-RU`, `CoreHaptics`, `.timeSensitive` + резервные `UNTimeIntervalNotificationTrigger` по ETA). → Verify: 4 режима `AlarmOutputMode` проверены на устройстве в наушниках и без.
- [x] **7. Координатор и Live Activity:** Реализовать `RideCoordinator.swift` (интеграция с KMP `MetroShared`, автопереход на пересадке, snooze 15 с, симуляция и реплей JSONL) и виджет `ActivityKit` + `AppIntents` (`+1 станция`, `Я пересел`, `Выхожу`, `Отложить 15 с`, `Стоп`). → Verify: симуляция обновляет экран блокировки и Dynamic Island.
- [x] **8. SwiftUI-экраны:** Собрать `MetroTheme` (светлая/тёмная/системная), `TabView` (Карта/Маршрут/Настройки), `InteractiveMetroMap` (`Canvas` + зум/пан), `RouteSelectionScreen`, `StationPickerSheet`, `ActiveRideScreen`, `AlarmOverlayView` (свайп-подтверждение) и `MetroPacksScreen` (импорт/экспорт JSON, режим разработчика). → Verify: проверить компиляцию в CI и UX на iPhone SE / Pro Max.
- [ ] **9. CI и полевые тесты с друзьями:** Подготовлены `.github/workflows/ios-ci.yml` (`macos-15`) и `iosApp/TESTING_CHECKLIST.md`; осталось запушить в GitHub, дождаться зелёного workflow и провести реальную поездку на iPhone друга. → Verify: зелёный workflow на GitHub; друзья подтверждают срабатывание будильника в метро.

## Done When
- [x] `:shared` и `:app` (Android) собираются и проходят все тесты локально на Windows.
- [ ] `.github/workflows/ios-ci.yml` проходит `:shared:iosSimulatorArm64Test`, собирает `MetroShared.xcframework` и `MetroAlarmIOS` на `macos-15`.
- [ ] Пройдена полевая проверка на реальном iPhone друга по [iosApp/TESTING_CHECKLIST.md](iosApp/TESTING_CHECKLIST.md).

## Notes
- **Ограничения iOS:** Wi-Fi BSSID и Cell-ID сканирование недоступно на публичных API iOS (`MovingApFilter` и `RadioFingerprintMatcher` остаются в `:shared` для Android и потенциальных BLE/iBeacon-якорей). На iOS основная навигация: `CoreMotion` + `CMAltimeter` + адаптивные перегоны + GPS на наземных станциях + ручная калибровка.
- **Фон и будильник:** `Background Modes (Location)` + `.timeSensitive` + резервные таймер-уведомления по ETA; для обхода бесшумного режима и экрана блокировки позже можно запросить entitlement **Critical Alerts** и добавить **AlarmKit** для iOS 26+.
- **Раздача друзьям без своего Mac/iPhone:** самый удобный путь — GitHub Actions (`macos-latest`) + Apple Developer Program (TestFlight). Без платного аккаунта друзья могут собрать проект из репозитория на своём Mac через бесплатный Xcode Personal Team (срок подписи — 7 дней).
