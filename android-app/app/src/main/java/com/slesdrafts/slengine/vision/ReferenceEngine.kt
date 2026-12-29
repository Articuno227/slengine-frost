package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.MapCatalog
import com.slesdrafts.slengine.util.MiniJson
import com.slesdrafts.slengine.util.jsonArray
import com.slesdrafts.slengine.util.jsonObject
import java.util.Base64
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Contiguous row-major float matrix (`rows × dim`) with precomputed integer key IDs for zero-allocation matching. */
internal class ReferenceMatrix(val keys: List<String>, val data: FloatArray, val dim: Int) {
    val count: Int get() = keys.size
    val isEmpty: Boolean get() = keys.isEmpty()

    /** Distinct keys in first-seen order and per-row IDs mapping into [uniqueKeys]. */
    val uniqueKeys: Array<String>
    val keyIds: IntArray
    val keySet: Set<String>

    @Volatile private var cachedLower: ReferenceMatrix? = null

    init {
        if (keys.isEmpty()) {
            uniqueKeys = emptyArray()
            keyIds = IntArray(0)
            keySet = emptySet()
        } else {
            val map = LinkedHashMap<String, Int>(min(keys.size, 140) * 2)
            val ids = IntArray(keys.size)
            for (i in keys.indices) {
                val k = keys[i]
                var id = map[k]
                if (id == null) {
                    id = map.size
                    map[k] = id
                }
                ids[i] = id
            }
            uniqueKeys = map.keys.toTypedArray()
            keyIds = ids
            keySet = map.keys
        }
    }

    /** Cached matrix with the top 3 of 10 rows removed and renormalized (for red-side ban matching). */
    fun lowerPart(): ReferenceMatrix {
        cachedLower?.let { return it }
        if (dim != 300) return this
        synchronized(this) {
            cachedLower?.let { return it }
            val subDim = dim - 90
            val out = FloatArray(count * subDim)
            for (i in 0 until count) ReferenceEngine.fillLowerPart(data, i * dim, dim, out, i * subDim)
            return ReferenceMatrix(keys, out, subDim).also { cachedLower = it }
        }
    }

    /** This set plus the brawlers only [other] knows. */
    fun withMissingFrom(other: ReferenceMatrix): ReferenceMatrix {
        if (other.dim != dim) return this
        val extra = other.keys.indices.filter { other.keys[it] !in keySet }
        if (extra.isEmpty()) return this
        val all = data.copyOf(data.size + extra.size * dim)
        extra.forEachIndexed { n, i -> other.data.copyInto(all, data.size + n * dim, i * dim, (i + 1) * dim) }
        return ReferenceMatrix(keys + extra.map { other.keys[it] }, all, dim)
    }

    companion object {
        val EMPTY = ReferenceMatrix(emptyList(), FloatArray(0), 300)
    }
}

data class ReferenceMatch(val key: String, val score: Float, val secondScore: Float)

/**
 * Engine of [ReferenceMatcher], port of `Shared/Vision/ReferenceMatcher.swift`: 10×10 RGB portrait vectors, cosine matching
 * across shift grids, sources `sle-ref.json` (`p`/`pb`), `live-standard.json` (`p`/`b`/`m`) and the
 * community vectors of `bs-live-muster` (`p2`/`b2`/`m2`). Thresholds are identical to iOS.
 *
 * Loading is byte-based (assets, cache files, network) and lives outside this class
 * (`ReferenceStore` on Android, plain files in tests).
 */
class ReferenceEngine {
    private val lock = Any()
    private var redMatrix = ReferenceMatrix.EMPTY            // `p` in sle-ref.json
    private var blueMatrix = ReferenceMatrix.EMPTY           // `pb` in sle-ref.json
    private var standardPickMatrix = ReferenceMatrix.EMPTY   // `standard.p`
    private var standardBanMatrix = ReferenceMatrix.EMPTY    // `standard.b`
    private var standardMapMatrix = ReferenceMatrix.EMPTY    // `standard.m` (480-dim)
    private var communityPickMatrix = ReferenceMatrix.EMPTY  // `p2`
    private var communityBanMatrix = ReferenceMatrix.EMPTY   // `b2`
    private var communityMapMatrix = ReferenceMatrix.EMPTY   // `m2` (480-dim)
    private var rawCommunityPickMatrix = ReferenceMatrix.EMPTY // unfiltered `p2`
    private var rawCommunityBanMatrix = ReferenceMatrix.EMPTY  // unfiltered `b2`
    private var version = 0
    private var catalogVersionValue = 0

