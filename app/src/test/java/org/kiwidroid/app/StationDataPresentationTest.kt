package org.kiwidroid.app

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import org.kiwidroid.core.*

class StationDataPresentationTest {
    private val entry = LogEntry(utc = Instant.parse("2026-11-14T23:03:00Z"), receiverName = "Test", receiverUrl = "http://localhost:8073",
        receiverLocation = null, frequencyHz = 1_650_000, mode = Mode.USB, passband = Mode.USB.defaultPassband,
        rssiDbm = -57.0, rssiMinDbm = null, rssiMaxDbm = null,
        station = LoggedStation(1, 1650, "CINA", "Mississauga, ON, CA", "South Asian Community", 358.0, 45.0,
            MwPeriod.NIGHT, 0.68, true), confidence = LogConfidence.TENTATIVE)

    @Test fun snapshotFieldsOccupyTheSameColumnsAsStationRows() {
        val rows = logStationData(entry)
        assertEquals(listOf("1650 kHz CINA", "South Asian Community", "Night 0.68 kW"), rows[0])
        assertEquals(listOf("Mississauga, ON, CA", "358 km NE", "Sky wave"), rows[1])
        assertEquals(listOf("T 2026-11-14 23:03", "−57.0 dBm", "USB"), rows[2])
        assertTrue(logStationData(entry.copy(confidence = LogConfidence.HEARD_ID))[2][0].startsWith("C "))
    }

    @Test fun missingHistoricalFieldsStayBlankAndMissingRssiIsNotZero() {
        val rows = logStationData(entry.copy(station = LoggedStation(null, null, "CINA"), rssiDbm = null,
            confidence = LogConfidence.UNIDENTIFIED))
        assertEquals("", rows[0][2])
        assertEquals("", rows[1][2])
        assertEquals("—", rows[2][1])
        assertTrue(rows[2][0].startsWith("? "))
    }
}
