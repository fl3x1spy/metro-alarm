package com.metroalarm.domain

/**
 * Текущее время в миллисекундах (Unix epoch).
 */
expect fun currentTimeMillis(): Long

/**
 * Стабильная точка входа для Swift/Obj-C без зависимости от имени `*Kt`-класса.
 */
object PlatformClock {
    fun currentTimeMillis(): Long = com.metroalarm.domain.currentTimeMillis()
}
