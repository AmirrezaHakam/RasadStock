package org.example.project.domain.util

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

actual fun localShiftTime(instant: Instant, zoneId: String?): LocalDateTime =
    instant.toLocalDateTime(zoneId?.let { TimeZone.of(it) } ?: TimeZone.currentSystemDefault())