    val catalogVersion: Int get() = synchronized(lock) { catalogVersionValue }

    val isLoaded: Boolean get() = synchronized(lock) { !redMatrix.isEmpty && !blueMatrix.isEmpty }

    val hasAuxiliaryMatrices: Boolean
        get() = synchronized(lock) { !standardBanMatrix.isEmpty && !communityBanMatrix.isEmpty }

    val referenceCount: Int
        get() = synchronized(lock) {
            redMatrix.count + blueMatrix.count + standardPickMatrix.count + standardBanMatrix.count +
                standardMapMatrix.count + communityPickMatrix.count + communityBanMatrix.count + communityMapMatrix.count
        }

    // ── Decoding ──

    /** `sle-ref.json` (`{v, p:[{k,v:base64}], pb:[…]}`). @return true if stored. */
    fun loadRef(json: String): Boolean {
        val root = runCatching { MiniJson.parse(json).jsonObject() }.getOrNull() ?: return false
        val p = root["p"].jsonArray() ?: return false
        val pb = root["pb"].jsonArray() ?: return false
        if (p.isEmpty() || pb.isEmpty()) return false
        val red = decodeBase64Matrix(p)
        val blue = decodeBase64Matrix(pb)
        if (red.isEmpty || blue.isEmpty) return false
        synchronized(lock) {
            version = (root["v"] as? Double)?.toInt() ?: 0
            redMatrix = red
            blueMatrix = blue
            refreshCommunityFilterLocked()
            catalogVersionValue++
        }
        return true
    }

    /** Wrapped `{standard:{p,b,m}}` (`bs-live-muster?standard=1`) or flat `{p,b,m}` (bundled `live-standard.json`). */
    /** Creation time `t` (ms) of the loaded standard vectors, or null if unknown. */
    @Volatile var standardStamp: Long? = null
        private set

    /**
     * Android deviation: an incoming set whose `t` is older than the loaded one is rejected. On iOS the
     * online `bs-live-muster?standard=1` replaces the bundled `live-standard.json` even when it is older; in
     * December 2026 the online set (t = 1794918307904, 495 bans) was older than the bundled one
     * (t = 1795715659074, 540 bans) and read real Shelly and Bull bans as Nori.
     */
    fun loadStandard(json: String): Boolean {
        val root = runCatching { MiniJson.parse(json).jsonObject() }.getOrNull() ?: return false
        val body = root["standard"].jsonObject() ?: root
        val stamp = (body["t"] as? Number)?.toLong()?.takeIf { it > 1_000_000_000_000L }
        val current = standardStamp
        if (stamp != null && current != null && stamp < current) return false
        val picks = decodeStandardMatrix(entries(body["p"]), 300, normalizeBrawlerKey = true)
        val bans = decodeStandardMatrix(entries(body["b"]), 300, normalizeBrawlerKey = true)
        val maps = decodeStandardMatrix(entries(body["m"]), 480, normalizeBrawlerKey = false)
        if (picks.isEmpty && bans.isEmpty && maps.isEmpty) return false
        synchronized(lock) {
            // New brawlers may be known to one set only.
            if (!picks.isEmpty) standardPickMatrix = picks.withMissingFrom(standardPickMatrix)
            if (!bans.isEmpty) standardBanMatrix = bans.withMissingFrom(standardBanMatrix)
            if (!maps.isEmpty) standardMapMatrix = maps
            refreshCommunityFilterLocked()
            catalogVersionValue++
        }
        if (stamp != null) standardStamp = stamp
        return true
    }

