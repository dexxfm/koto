package io.github.erkko68.koto.interop

import java.nio.ByteBuffer

// C's pointers, [size] bytes wide, as the Longs Kotlin holds.

/**
 * The pointer in [bits], from which C may have left out the upper half: sign-extended where it has 4 bytes, as the JNI
 * forwarders return one, so that a pointer is the same Long whichever way it came.
 */
internal fun pointerOf(bits: Long, size: Int): Long = if (size == 4) bits.toInt().toLong() else bits

/** Writes [pointers] as C's array of them. */
internal fun ByteBuffer.putPointers(pointers: List<Long>, size: Int) {
    pointers.forEach { if (size == 4) putInt(it.toInt()) else putLong(it) }
}

/** The first [count] of C's array of pointers. */
internal fun ByteBuffer.getPointers(count: Int, size: Int): List<Long> = List(count) { if (size == 4) pointerOf(getInt().toLong(), size) else getLong() }
