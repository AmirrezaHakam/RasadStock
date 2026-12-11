package org.example.project.domain.util

import kotlinx.datetime.LocalDateTime
import kotlin.time.Instant

// Read the device's civil time through WebKit/Chromium's built-in timezone database.
private fun localIso(epochMs: Double, zoneId: String?): String = js("""
    (() => {
        const parts = new Intl.DateTimeFormat('en-US', {
            timeZone: zoneId || undefined, hourCycle: 'h23',
            year: 'numeric', month: '2-digit', day: '2-digit',
            hour: '2-digit', minute: '2-digit', second: '2-digit'
        }).formatToParts(new Date(epochMs));
        const get = type => parts.find(part => part.type === type).value;
        return get('year') + '-' + get('month') + '-' + get('day') + 'T' +
            get('hour') + ':' + get('minute') + ':' + get('second');
    })()
""")

actual fun localShiftTime(instant: Instant, zoneId: String?): LocalDateTime =
    LocalDateTime.parse(localIso(instant.toEpochMilliseconds().toDouble(), zoneId))