    /** Community vectors `{muster:[{art:"b2"|"p2"|"m2", k, v}]}` from `bs-live-muster`. */
    fun loadCommunity(json: String): Boolean {
        val root = runCatching { MiniJson.parse(json).jsonObject() }.getOrNull() ?: return false
        val list = root["muster"].jsonArray() ?: return false
        if (list.isEmpty()) return false
        val rawPicks = ArrayList<Pair<String, List<Any?>>>()
        val rawBans = ArrayList<Pair<String, List<Any?>>>()
        val rawMaps = ArrayList<Pair<String, List<Any?>>>()
        for (e in list) {
            val o = e.jsonObject() ?: continue
            val k = o["k"] as? String ?: continue
            val v = o["v"].jsonArray() ?: continue
            when (o["art"] as? String) {
                "b2" -> rawBans.add(k to v)
                "p2" -> rawPicks.add(k to v)
                "m2" -> rawMaps.add(k to v)
            }
        }
        // Cap to the newest vectors.
        val bans = decodeStandardMatrix(rawBans.take(1200), 300, normalizeBrawlerKey = true)
        val picks = decodeStandardMatrix(rawPicks.take(1200), 300, normalizeBrawlerKey = true)
        val maps = decodeStandardMatrix(rawMaps.take(600), 480, normalizeBrawlerKey = false)
        if (bans.isEmpty && picks.isEmpty && maps.isEmpty) return false
        synchronized(lock) {
            if (!bans.isEmpty) rawCommunityBanMatrix = bans
            if (!picks.isEmpty) rawCommunityPickMatrix = picks
            if (!maps.isEmpty) communityMapMatrix = maps
            refreshCommunityFilterLocked()
            catalogVersionValue++
        }
        return true
    }

    /** Community vectors left after the mislabel filter (for tests / diagnostics). */
    val filteredCommunityCounts: Pair<Int, Int>
        get() = synchronized(lock) { communityPickMatrix.count to communityBanMatrix.count }

    /**
     * iOS 258c75f `refreshCommunityFilter`: drop mislabeled community vectors. p2 is checked against
     * standard.p + sle-ref (red, blue), b2 against standard.b. A vector goes when its key is known there,
     * its best match to a DIFFERENT key is ≥ 0.90 and beats its best match to its own key by ≥ 0.08.
     * p2 is stricter: a different key from 0.80, and at least 0.45 to its own key. Many p2 vectors show an empty
     * slot, a menu or a sliding portrait (6 of 10 "MINA"); now 10 instead of 77 such pictures get a name.
     * Unknown keys (new brawlers) stay. Call with `lock` held.
     */
    private fun refreshCommunityFilterLocked() {
        communityPickMatrix = filterMislabeled(rawCommunityPickMatrix, listOf(standardPickMatrix, redMatrix, blueMatrix), otherLimit = 0.80f, minSame = 0.45f)
        val bans = filterMislabeled(rawCommunityBanMatrix, listOf(standardBanMatrix))
        // iOS 5cb40cf: red bans compare only the lower 70 %, where a "BROCK" vector showed Amber (0.98 vs 0.61).
        communityBanMatrix = if (bans.dim != 300 || standardBanMatrix.dim != 300) bans
        else filterMislabeled(bans, listOf(standardBanMatrix), ReferenceMatrix::lowerPart)
    }

    private fun filterMislabeled(
        comm: ReferenceMatrix,
        refs: List<ReferenceMatrix>,
        view: (ReferenceMatrix) -> ReferenceMatrix = { it },
        otherLimit: Float = 0.90f,
        minSame: Float = -2f,
    ): ReferenceMatrix {
        if (comm.isEmpty) return comm
        val dim = comm.dim
        val usable = refs.filter { !it.isEmpty && it.dim == dim }.map(view)
        val seen = view(comm)
        if (usable.isEmpty()) return comm
        val knownKeys = usable.flatMap { it.keys }.toHashSet()
        val keepKeys = ArrayList<String>(comm.count)
        val keepData = FloatArray(comm.data.size)
        var o = 0
        for (i in 0 until comm.count) {
            val key = comm.keys[i]
            var drop = false
            if (key in knownKeys) {
                var same = -2f
                var other = -2f
                for (m in usable) {
                    for (j in 0 until m.count) {
                        var d = 0f
                        val a = i * seen.dim
                        val b = j * m.dim
                        for (x in 0 until m.dim) d += seen.data[a + x] * m.data[b + x]
                        if (m.keys[j] == key) { if (d > same) same = d } else if (d > other) other = d
                    }
                }
                drop = (other >= otherLimit && other - same >= 0.08f) || same < minSame
            }
            if (!drop) {
                keepKeys.add(key)
                System.arraycopy(comm.data, i * dim, keepData, o, dim)
                o += dim
            }
        }
        if (keepKeys.size == comm.count) return comm
        return ReferenceMatrix(keepKeys, keepData.copyOf(o), dim)
    }

    private fun entries(node: Any?): List<Pair<String, List<Any?>>> {
        val arr = node.jsonArray() ?: return emptyList()
        val out = ArrayList<Pair<String, List<Any?>>>(arr.size)
        for (e in arr) {
            val o = e.jsonObject() ?: continue
            val k = o["k"] as? String ?: continue
            val v = o["v"].jsonArray() ?: continue
            out.add(k to v)
        }
        return out
    }

