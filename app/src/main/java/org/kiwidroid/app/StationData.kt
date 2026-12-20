package org.kiwidroid.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.kiwidroid.core.*

/** Identical column origins on EVERY row, including the optional log row. No space padding. */
@Composable
internal fun StationData(rows: List<List<String>>, tag: String = "stationData") {
    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEachIndexed { row, cells ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cells.forEachIndexed { column, text ->
                    Text(text, Modifier.weight(listOf(0.44f, 0.30f, 0.26f)[column]).testTag("$tag-$row-$column"),
                        style = (if (row == 0 && column == 0) MaterialTheme.typography.titleSmall
                            else MaterialTheme.typography.bodySmall).copy(fontFeatureSettings = "tnum"))
                }
            }
        }
    }
}

internal fun authorizationText(period: MwPeriod?, power: Double?): String {
    if (period == null) return ""
    val label = when (period) { MwPeriod.DAY -> "Day"; MwPeriod.NIGHT -> "Night"; MwPeriod.CRITICAL -> "Critical" }
    return if (power == null || power <= 0) "$label off air" else
        "$label ${String.format(Locale.ROOT, "%.3f", power).trimEnd('0').trimEnd('.')} kW"
}

private fun pathText(skywave: Boolean?) = when (skywave) { true -> "Sky wave"; false -> "Ground wave"; null -> "" }
private fun distanceText(km: Double?, bearing: Double?) = km?.let {
    formatDistance(it) + (bearing?.let { deg -> " ${compassPoint(deg)}" } ?: "")
}.orEmpty()

internal fun stationData(station: MwStation, ranking: MwRanking?, now: Instant): List<List<String>> {
    val period = ranking?.period ?: mwPeriod(station.site, now)
    return listOf(
        listOf("${station.khz} kHz ${station.label}", station.format.orEmpty(), authorizationText(period, station.powerKw(period))),
        listOf(station.place, distanceText(ranking?.distanceKm, ranking?.bearingDeg), pathText(ranking?.takeIf { it.onAir }?.skywave)),
    )
}

private val LOG_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT).withZone(ZoneOffset.UTC)
internal fun logStationData(entry: LogEntry): List<List<String>> {
    val s = entry.station
    val frequency = formatKhz(entry.frequencyHz).trimEnd('0').trimEnd('.')
    val confidence = when (entry.confidence) { LogConfidence.HEARD_ID -> "C"; LogConfidence.TENTATIVE -> "T"; LogConfidence.UNIDENTIFIED -> "?" }
    return listOf(
        listOf("$frequency kHz ${s?.call ?: "Unidentified"}", s?.format.orEmpty(), authorizationText(s?.period, s?.powerKw)),
        listOf(s?.place.orEmpty(), distanceText(s?.distanceKm, s?.bearingDeg), pathText(s?.skywave)),
        listOf("$confidence ${LOG_STAMP.format(entry.utc)}", entry.rssiDbm?.let {
            String.format(Locale.ROOT, "%.1f dBm", it).replace('-', '−')
        } ?: "—", entry.mode.name + if (entry.receiverTrimHundredthsHz != 0) "\nRF ${formatReceiverTrim(entry.receiverTrimHundredthsHz)}" else ""),
    )
}
