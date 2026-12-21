#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

echo "==> 1. Синхронизация схемы метро"
cp -f app/src/main/assets/packs/spb_metro_pack.json iosApp/MetroAlarmIOS/Resources/spb_metro_pack.json

echo "==> 2. Тесты KMP и сборка MetroShared.xcframework"
./gradlew :shared:iosSimulatorArm64Test :shared:assembleMetroSharedXCFramework --no-daemon

rm -rf iosApp/Frameworks/MetroShared.xcframework
mkdir -p iosApp/Frameworks
cp -R shared/build/XCFrameworks/debug/MetroShared.xcframework iosApp/Frameworks/MetroShared.xcframework

echo "==> 3. Проверка XcodeGen"
if ! command -v xcodegen >/dev/null 2>&1; then
  if command -v brew >/dev/null 2>&1; then
    brew install xcodegen
  else
    echo "Установите Homebrew или XcodeGen: https://github.com/yonaskolb/XcodeGen"
    exit 1
  fi
fi

echo "==> 4. Генерация Xcode-проекта"
cd iosApp
xcodegen generate

echo "==> Готово! Открываю MetroAlarmIOS.xcodeproj в Xcode"
echo "    В Signing & Capabilities выберите свою команду (Personal Team) для MetroAlarmIOS и MetroAlarmWidgets."
open MetroAlarmIOS.xcodeproj