    // ── Matching ──

    /** Exact port of `lvFinden` + `lvRefFinden(f, blau)` from `live-ui.js` (with `p2` community picks). */
    fun matchPick(
        featureVectors: List<FloatArray>,
        isBlue: Boolean,
        excludedKeys: Set<String> = emptySet(),
    ): ReferenceMatch? = nearestPick(featureVectors, isBlue, excludedKeys)?.takeUnless { LockFlash.explains(featureVectors, it.score) }

    private fun nearestPick(
        featureVectors: List<FloatArray>,
        isBlue: Boolean,
        excludedKeys: Set<String>,
    ): ReferenceMatch? {
        val first = featureVectors.firstOrNull()
        if (first != null && (!hasRealPortraitChannels(first, isBlue) || isFlash(first))) return null
        val stdPicks: ReferenceMatrix
        val commPicks: ReferenceMatrix
        val refs: ReferenceMatrix
        val altRefs: ReferenceMatrix
        synchronized(lock) {
            stdPicks = standardPickMatrix
            commPicks = communityPickMatrix
            refs = if (isBlue) blueMatrix else redMatrix
            altRefs = if (isBlue) redMatrix else blueMatrix
        }

        // 1) Curated standard vectors.
        val stdHit = bestAcrossShifts(featureVectors, stdPicks, excludedKeys)
        if (stdHit != null) {
            val gap = stdHit.score - stdHit.secondScore
            if ((stdHit.score > 0.85f && gap > 0.035f) || (stdHit.score > 0.78f && gap > 0.16f)) return stdHit
        }

        // 2) Side-specific `sle-ref.json` (skip scanning up to 1200 community vectors when sle-ref already wins).
        val top = bestAcrossShifts(featureVectors, refs, excludedKeys)
        if (top != null) {
            val gap = top.score - top.secondScore
            val minScore = if (isBlue) 0.50f else 0.52f
            val minGap = if (isBlue) 0.12f else 0.080f
            if ((top.score >= 0.68f && gap >= 0.065f) ||
                (top.score >= minScore && gap >= minGap) ||
                (top.score >= 0.43f && gap >= 0.20f)
            ) return top
            // Cross-source consensus with standard vectors (already computed above).
            if (top.score >= 0.46f && gap >= 0.055f && stdHit != null && stdHit.key == top.key && stdHit.score >= 0.72f) {
                return ReferenceMatch(top.key, max(stdHit.score, top.score), top.secondScore)
            }
        }

        // Lazy-compute community `p2` vectors only if steps 1 and 2 did not produce a decisive hit.
        val commHit = bestAcrossShifts(featureVectors, commPicks, excludedKeys)
        if (top != null && commHit != null) {
            val gap = top.score - top.secondScore
            if (top.score >= 0.46f && gap >= 0.055f && commHit.key == top.key && commHit.score >= 0.74f) {
                return ReferenceMatch(top.key, max(commHit.score, top.score), top.secondScore)
            }
        }

        // 3) Community `p2` vectors only after sle-ref and only when they agree with it (iOS 753a305):
        //    several p2 entries are mislabeled (real Brock → GUS 0.97, Gray → EDGAR 0.96, Cord → BULL 0.88).
        if (commHit != null) {
            val gap = commHit.score - commHit.secondScore
            // iOS 118d06f: a brawler missing from sle-ref.json entirely (e.g. Thunder Frogs) is not vetoed.
            val refKnowsIt = commHit.key in refs.keySet
            val agreesWithRef = !refKnowsIt || top == null || top.key == commHit.key || top.score < 0.46f
            if (agreesWithRef && ((commHit.score > 0.88f && gap > 0.035f) || (commHit.score > 0.80f && gap > 0.18f))) return commHit
        }

        // 4) Strict high-confidence cross-side fallback only.
        val alt = bestAcrossShifts(featureVectors, altRefs, excludedKeys)
        if (alt != null && alt.score >= 0.74f && (alt.score - alt.secondScore) >= 0.14f) {
            return ReferenceMatch(alt.key, alt.score * 0.94f, alt.secondScore)
        }
        return null
    }

