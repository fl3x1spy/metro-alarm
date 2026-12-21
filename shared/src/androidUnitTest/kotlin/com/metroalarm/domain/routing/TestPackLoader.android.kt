package com.metroalarm.domain.routing

import java.io.File

actual fun loadSpbPackJson(): String {
    val candidates = listOf(
        File("../app/src/main/assets/packs/spb_metro_pack.json"),
        File("app/src/main/assets/packs/spb_metro_pack.json")
    )
    return candidates.first { it.exists() }.readText(Charsets.UTF_8)
}
