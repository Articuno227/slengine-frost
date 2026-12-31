package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.SlengineSettings
import org.json.JSONArray
import org.json.JSONObject

/** Same persisted setting schema for normal preferences and portable Frost backups. */
internal object SettingsJson {
    fun encode(s: SlengineSettings): JSONObject = JSONObject().apply {
        put("english", s.english)
        put("lang", s.lang)
        put("onlyPower11", s.onlyPower11)
        put("minBuffies", s.minBuffies)
        put("needGadget", s.needGadget)
        put("needStarPower", s.needStarPower)
        put("needHypercharge", s.needHypercharge)
        put("showBuild", s.showBuild)
        put("onlyFavorites", s.onlyFavorites)
        put("favorites", JSONArray(s.favoriteBrawlerKeys))
        put("lessComfortable", JSONArray(s.lessComfortableKeys))
        put("useAccountFamiliarity", s.useAccountFamiliarity)
        put("compactOverlay", s.compactOverlay)
        put("overlayFigures", s.overlayFigures)
        put("overlayMix", s.overlayMix)
        put("overlayColors", s.overlayColors)
        put("overlayNames", s.overlayNames)
        put("pickMessage", s.pickMessage)
        put("tapThrough", s.tapThrough)
        put("autoTapThrough", s.autoTapThrough)
        put("hideInMatch", s.hideInMatch)
        put("tapFade", s.tapFade)
        put("glass", s.glass)
        put("seeThrough", s.seeThrough)
        put("markGrid", s.markGrid)
        put("markStyle", s.markStyle.id)
        put("liveReminder", s.liveReminder)
        put("reduceMotion", s.reduceMotion)
        put("autoUpdate", s.autoUpdate)
        put("overlayStyle", s.overlayStyle.id)
    }

    fun decode(o: JSONObject): SlengineSettings {
        val favs = mutableListOf<String>()
        o.optJSONArray("favorites")?.let { arr ->
            for (i in 0 until arr.length()) favs.add(arr.optString(i))
        }
        val lessComfortable = mutableListOf<String>()
        o.optJSONArray("lessComfortable")?.let { arr ->
            for (i in 0 until arr.length()) {
                val k = BrawlerCatalog.canonicalKey(arr.optString(i))
                if (k.isNotBlank()) lessComfortable.add(k)
            }
        }
        return SlengineSettings(
            // Game data, factors and ranks could be set until 1.1.152. Old values are not read: nobody could change them back.
            english = o.optBoolean("english", false),
            lang = o.optString("lang", ""),
            onlyPower11 = o.optBoolean("onlyPower11", false),
            // Until 1.1.160 the Buffies only counted together with "Only Power 11".
            minBuffies = if (o.has("needGadget") || o.optBoolean("onlyPower11", false)) o.optInt("minBuffies", 0).coerceIn(0, 3) else 0,
            needGadget = o.optBoolean("needGadget", false),
            needStarPower = o.optBoolean("needStarPower", false),
            needHypercharge = o.optBoolean("needHypercharge", false),
            showBuild = o.optBoolean("showBuild", true),
            onlyFavorites = o.optBoolean("onlyFavorites", false),
            favoriteBrawlerKeys = favs,
            lessComfortableKeys = lessComfortable.distinct(),
            useAccountFamiliarity = o.optBoolean("useAccountFamiliarity", true),
            compactOverlay = o.optBoolean("compactOverlay", false),
            overlayFigures = o.optBoolean("overlayFigures", false),
            overlayMix = o.optBoolean("overlayMix", false),
            overlayColors = o.optBoolean("overlayColors", false),
            overlayNames = o.optBoolean("overlayNames", true),
            pickMessage = o.optBoolean("pickMessage", true),
            tapThrough = o.optBoolean("tapThrough", true),
            autoTapThrough = o.optBoolean("autoTapThrough", true),
            hideInMatch = o.optBoolean("hideInMatch", false),
            tapFade = o.optInt("tapFade", SlengineSettings.DEFAULT_FADE).coerceIn(SlengineSettings.MIN_FADE, SlengineSettings.MAX_FADE),
            glass = o.optInt("glass", SlengineSettings.MAX_GLASS).coerceIn(0, SlengineSettings.MAX_GLASS),
            seeThrough = o.optBoolean("seeThrough", true),
            markGrid = o.optBoolean("markGrid", true),
            markStyle = com.slesdrafts.slengine.model.MarkStyle.of(o.optString("markStyle", "")),
            liveReminder = o.optBoolean("liveReminder", false),
            reduceMotion = o.optBoolean("reduceMotion", false),
            autoUpdate = o.optBoolean("autoUpdate", true),
            overlayStyle = com.slesdrafts.slengine.model.OverlayStyle.of(o.optString("overlayStyle", ""))
        )
    }
}
