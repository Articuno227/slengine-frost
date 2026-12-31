package com.slesdrafts.slengine.model

import kotlin.math.min

/** The OS window alpha is the single source of transparency while taps pass through. */
internal object TapThroughPolicy {
    fun opacity(fade: Int, systemMaximum: Float): Float =
        min((100 - fade.coerceIn(SlengineSettings.MIN_FADE, SlengineSettings.MAX_FADE)) / 100f,
            systemMaximum.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: .8f)

    /** Glass remains a separate background effect only when the window is interactive. */
    fun backgroundGlass(glass: Int, locked: Boolean): Int =
        if (locked) 0 else glass.coerceIn(0, SlengineSettings.MAX_GLASS)

    /** Called only for accepted live snapshots, after the held-draft guards. */
    fun onAcceptedDraft(settings: SlengineSettings, phase: DraftPhase, freshDraft: Boolean): SlengineSettings =
        if (freshDraft && phase != DraftPhase.FINISHED && settings.autoTapThrough && !settings.tapThrough)
            settings.copy(tapThrough = true)
        else settings
}
