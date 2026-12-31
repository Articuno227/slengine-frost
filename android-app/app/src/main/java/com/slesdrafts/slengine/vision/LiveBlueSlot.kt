package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.vision.core.NamePlace
import com.slesdrafts.slengine.vision.core.NormRect

/** One OCR anchor per player, followed on the frames already accepted by Live. */
internal class LiveBlueSlot {
    private val place = NamePlace()
    private var account: String? = null
    private var map: String? = null
    private var phase: DraftPhase? = null
    private var lastOcrMs = 0L
    private var tries = 0
    var slot: Int? = null
        private set
    val moving get() = place.moving && phase != DraftPhase.FINISHED

    fun reset() {
        account = null
        map = null
        phase = null
        lastOcrMs = 0L
        tries = 0
        slot = null
        place.reset()
    }

    fun interrupt() = place.interrupt()

    fun read(board: DraftSnapshot, name: String?, nowMs: Long, resumed: Boolean, allowOcr: Boolean,
             shapes: () -> List<NamePlace.Shape?>, recognize: (String) -> Int?): Int? {
        if (name.isNullOrBlank()) {
            if (account != null) reset()
            return null
        }
        if (resumed || map != board.mapKey || account != name ||
            board.phase == DraftPhase.BAN && phase != DraftPhase.BAN) {
            reset()
            account = name
            map = board.mapKey
        }
        if (phase == DraftPhase.BAN && board.phase == DraftPhase.PICK) tries = 0
        phase = board.phase

        // Read on each processed picture. Waiting another 600 ms can miss the entire turn.
        val rows = if (place.knows) shapes() else null
        if (rows != null) {
            val verified = place.confirmed(rows)
            if (verified == null && slot != null) lastOcrMs = nowMs
            slot = verified
            if (slot != null || place.moving) return slot
        }
        // Keep the original OCR budget. Do not turn a pending move into an early OCR retry.
        if (allowOcr && tries < 10 && nowMs - lastOcrMs >= (if (tries < 3) 1_400L else 5_000L)) {
            lastOcrMs = nowMs
            tries++
            recognize(name)?.let { index ->
                place.learn(rows ?: shapes(), index)
                if (place.knows) slot = index
            }
        }
        return slot
    }

    companion object {
        /** The HUD may cover the name while leaving the portrait and checkmark unobscured. */
        fun covered(strip: NormRect, windows: List<NormRect>): Boolean = windows.any {
            it.x < strip.x + strip.width && it.x + it.width > strip.x &&
                it.y < strip.y + strip.height && it.y + it.height > strip.y
        }
    }
}
