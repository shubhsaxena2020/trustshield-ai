package ai.trustshield.android.input.qr

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class QrLuminanceFrameTest {
    @Test
    fun rotatesCameraLumaIntoUprightClockwiseOrder() {
        val frame = QrLuminanceFrame(
            width = 2,
            height = 3,
            y = byteArrayOf(1, 2, 3, 4, 5, 6),
            rotationDegrees = 90,
        )

        val source = frame.toUprightSource()

        assertEquals(3, source.width)
        assertEquals(2, source.height)
        assertArrayEquals(byteArrayOf(5, 3, 1, 6, 4, 2), source.matrix)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedFrameBeforeAllocatingRotationBuffer() {
        QrLuminanceFrame(1501, 1000, ByteArray(1), 0)
    }

    @Test
    fun downsamplesFullHdYPlaneToBoundedQrFrame() {
        val frame = QrLuminanceFrame.fromYPlane(
            width = 1920,
            height = 1080,
            yPlane = ByteBuffer.wrap(ByteArray(1920 * 1080) { 0x55 }),
            rowStride = 1920,
            pixelStride = 1,
            rotationDegrees = 0,
        )

        assertTrue(frame.width < 1920)
        assertTrue(frame.height < 1080)
        assertTrue(frame.width.toLong() * frame.height <= QrLuminanceFrame.MAX_PIXELS)
        assertEquals(frame.width * frame.height, frame.toUprightSource().matrix.size)
        assertEquals(0x55.toByte(), frame.toUprightSource().matrix.first())
    }
}
