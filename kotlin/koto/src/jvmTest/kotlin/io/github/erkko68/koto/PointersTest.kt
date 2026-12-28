package io.github.erkko68.koto

import io.github.erkko68.koto.interop.getPointers
import io.github.erkko68.koto.interop.pointerOf
import io.github.erkko68.koto.interop.putPointers
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals

/** Arrays of pointers at both widths, without the native library. */
class PointersTest {
    private fun buffer(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)

    // As the JNI forwarders return them, `(jlong)(intptr_t) p`: the second is above 2 GB, so negative.
    private val narrow = listOf(0x12345678L, 0xF2345678L.toInt().toLong(), 0L)

    @Test
    fun fourBytesEachWhereAPointerHasFour() {
        val array = buffer(12).apply { putPointers(narrow, 4) }
        assertEquals(12, array.position())
        array.flip()
        assertEquals(listOf(0x12345678, 0xF2345678L.toInt(), 0), List(3) { array.getInt(it * 4) })
        assertEquals(narrow, array.getPointers(3, 4))
    }

    @Test
    fun eightBytesEachWhereAPointerHasEight() {
        val wide = listOf(0x7F1234567890L, 0L, 0x12345678L)
        val array = buffer(24).apply { putPointers(wide, 8) }
        assertEquals(24, array.position())
        array.flip()
        assertEquals(wide, array.getPointers(3, 8))
    }

    /** A callback's slot holds a 4-byte pointer zero-extended (Bridge.hpp's slot). */
    @Test
    fun aPointerIsTheSameWhicheverWayItCame() {
        assertEquals(narrow[1], pointerOf(0xF2345678L, 4))
        assertEquals(0xF2345678L, pointerOf(0xF2345678L, 8))
    }
}