    /** 480-dim `schrift()` map-header matching against `standard.m` and `m2`. */
    fun matchMap(featureVectors: List<FloatArray>, modeColorHint: String?): ReferenceMatch? {
        val stdMaps: ReferenceMatrix
        val commMaps: ReferenceMatrix
        synchronized(lock) {
            stdMaps = standardMapMatrix
            commMaps = communityMapMatrix
        }
        fun accept(r: ReferenceMatch?, minScore: Float, minGap: Float): ReferenceMatch? {
            if (r == null) return null
            val gap = r.score - r.secondScore
            var effective = r.score
            if (modeColorHint != null && MapCatalog.mapForKey(r.key)?.modeKey == modeColorHint) effective += 0.04f
            if (effective < minScore || gap < minGap) return null
            return ReferenceMatch(r.key, min(0.95f, effective), r.secondScore)
        }
        accept(bestAcrossShifts(featureVectors, stdMaps), 0.84f, 0.08f)?.let { return it }
        accept(bestAcrossShifts(featureVectors, commMaps), 0.86f, 0.10f)?.let { return it }
        return null
    }

    /** Ban icon matching: curated `b`, community `b2`, then strict `sle-ref.json` fallback + consensus. */
    fun matchBan(
        featureVectors: List<FloatArray>,
        fullCropVectors: List<FloatArray> = emptyList(),
        isBlueSide: Boolean = false,
        excludedKeys: Set<String> = emptySet(),
    ): ReferenceMatch? {
        val first = featureVectors.firstOrNull()
        if (first != null && (!hasRealPortraitChannels(first, isBlueSide) || isFlash(first))) return null
        val stdBans: ReferenceMatrix
        val commBans: ReferenceMatrix
        val primaryRefs: ReferenceMatrix
        val secondaryRefs: ReferenceMatrix
        synchronized(lock) {
            stdBans = standardBanMatrix
            commBans = communityBanMatrix
            primaryRefs = if (isBlueSide) blueMatrix else redMatrix
            secondaryRefs = if (isBlueSide) redMatrix else blueMatrix
        }

        val stdHit = bestAcrossShifts(featureVectors, stdBans, excludedKeys)
        if (stdHit != null) {
            val gap = stdHit.score - stdHit.secondScore
            if ((stdHit.score > 0.86f && gap > 0.035f) || (stdHit.score > 0.78f && gap > 0.14f)) return stdHit
        }

        val commHit = bestAcrossShifts(featureVectors, commBans, excludedKeys)
        if (commHit != null) {
            val gap = commHit.score - commHit.secondScore
            // iOS 51eb83a: never take a b2 hit that contradicts a clear standard candidate (Amber → BROCK 0.96).
            val contradictsStd = stdHit != null && stdHit.key != commHit.key && stdHit.score >= 0.84f
            if (!contradictsStd && ((commHit.score > 0.88f && gap > 0.035f) || (commHit.score > 0.82f && gap > 0.16f))) return commHit
        }

        val refVectors = if (fullCropVectors.isEmpty()) featureVectors else fullCropVectors + featureVectors
        val refA = bestAcrossShifts(refVectors, primaryRefs, excludedKeys)
        val refB = bestAcrossShifts(refVectors, secondaryRefs, excludedKeys)
        val top = when {
            refA != null && refB != null -> if (refA.score >= refB.score) refA else refB
            else -> refA ?: refB
        }
        if (top != null) {
            val gap = top.score - top.secondScore
            if (top.score >= 0.72f && gap >= 0.14f) return top
            if (top.score >= 0.56f && gap >= 0.06f) {
                if (stdHit != null && stdHit.key == top.key && stdHit.score >= 0.72f) {
                    return ReferenceMatch(top.key, max(stdHit.score, top.score), top.secondScore)
                }
                if (commHit != null && commHit.key == top.key && commHit.score >= 0.74f) {
                    return ReferenceMatch(top.key, max(commHit.score, top.score), top.secondScore)
                }
            }
        }
        return null
    }

