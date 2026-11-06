package org.kiwidroid.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class StationDataTest {
    @get:Rule val rule = createComposeRule()

    @Test fun alignedColumnsAtPhoneWidthsAndLargeFonts() {
        val scale = mutableStateOf(1f)
        val width = mutableStateOf(360)
        val rows = listOf(
            listOf("1650 kHz CINA", "South Asian Community", "Night 0.68 kW"),
            listOf("Mississauga, ON, CA", "358 km NE", "Sky wave"),
            listOf("T 2026-11-14 23:03", "−57 dBm", "USB"),
        )
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, scale.value)) {
                MaterialTheme { Box(Modifier.width(width.value.dp)) { StationData(rows, "grid") } }
            }
        }
        for (w in listOf(224, 272, 320, 360)) for (s in listOf(1f, 1.6f, 2f)) {
            rule.runOnIdle { width.value = w; scale.value = s }
            rule.waitForIdle()
            val grid = rule.onNodeWithTag("grid").fetchSemanticsNode().boundsInRoot
            for (column in 0..2) {
                val first = rule.onNodeWithTag("grid-0-$column").fetchSemanticsNode().boundsInRoot
                for (row in 0..2) {
                    val cell = rule.onNodeWithTag("grid-$row-$column").assertTextEquals(rows[row][column])
                        .fetchSemanticsNode().boundsInRoot
                    assertEquals("Column $column, width $w, font $s", first.left, cell.left, 1f)
                    assertEquals(first.right, cell.right, 1f)
                    assertTrue(cell.height > 0f && cell.left >= grid.left && cell.right <= grid.right)
                }
            }
        }
    }
}
