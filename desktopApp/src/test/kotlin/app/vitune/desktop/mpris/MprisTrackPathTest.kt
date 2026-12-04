package app.vitune.desktop.mpris

import app.vitune.shared.core.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals

class MprisTrackPathTest {
    @Test
    fun `uses a valid object path for simple ids`() {
        val song = Song(id = "dQw4w9WgXcQ", title = "Example")

        assertEquals(
            "/app/vitune/track/v_dQw4w9WgXcQ",
            MprisService.trackPath(song)
        )
    }

    @Test
    fun `replaces characters that are invalid in object paths`() {
        val song = Song(id = "a/b-c.d", title = "Example")

        assertEquals(
            "/app/vitune/track/v_a_b_c_d",
            MprisService.trackPath(song)
        )
    }
}