    /**
     * Port of `banFinden` + `lvBanFinden` (website Build 867): the ban icon is aligned finely (shift ±12, size
     * ±6 %) against all ban templates, first coarsely to the 14 most similar brawlers. On the red side the pick
     * portrait reaches into the top of the icon, so only the lower 70 % count there. A name only with a clear gap.
     *
     * [vectorAt] returns the feature vector of the icon crop for (dx, dy, size) in grid units.
     */
    fun matchBanAligned(isBlueSide: Boolean, excludedKeys: Set<String>, vectorAt: (Double, Double, Double) -> FloatArray): ReferenceMatch? {
        val mats = synchronized(lock) {
            val std = standardBanMatrix
            val comm = communityBanMatrix
            val out = ArrayList<ReferenceMatrix>(2)
            if (!std.isEmpty && std.dim == 300) out.add(if (isBlueSide) std else std.lowerPart())
            if (!comm.isEmpty && comm.dim == 300) out.add(if (isBlueSide) comm else comm.lowerPart())
            out
        }
        if (mats.isEmpty()) return null

        // Build unified primitive key IDs once so the 156 crop passes do zero HashMap lookups or String hashing.
        val keyMap = HashMap<String, Int>(200)
        val allKeys = ArrayList<String>(140)
        val matRowIds = Array(mats.size) { mi ->
            val m = mats[mi]
            val uIds = IntArray(m.uniqueKeys.size) { ui ->
                val k = m.uniqueKeys[ui]
                var id = keyMap[k]
                if (id == null) {
                    id = allKeys.size
                    keyMap[k] = id
                    allKeys.add(k)
                }
                id
            }
            IntArray(m.count) { r -> uIds[m.keyIds[r]] }
        }
        val numKeys = allKeys.size
        val excluded = if (excludedKeys.isEmpty()) null else BooleanArray(numKeys) { allKeys[it] in excludedKeys }
        val best = FloatArray(numKeys) { -2f }
        val lowerScratch = if (isBlueSide) null else FloatArray(210)

        fun vec(a: Double, b: Double, g: Double): FloatArray {
            val raw = vectorAt(a, b, g)
            val scratch = lowerScratch ?: return raw
            if (raw.size != 300) return raw
            fillLowerPart(raw, 0, raw.size, scratch, 0)
            return scratch
        }

        // Coarse pass: 3x3 shifts over all non-excluded templates.
        for (a in COARSE_SHIFTS) {
            for (b in COARSE_SHIFTS) {
                val v = vec(a, b, 1.0)
                val vDim = v.size
                for (mi in mats.indices) {
                    val m = mats[mi]
                    val data = m.data
                    val rowIds = matRowIds[mi]
                    val dim = m.dim
                    if (vDim != dim) continue
                    var base = 0
                    for (i in 0 until m.count) {
                        val kid = rowIds[i]
                        if (excluded == null || !excluded[kid]) {
                            val acc = dotUnrolled(data, base, v, dim)
                            if (acc > best[kid]) best[kid] = acc
                        }
                        base += dim
                    }
                }
            }
        }

        // Select top 14 candidate key IDs without sorting all keys.
        val topK = min(14, numKeys)
        val topIds = IntArray(topK) { -1 }
        val topScores = FloatArray(topK) { -2f }
        var topCount = 0
        for (kid in 0 until numKeys) {
            val s = best[kid]
            if (s <= -2f) continue
            if (topCount < topK || s > topScores[topK - 1]) {
                var pos = if (topCount < topK) topCount++ else topK - 1
                while (pos > 0 && s > topScores[pos - 1]) {
                    topScores[pos] = topScores[pos - 1]
                    topIds[pos] = topIds[pos - 1]
                    pos--
                }
                topScores[pos] = s
                topIds[pos] = kid
            }
        }
        if (topCount == 0) return null

        val inTop = BooleanArray(numKeys)
        for (i in 0 until topCount) inTop[topIds[i]] = true

        // Pre-index only rows belonging to the top 14 candidates for the 147 fine crops.
        val fineRows = Array(mats.size) { mi ->
            val m = mats[mi]
            val rowIds = matRowIds[mi]
            var n = 0
            for (i in 0 until m.count) if (inTop[rowIds[i]]) n++
            val idx = IntArray(n)
            var p = 0
            for (i in 0 until m.count) if (inTop[rowIds[i]]) idx[p++] = i
            idx
        }

        for (g in FINE_SCALES) {
            for (a in FINE_SHIFTS) {
                for (b in FINE_SHIFTS) {
                    val v = vec(a, b, g)
                    val vDim = v.size
                    for (mi in mats.indices) {
                        val m = mats[mi]
                        val dim = m.dim
                        if (vDim != dim) continue
                        val data = m.data
                        val rowIds = matRowIds[mi]
                        val rows = fineRows[mi]
                        for (ri in rows) {
                            val kid = rowIds[ri]
                            val acc = dotUnrolled(data, ri * dim, v, dim)
                            if (acc > best[kid]) best[kid] = acc
                        }
                    }
                }
            }
        }

        var b1 = -2f
        var b2 = -2f
        var b1Id = -1
        for (i in 0 until topCount) {
            val kid = topIds[i]
            val s = best[kid]
            if (s > b1) {
                b2 = b1
                b1 = s
                b1Id = kid
            } else if (s > b2) {
                b2 = s
            }
        }
        if (b1Id < 0) return null
        val s2 = if (b2 > -2f) b2 else 0f
        val gap = b1 - s2
        if ((b1 > 0.9f && gap > 0.03f) || (b1 > 0.84f && gap > 0.1f)) {
            return ReferenceMatch(allKeys[b1Id], max(0.93f, b1), min(s2, 0.6f))
        }
        return null
    }

