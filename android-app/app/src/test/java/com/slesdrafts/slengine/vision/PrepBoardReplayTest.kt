package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.vision.core.PrepBoard
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Every picture of the folder PREP_REPLAY through [PrepBoard]; recordings show player names and stay out of the project. */
class PrepBoardReplayTest {
    @Test fun replay() {
        val dir = System.getenv("PREP_REPLAY")?.let(::File)
        assumeTrue(dir?.isDirectory == true)
        val out = StringBuilder()
        var board = PrepBoard(); var from = ""; var last: PrepBoard.Look? = null
        dir!!.listFiles()!!.filter { it.extension in setOf("jpg", "png") }.sortedBy { it.name }.forEach { f ->
            val (px, w, h) = TestAssets.decode(f)
            if (f.name.take(2) != from) { from = f.name.take(2); board = PrepBoard(); last = null }
            val pixel = { x: Int, y: Int -> px[y * w + x] }
            val b = PrepBoard.find(w, h, pixel) ?: return@forEach
            val l = PrepBoard.look(b, pixel)
            val same = last?.let { o -> List(3) { "%.2f".format(PrepBoard.likeness(o.rows[it], l.rows[it])) } }
            val across = List(3) { "%.2f".format(PrepBoard.likeness(l.rows[it], l.rows[(it + 1) % 3])) }
            val changed = board.see(l)
            out.append("${f.name} ${b.x},${b.y} ${b.width}x${b.height} own=${l.ownRow} same=$same across=$across slot=${board.slot} seen=${board.seen}${if (changed) " CHANGED" else ""}\n")
            last = l
        }
        File(dir, "prep.txt").writeText(out.toString())
    }
}
