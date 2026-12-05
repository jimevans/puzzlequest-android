package com.questoffscreen.questoffscreen

import androidx.test.platform.app.InstrumentationRegistry
import com.questoffscreen.questoffscreen.ui.decodePicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

/** Decoding a puzzle's picture, which needs Android's own decoder, so it runs on the emulator. */
class RemoteImageTest {
    private fun asset(name: String) =
        InstrumentationRegistry
            .getInstrumentation()
            .context.assets
            .open(name)
            .use { it.readBytes() }

    @Test
    fun aPhotoTakenUprightIsShownUpright() {
        // Stored 40 wide and 20 high, as a phone held upright saves a photo,
        // with EXIF orientation 6: turn a quarter turn clockwise to show.
        val picture = decodePicture(asset("sideways.jpg"))
        assertEquals(20, picture.width)
        assertEquals(40, picture.height)
    }

    @Test
    fun somethingThatIsNotAPictureIsRefused() {
        assertThrows(IOException::class.java) { decodePicture("not a picture".toByteArray()) }
    }
}
