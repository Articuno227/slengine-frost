package com.slesdrafts.slengine.service

import android.content.Context
import android.graphics.Bitmap
import com.slesdrafts.slengine.model.BrawlerCatalog
import org.json.JSONObject
import java.util.Base64

/**
 * Tiny offline face portraits from the already-bundled grid-recognition reference.
 * An uncached provisional recommendation must never trigger a new portrait request.
 * Decode once on the existing background initialization, and prefer the normal
 * cached portrait when it is present. No screenshots or new APK assets.
 */
internal object FrostPortraitFallback {
    @Volatile private var faces: Map<String, Bitmap> = emptyMap()

    fun prepare(context: Context) {
        if (faces.isNotEmpty()) return
        val decoded = runCatching {
            val refs = JSONObject(context.assets.open("grid-ref.json").bufferedReader().use { it.readText() })
            val w = refs.getInt("w")
            val h = refs.getInt("h")
            require(w == 24 && h == 22)
            val entries = refs.getJSONArray("p")
            require(entries.length() in 1..200)
            buildMap {
                for (i in 0 until entries.length()) {
                    val entry = entries.getJSONObject(i)
                    val key = BrawlerCatalog.canonicalKey(entry.getString("k"))
                    if (BrawlerCatalog.info(key) == null || containsKey(key)) continue
                    val raw = Base64.getDecoder().decode(entry.getString("v"))
                    if (raw.size != w * h * 3) continue
                    val colors = IntArray(w * h) { p ->
                        (0xff000000.toInt() or ((raw[3*p].toInt() and 255) shl 16) or
                                ((raw[3*p+1].toInt() and 255) shl 8) or (raw[3*p+2].toInt() and 255))
                    }
                    put(key, Bitmap.createBitmap(colors, w, h, Bitmap.Config.ARGB_8888))
                }
            }
        }.getOrDefault(emptyMap())
        faces = decoded
    }

    fun get(key: String): Bitmap? = faces[BrawlerCatalog.canonicalKey(key)]
}
