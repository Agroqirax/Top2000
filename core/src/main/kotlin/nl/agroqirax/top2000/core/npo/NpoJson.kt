package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.json.Json
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Lenient JSON config: NPO adds/removes fields without notice, so never fail on unknown keys. */
val NpoJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    isLenient = true
}

/** The Top 2000 is broadcast (and NPO timestamps are written) in Dutch local time. */
val AMSTERDAM: ZoneId = ZoneId.of("Europe/Amsterdam")

private val NPO_LOCAL_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

/** Parses NPO's "2025-12-27 13:51:01" local timestamps to epoch seconds; null when absent/malformed. */
fun parseNpoLocalTime(value: String?): Long? {
    if (value.isNullOrBlank()) return null
    return runCatching {
        LocalDateTime.parse(value.trim(), NPO_LOCAL_FORMAT).atZone(AMSTERDAM).toEpochSecond()
    }.getOrNull()
}
