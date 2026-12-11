package org.example.project.domain.util

import kotlinx.datetime.LocalDateTime
import kotlin.time.Instant

// Read the device's civil time through WebKit/Chromium's built-in timezone database.
private fun localIso(epochMs: Double, zoneId: String?): String = js("""
    (() => {
        const formatter = new Intl.DateTimeFormat('en-US', {
            timeZone: zoneId || undefined, hourCycle: 'h23',
            year: 'numeric', month: '2-digit', day: '2-digit',
            hour: '2-digit', minute: '2-digit', second: '2-digit'
        });
        const date = new Date(epochMs);
        const iso = (year, month, day, hour, minute, second, period) => {
            const hours = period ? Number(hour) % 12 + (period === 'PM' ? 12 : 0) : Number(hour) % 24;
            const twoDigits = value => ('0' + value).slice(-2);
            return year + '-' + twoDigits(month) + '-' + twoDigits(day) + 'T' +
                twoDigits(hours) + ':' + twoDigits(minute) + ':' + twoDigits(second);
        };

        if (typeof formatter.formatToParts === 'function') {
            const parts = formatter.formatToParts(date);
            const get = type => {
                const part = parts.find(part => part.type === type);
                return part && part.value;
            };
            return iso(get('year'), get('month'), get('day'), get('hour'),
                get('minute'), get('second'), get('dayPeriod'));
        }

        // en-US uses month/day/year and may show AM/PM if hourCycle is unsupported.
        const fields = formatter.format(date).match(/\d+|[AP]M/gi);
        return iso(fields[2], fields[0], fields[1], fields[3], fields[4], fields[5],
            fields[6] && fields[6].toUpperCase());
    })()
""")

actual fun localShiftTime(instant: Instant, zoneId: String?): LocalDateTime =
    LocalDateTime.parse(localIso(instant.toEpochMilliseconds().toDouble(), zoneId))
