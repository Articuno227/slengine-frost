package com.slesdrafts.slengine.vision

import android.content.Context
import java.io.File

/**
 * App-wide reference vectors (`sle-ref.json` + `live-standard.json` + `bs-live-muster`), backed by the
 * iOS-exact [ReferenceEngine].
 *
 * The previous loader expected objects keyed by brawler (`{"b":{…},"r":{…},"x":{…}}`), but the files are
 * `{"p":[{k,v:base64}],"pb":[…]}` and `{"p":[{k,v:[…]}],"b":[…]}`. It loaded 0 references, so every slot
 * was seen as "locked" but never matched to a brawler – only the map (OCR) was recognized.
 */
object ReferenceMatcher {
    /** Shared engine (also used directly by [com.slesdrafts.slengine.vision.core.DraftFrameAnalyzer]). */
    val engine = ReferenceEngine()
    private var loadedBundled = false
    private var cacheDir: File? = null
    val catalogVersion: Int get() = engine.catalogVersion

    val totalReferenceCount: Int get() = engine.referenceCount

    /** Cached network copies first (newer), bundled assets otherwise. */
    fun loadBundledIfNeeded(context: Context) {
        synchronized(this) {
            if (loadedBundled) return
            loadedBundled = true
            cacheDir = context.applicationContext.cacheDir
        }
        fun asset(name: String) = runCatching { context.assets.open(name).bufferedReader().use { it.readText() } }.getOrNull()
        if (readCache("sle-ref.json")?.let { engine.loadRef(it) } != true) {
            asset("sle-ref.json")?.let { engine.loadRef(it) }
        }
        // Bundled first, then the cache: a cached online set that is older than the bundled one is rejected.
        asset("live-standard.json")?.let { engine.loadStandard(it) }
        readCache("live-standard.json")?.let { engine.loadStandard(it) }
        readCache("community.json")?.let { engine.loadCommunity(it) }
    }

    /** JVM unit tests (no assets / Context). */
    fun loadFromJsonText(sleRef: String?, liveStandard: String?) {
        synchronized(this) { loadedBundled = true }
        sleRef?.let { engine.loadRef(it) }
        liveStandard?.let { engine.loadStandard(it) }
    }

    /** A single explicitly requested reference file; never downloads here. Invalid files
     * leave bundled / previously cached data in effect. */
    internal fun saveManualReference(context: Context, text: String, baseCatalog: Boolean): Boolean {
        loadBundledIfNeeded(context)
        val name = if (baseCatalog) "sle-ref.json" else "live-standard.json"
        val accepted = if (baseCatalog) engine.loadRef(text) else engine.loadStandard(text)
        if (!accepted) return false
        val dir = cacheDir ?: return true
        return runCatching {
            val temp = File(dir, "refs-$name.new")
            val target = File(dir, "refs-$name")
            temp.writeText(text)
            if (!temp.renameTo(target)) {
                temp.delete()
                false
            } else true
        }.getOrDefault(false)
    }

    private fun readCache(name: String): String? = cacheDir?.let { File(it, "refs-$name") }?.takeIf { it.isFile }?.let {
        runCatching { it.readText() }.getOrNull()
    }

    fun dotProduct(a: FloatArray, b: FloatArray): Float = ReferenceEngine.dotProduct(a, b)

    fun hasRealPortraitChannels(vec: FloatArray, isBlue: Boolean): Boolean = ReferenceEngine.hasRealPortraitChannels(vec, isBlue)

    fun matchPick(featureVectors: List<FloatArray>, isBlue: Boolean, excludedKeys: Set<String> = emptySet()): ReferenceMatch? =
        engine.matchPick(featureVectors, isBlue, excludedKeys)

    fun matchBan(featureVectors: List<FloatArray>, isBlueSide: Boolean, excludedKeys: Set<String> = emptySet()): ReferenceMatch? =
        engine.matchBan(featureVectors, emptyList(), isBlueSide, excludedKeys)

    fun matchMap(featureVectors: List<FloatArray>, modeColorHint: String?): ReferenceMatch? =
        engine.matchMap(featureVectors, modeColorHint)
}
