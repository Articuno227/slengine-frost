package com.slesdrafts.slengine.engine

import java.io.DataInputStream

/** DCQ payload after the four labels. Reconstruct the same dense arrays once on loading;
 *  neither advice math nor its constant-time pair lookup sees a changed representation. */
internal object RankedBinary {
    const val DCQ1 = 0x44435131
    const val DCQ2 = 0x44435132

    data class Scores(val base: ShortArray, val pairs: ShortArray)

    fun read(input: DataInputStream, magic: Int, maps: Int, width: Int): Scores {
        require(maps in 1..128 && width in 1..200)
        require(magic == DCQ1 || magic == DCQ2)
        val count = maps * width
        val base = ShortArray(count) { input.readShort() }
        val side = count * width
        val pairs = if (magic == DCQ1) {
            ShortArray(2 * side) { input.readShort() }
        } else {
            ShortArray(2 * side).also { out ->
                val blockSize = width * width
                // Ally matrices are symmetric; their diagonal retains the real residual.
                for (map in 0 until maps) {
                    val block = map * blockSize
                    for (row in 0 until width) {
                        for (col in row until width) {
                            val value = input.readShort()
                            out[block + row * width + col] = value
                            out[block + col * width + row] = value
                        }
                    }
                }
                // Opponent matrices are antisymmetric with a zero diagonal. Reject an
                // unrepresentable negation rather than silently wrapping -32768.
                for (map in 0 until maps) {
                    val block = side + map * blockSize
                    for (row in 0 until width) {
                        for (col in row + 1 until width) {
                            val value = input.readShort()
                            require(value != Short.MIN_VALUE)
                            out[block + row * width + col] = value
                            out[block + col * width + row] = (-value.toInt()).toShort()
                        }
                    }
                }
            }
        }
        require(input.read() == -1)
        return Scores(base, pairs)
    }
}
