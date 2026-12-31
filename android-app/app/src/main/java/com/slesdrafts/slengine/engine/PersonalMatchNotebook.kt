package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONArray
import org.json.JSONObject

/** Optional, user-entered results only. It never reads a game frame or contacts a service.
 * Store inside noBackupFilesDir; the salted opaque key links an existing local draft row
 * without persisting its timestamp, player names/tags or other players' picks. */
internal class PersonalMatchNotebook(private val root: File) {
    enum class Outcome { WIN, LOSS, DRAW }
    data class Note(val brawler: String, val map: String, val outcome: Outcome)
    data class Stats(val wins: Int, val losses: Int, val draws: Int) {
        val samples get() = wins + losses + draws
        // A small positive near-tie familiarity signal, never a personal win-rate estimate.
        val familiarity: Double get() {
            if (samples < 8 || wins <= losses) return 0.0
            val posterior = (wins + draws * .5 + 4) / (samples + 8.0)
            return (2 * posterior - 1).coerceIn(0.0, 1.0) * samples / (samples + 12.0)
        }
    }


    /** Explicitly selected manual export: opaque row links, no account or player identity. */
    data class Portable(val saltHex: String, val entries: Map<String, Note>) {
        fun toJson(): JSONObject = JSONObject().put("salt", saltHex).put("entries",
            JSONArray(entries.map { (id, note) -> JSONObject().put("id", id).put("brawler", note.brawler)
                .put("map", note.map).put("outcome", note.outcome.name) }))
        companion object {
            fun fromJson(o: JSONObject): Portable {
                require(o.keys().asSequence().toSet() == setOf("salt", "entries"))
                val salt = o.getString("salt")
                require(salt.length == 32 && salt.all { it in '0'..'9' || it in 'a'..'f' })
                val array = o.getJSONArray("entries")
                require(array.length() <= MAX)
                val notes = linkedMapOf<String, Note>()
                repeat(array.length()) { i ->
                    val e = array.getJSONObject(i)
                    require(e.keys().asSequence().toSet() == setOf("id","brawler","map","outcome"))
                    val id = e.getString("id")
                    val b = e.getString("brawler")
                    val map = e.getString("map")
                    require(id.length == 32 && id.all { it in '0'..'9' || it in 'a'..'f' } && id !in notes)
                    require(BrawlerCatalog.info(b) != null && map.length in 1..64 &&
                        map.all { it in 'A'..'Z' || it in '0'..'9' || it == '_' })
                    notes[id] = Note(b, map, Outcome.valueOf(e.getString("outcome")))
                }
                return Portable(salt, notes)
            }
        }
    }

    @Synchronized fun portable(): Portable? = if (!active) null else
        Portable(salt.joinToString("") { "%02x".format(it.toInt() and 255) }, LinkedHashMap(notes))

    /** Caller has obtained explicit consent for import. Save atomically, retaining old notes on failure. */
    @Synchronized fun restorePortable(data: Portable): Boolean {
        val checked = runCatching { Portable.fromJson(data.toJson()) }.getOrNull() ?: return false
        val oldSalt = salt
        val wasActive = active
        salt = checked.saltHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        if (!save(checked.entries)) {
            salt = oldSalt
            return false
        }
        if (!wasActive && !runCatching {
            FileOutputStream(marker).use { out -> out.write('1'.code); out.fd.sync() }
            true
        }.getOrDefault(false)) {
            salt = oldSalt
            remove(marker)
            remove(file)
            return false
        }
        notes = LinkedHashMap(checked.entries)
        active = true
        return true
    }

    private val marker = File(root, "frost-notebook-consent")
    private val file = File(root, "frost-notebook-v1.bin")
    private val temp = File(root, "frost-notebook-v1.tmp")
    private var salt = ByteArray(16)
    private var notes = linkedMapOf<String, Note>()
    private var active = runCatching { marker.isFile && marker.length() == 1L && marker.readText() == "1" && load() }.getOrDefault(false)
    @get:Synchronized val enabled get() = active

