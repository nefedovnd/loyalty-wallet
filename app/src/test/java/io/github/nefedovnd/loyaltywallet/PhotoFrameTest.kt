package io.github.nefedovnd.loyaltywallet

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoFrameTest {
    @Test
    fun wideImageCoversFrameByDefaultAndCanBeShownWhole() {
        val geometry = PhotoGeometry(800, 200, 320f, 200f)
        val cover = geometry.place(PhotoFrame())
        assertEquals(-240f, cover.left, .01f)
        assertEquals(0f, cover.top, .01f)
        assertEquals(800f, cover.width, .01f)
        assertEquals(200f, cover.height, .01f)
        val fit = geometry.place(PhotoFrame(zoom = geometry.fitZoom))
        assertEquals(0f, fit.left, .01f)
        assertEquals(60f, fit.top, .01f)
        assertEquals(320f, fit.width, .01f)
        assertEquals(80f, fit.height, .01f)
    }

    @Test
    fun panningStopsAtTheEdgeAndUsesTheSameCropAtEveryDisplaySize() {
        val geometry = PhotoGeometry(800, 200, 320f, 200f)
        val frame = geometry.transform(PhotoFrame(), 1f, 500f, 50f, 160f, 100f)
        assertEquals(PhotoFrame(zoom = 1f, offsetX = 1f), frame)
        assertEquals(0f, geometry.place(frame).left, .01f)
        assertEquals(0f, PhotoGeometry(800, 200, 160f, 100f).place(frame).left, .01f)
    }

    @Test
    fun eachSideKeepsItsOwnFrameAndOldCardsDefaultToCover() {
        val oldCard = WalletCard(name = "Test", front = "a".repeat(64) + ".jpg", back = "b".repeat(64) + ".jpg")
        val restored = WalletCard.fromJson(oldCard.json())
        assertEquals(PhotoFrame(), restored.frontFrame)
        assertEquals(PhotoFrame(), restored.backFrame)
        val edited = oldCard.copy(frontFrame = PhotoFrame(.5f), backFrame = PhotoFrame(1.8f, -.3f, .4f))
        assertEquals(edited, WalletCard.fromJson(edited.json()))
    }
}
