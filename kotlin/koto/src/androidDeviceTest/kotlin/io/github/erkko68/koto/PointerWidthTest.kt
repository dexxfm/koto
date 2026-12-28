package io.github.erkko68.koto

import android.os.Process
import io.github.erkko68.koto.interop.KotoJni
import io.github.erkko68.koto.interop.interopScope
import io.github.erkko68.koto.interop.readPointers
import kotlin.test.Test
import kotlin.test.assertEquals

/** Arrays of pointers in native memory, as wide as the process's own: 4 bytes on armeabi-v7a. */
class PointerWidthTest {
    @Test
    fun anArrayOfPointersIsAsWideAsCs() {
        val size = if (Process.is64Bit()) 8 else 4
        assertEquals(size, KotoJni.pointerSize)
        val pointers = List(3) { KotoJni.alloc(16) }
        interopScope {
            val array = toInterop(pointers)
            val memory = KotoJni.buffer(array, 3 * size)
            pointers.forEachIndexed { i, p ->
                if (size == 4) assertEquals(p.toInt(), memory.getInt(i * 4)) else assertEquals(p, memory.getLong(i * 8))
            }
            assertEquals(pointers.map { if (size == 4) it.toInt().toLong() else it }, readPointers(array, 3))
        }
        pointers.forEach(KotoJni::free)
    }
}
