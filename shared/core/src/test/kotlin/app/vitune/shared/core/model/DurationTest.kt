package app.vitune.shared.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DurationTest {
    @Test
    fun `parses minutes and seconds`() {
        assertEquals(245, parseDurationText("4:05"))
        assertEquals(59, parseDurationText("0:59"))
    }

    @Test
    fun `parses hours`() {
        assertEquals(3_723, parseDurationText("1:02:03"))
    }

    @Test
    fun `rejects malformed values`() {
        assertNull(parseDurationText(null))
        assertNull(parseDurationText(""))
        assertNull(parseDurationText("4"))
        assertNull(parseDurationText("4:xx"))
        assertNull(parseDurationText("-1:20"))
    }

    @Test
    fun `formats durations`() {
        assertEquals("4:05", formatDuration(245))
        assertEquals("1:02:03", formatDuration(3_723))
        assertEquals("--:--", formatDuration(null))
    }
}