    @Synchronized fun setEnabled(enable: Boolean): Boolean {
        if (enable == active && enable) return true
        if (!enable) {
            active = false
            notes.clear()
            salt.fill(0)
            val a = remove(marker)
            val b = remove(file)
            val c = remove(temp)
            return a && b && c
        }
        salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        notes.clear()
        val ok = save(notes) && runCatching {
            FileOutputStream(marker).use { out -> out.write('1'.code); out.fd.sync() }
            true
        }.getOrDefault(false)
        active = ok
        if (!ok) setEnabled(false)
        return ok
    }

    private fun token(localRow: Long): String {
        val id = MessageDigest.getInstance("SHA-256")
            .digest(ByteBuffer.allocate(24).put(salt).putLong(localRow).array())
        return id.take(16).joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    @Synchronized fun get(localRow: Long): Note? = if (active) notes[token(localRow)] else null

    @Synchronized fun put(localRow: Long, brawler: String, map: String, outcome: Outcome): Boolean {
        val key = BrawlerCatalog.canonicalKey(brawler)
        if (!active || localRow <= 0L || BrawlerCatalog.info(key) == null || !validMap(map)) return false
        val next = LinkedHashMap(notes)
        val id = token(localRow)
        val entry = Note(key, map, outcome)
        if (next[id] == entry) return true
        next[id] = entry
        while (next.size > MAX) next.remove(next.keys.first())
        if (!save(next)) return false
        notes = next
        return true
    }

    @Synchronized fun delete(localRow: Long): Boolean {
        if (!active) return true
        val next = LinkedHashMap(notes)
        if (next.remove(token(localRow)) == null) return true
        if (!save(next)) return false
        notes = next
        return true
    }

    @Synchronized fun clear(): Boolean {
        if (!active) return setEnabled(false)
        if (!save(emptyMap())) return false
        notes.clear()
        return true
    }

    @Synchronized fun stats(): Map<String, Stats> {
        if (!active) return emptyMap()
        return notes.values.groupingBy { it.brawler }.aggregate { _, a: Stats?, n, _ ->
            val old = a ?: Stats(0, 0, 0)
            when (n.outcome) {
                Outcome.WIN -> old.copy(wins = old.wins + 1)
                Outcome.LOSS -> old.copy(losses = old.losses + 1)
                Outcome.DRAW -> old.copy(draws = old.draws + 1)
            }
        }
    }

    private fun validMap(map: String) = map.length in 1..64 && map.all { it in 'A'..'Z' || it in '0'..'9' || it == '_' }

    private fun load(): Boolean {
        if (!file.isFile || file.length() !in 24..65536) return false
        val loaded = runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                check(input.readInt() == MAGIC)
                val secret = ByteArray(16).also(input::readFully)
                val count = input.readInt()
                check(count in 0..MAX)
                val saved = linkedMapOf<String, Note>()
                repeat(count) {
                    val id = input.readUTF()
                    val key = input.readUTF()
                    val map = input.readUTF()
                    val outcome = Outcome.entries.getOrNull(input.readUnsignedByte()) ?: error("invalid result")
                    check(id.length == 32 && id.all { it in '0'..'9' || it in 'a'..'f' } && id !in saved)
                    check(BrawlerCatalog.info(key) != null && validMap(map))
                    saved[id] = Note(key, map, outcome)
                }
                check(input.read() == -1)
                salt = secret
                notes = saved
            }
        }.isSuccess
        return loaded
    }

    private fun save(data: Map<String, Note>): Boolean {
        val ok = runCatching {
            check(root.isDirectory)
            FileOutputStream(temp).use { stream ->
                val out = DataOutputStream(stream.buffered())
                out.writeInt(MAGIC)
                out.write(salt)
                out.writeInt(data.size)
                for ((id, n) in data) {
                    out.writeUTF(id)
                    out.writeUTF(n.brawler)
                    out.writeUTF(n.map)
                    out.writeByte(n.outcome.ordinal)
                }
                out.flush()
                stream.fd.sync()
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }.isSuccess
        if (!ok) remove(temp)
        return ok
    }

    private fun remove(target: File) = runCatching { !target.exists() || target.delete() }.getOrDefault(false)

    internal companion object {
        const val MAX = 120
        private const val MAGIC = 0x464d4e31
    }
}