    companion object {
        private val COARSE_SHIFTS = doubleArrayOf(-8.0, 0.0, 8.0)
        private val FINE_SCALES = doubleArrayOf(0.94, 1.0, 1.06)
        private val FINE_SHIFTS = doubleArrayOf(-12.0, -8.0, -4.0, 0.0, 4.0, 8.0, 12.0)

        /** Writes the centered, L2-normalized lower 70 % (rows 3..9) of a 300-dim vector into [dst]. */
        internal fun fillLowerPart(src: FloatArray, srcBase: Int, dim: Int, dst: FloatArray, dstBase: Int) {
            val start = srcBase + 90
            val len = dim - 90
            var sum = 0.0
            for (i in 0 until len) sum += src[start + i]
            val mean = (sum / len).toFloat()
            var sq = 0f
            for (i in 0 until len) {
                val c = src[start + i] - mean
                dst[dstBase + i] = c
                sq += c * c
            }
            val n = sqrt(sq).let { if (it > 0f) it else 1f }
            val inv = 1f / n
            for (i in 0 until len) dst[dstBase + i] *= inv
        }

        /** 4-way unrolled dot product with independent accumulators for better ILP on ART/JVM. */
        private fun dotUnrolled(data: FloatArray, base: Int, v: FloatArray, dim: Int): Float {
            var a0 = 0f
            var a1 = 0f
            var a2 = 0f
            var a3 = 0f
            var d = 0
            val limit = dim - 3
            while (d < limit) {
                a0 += data[base + d] * v[d]
                a1 += data[base + d + 1] * v[d + 1]
                a2 += data[base + d + 2] * v[d + 2]
                a3 += data[base + d + 3] * v[d + 3]
                d += 4
            }
            var acc = (a0 + a1) + (a2 + a3)
            while (d < dim) {
                acc += data[base + d] * v[d]
                d++
            }
            return acc
        }

        private fun decodeBase64Matrix(entries: List<Any?>): ReferenceMatrix {
            val keys = ArrayList<String>(entries.size)
            val data = FloatArray(entries.size * 300)
            var o = 0
            val dec = Base64.getDecoder()
            for (e in entries) {
                val obj = e.jsonObject() ?: continue
                val k = obj["k"] as? String ?: continue
                val v = obj["v"] as? String ?: continue
                val raw = runCatching { dec.decode(v) }.getOrNull() ?: continue
                if (raw.size != 300) continue
                keys.add(BrawlerCatalog.canonicalKey(k))
                for (i in 0 until 300) data[o++] = raw[i].toFloat() / 127f // Int8 bit pattern
            }
            return ReferenceMatrix(keys, if (o == data.size) data else data.copyOf(o), 300)
        }

        private fun decodeStandardMatrix(
            entries: List<Pair<String, List<Any?>>>,
            dim: Int,
            normalizeBrawlerKey: Boolean,
        ): ReferenceMatrix {
            val keys = ArrayList<String>(entries.size)
            val data = FloatArray(entries.size * dim)
            var o = 0
            val scratch = FloatArray(dim)
            for ((k, v) in entries) {
                if (v.size != dim) continue
                var normSq = 0f
                var ok = true
                for (i in 0 until dim) {
                    val d = v[i] as? Double
                    if (d == null) { ok = false; break }
                    val f = (d / 1000.0).toFloat()
                    scratch[i] = f
                    normSq += f * f
                }
                if (!ok || dim == 300 && isFlash(scratch)) continue
                val norm = sqrt(normSq)
                if (norm > 0.01f) {
                    val inv = 1f / norm
                    keys.add(if (normalizeBrawlerKey) BrawlerCatalog.canonicalKey(k) else BrawlerCatalog.normalizeKey(k))
                    for (i in 0 until dim) data[o++] = scratch[i] * inv
                }
            }
            return ReferenceMatrix(keys, if (o == data.size) data else data.copyOf(o), dim)
        }

        /** Dot product (`LDK.aehnlich`); -2 for mismatched or empty vectors. */
        fun dotProduct(a: FloatArray, b: FloatArray): Float {
            if (a.size != b.size || a.isEmpty()) return -2f
            return dotUnrolled(a, 0, b, a.size)
        }

        /**
         * The white flash with which the game locks a pick: almost half of the picture is plain white. It looks the same for
         * every brawler, so it neither names one nor may it be a reference (three of FRANK's were such flashes: every pick
         * read as Frank at 0.93 for a moment, and the last pick stayed Frank). The palest real portrait, Lou, reaches 0.37.
         */
        fun isFlash(vec: FloatArray): Boolean {
            if (vec.size != 300) return false
            var top = vec[0]
            var bottom = vec[0]
            for (i in 1 until 300) {
                val x = vec[i]
                if (x > top) top = x
                if (x < bottom) bottom = x
            }
            val white = top - (top - bottom) * 0.03f
            var count = 0
            var k = 0
            while (k < 300) {
                if (vec[k] >= white && vec[k + 1] >= white && vec[k + 2] >= white) {
                    if (++count > 45) return true
                }
                k += 3
            }
            return false
        }

        /**
         * True if a 300-dim 10×10 RGB vector shows real portrait detail rather than an empty
         * team-colored slot (empty red `?` boxes have max(stdG, stdB) ≈ 0.005).
         */
        fun hasRealPortraitChannels(vec: FloatArray, isBlue: Boolean): Boolean {
            if (vec.size != 300) return false
            var sr = 0f; var sg = 0f; var sb = 0f
            var sr2 = 0f; var sg2 = 0f; var sb2 = 0f
            for (k in 0 until 100) {
                val r = vec[k * 3]; val g = vec[k * 3 + 1]; val b = vec[k * 3 + 2]
                sr += r; sg += g; sb += b
                sr2 += r * r; sg2 += g * g; sb2 += b * b
            }
            val inv = 0.01f
            val stdR = sqrt(max(0f, sr2 * inv - (sr * inv) * (sr * inv)))
            val stdG = sqrt(max(0f, sg2 * inv - (sg * inv) * (sg * inv)))
            val stdB = sqrt(max(0f, sb2 * inv - (sb * inv) * (sb * inv)))
            return if (isBlue) {
                max(stdR, stdG) >= 0.022f
            } else {
                stdR >= 0.022f && max(stdG, stdB) >= 0.020f
            }
        }

        /** Global top-2 distinct keys across all rows and all shifts using primitive ID arrays (`vDSP_mmul` on iOS). */
        internal fun bestAcrossShifts(
            featureVectors: List<FloatArray>,
            matrix: ReferenceMatrix,
            excludedKeys: Set<String> = emptySet(),
        ): ReferenceMatch? {
            val rows = matrix.count
            val dim = matrix.dim
            val uniqueKeys = matrix.uniqueKeys
            val numUnique = uniqueKeys.size
            if (rows == 0 || dim == 0 || numUnique == 0 || featureVectors.isEmpty()) return null

            var shiftCount = 0
            for (fv in featureVectors) if (fv.size == dim) shiftCount++
            if (shiftCount == 0) return null
            val shifts = if (shiftCount == featureVectors.size) featureVectors else featureVectors.filter { it.size == dim }

            val excludedIds = if (excludedKeys.isEmpty()) null else BooleanArray(numUnique) { uniqueKeys[it] in excludedKeys }
            val bestById = FloatArray(numUnique) { -2f }
            val data = matrix.data
            val keyIds = matrix.keyIds
            var base = 0
            for (i in 0 until rows) {
                val kid = keyIds[i]
                if (excludedIds == null || !excludedIds[kid]) {
                    var rowMax = Float.NEGATIVE_INFINITY
                    for (si in shifts.indices) {
                        val acc = dotUnrolled(data, base, shifts[si], dim)
                        if (acc > rowMax) rowMax = acc
                    }
                    if (rowMax > bestById[kid]) bestById[kid] = rowMax
                }
                base += dim
            }

            var b1Id = -1
            var b1 = -2f
            var b2 = -2f
            for (kid in 0 until numUnique) {
                val s = bestById[kid]
                if (s > b1) {
                    b2 = b1
                    b1 = s
                    b1Id = kid
                } else if (s > b2) {
                    b2 = s
                }
            }
            if (b1Id < 0) return null
            return ReferenceMatch(uniqueKeys[b1Id], b1, max(0f, b2))
        }
    }
}
