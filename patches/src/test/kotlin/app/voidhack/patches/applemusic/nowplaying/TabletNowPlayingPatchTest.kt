package app.voidhack.patches.applemusic.nowplaying

import app.morphe.patcher.patch.OptionException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletNowPlayingPatchTest {
    private val options = tabletNowPlayingPatch.options
    private val layout = options["splitLayout"]

    @After fun resetLayout() = layout.reset()

    @Test fun classicIsTheDefaultSplitLayout() {
        assertEquals("Split layout", layout.title)
        assertTrue(layout.required)
        assertEquals("classic", layout.default)
        assertEquals("classic", layout.value)
        assertEquals(mapOf("Classic" to "classic", "iPadOS" to "ipados"), layout.values)
    }

    @Test fun acceptsBothLayoutsRegardlessOfCase() {
        for (value in listOf("classic", "ipados", "Classic", "iPadOS", "IPADOS")) {
            options["splitLayout"] = value
            assertEquals(value, layout.value)
        }
    }

    @Test fun rejectsUnknownAndEmptyLayouts() {
        for (value in listOf("ipad", "default", "")) {
            assertThrows(OptionException.ValueValidationException::class.java) {
                options["splitLayout"] = value
            }
            assertEquals("classic", layout.value)
        }
    }
}
