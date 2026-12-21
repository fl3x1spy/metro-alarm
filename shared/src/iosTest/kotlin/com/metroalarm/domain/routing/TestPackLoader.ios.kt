package com.metroalarm.domain.routing

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

@OptIn(ExperimentalForeignApi::class)
actual fun loadSpbPackJson(): String {
    val fm = NSFileManager.defaultManager
    val candidates = listOf(
        "app/src/main/assets/packs/spb_metro_pack.json",
        "../app/src/main/assets/packs/spb_metro_pack.json",
        "../../app/src/main/assets/packs/spb_metro_pack.json",
        "${fm.currentDirectoryPath}/app/src/main/assets/packs/spb_metro_pack.json",
        "${fm.currentDirectoryPath}/../app/src/main/assets/packs/spb_metro_pack.json"
    )
    val path = candidates.firstOrNull { fm.fileExistsAtPath(it) }
        ?: error("Не найден spb_metro_pack.json (cwd=${fm.currentDirectoryPath})")
    return NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null)
        ?: error("Не удалось прочитать $path")
}
