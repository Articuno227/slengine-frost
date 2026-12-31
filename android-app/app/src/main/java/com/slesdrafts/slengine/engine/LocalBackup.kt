package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.MarkStyle
import com.slesdrafts.slengine.model.OverlayStyle
import com.slesdrafts.slengine.model.PickGrade
import com.slesdrafts.slengine.model.SlesLang
import com.slesdrafts.slengine.model.SlengineSettings
import com.slesdrafts.slengine.service.HudPosition
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

/** Portable, data-only backup. No general-purpose preference/file import, server calls or credentials. */
internal object LocalBackup {
    const val MAX_BYTES = 512 * 1024
    private const val FORMAT = "slengine-frost-local"
    private const val VERSION = 1
    val scales = OverlayStyle.entries.map { it.scaleKey }.toSet()
    val positions = OverlayStyle.entries.flatMap(HudPosition::keys).toSet()
    val hudKeys = scales + positions

    data class Data(
        val settings: SlengineSettings,
        val drafts: List<SavedDraft>,
        val comfort: Set<String>,
        val hud: Map<String, Float>,
        val wallpaper: Boolean,
        val notebook: PersonalMatchNotebook.Portable? = null
    )

    fun encode(data: Data): ByteArray {
        val obj = JSONObject().put("format", FORMAT).put("version", VERSION)
            .put("settings", SettingsJson.encode(data.settings))
            .put("drafts", JSONArray(data.drafts.map { it.toJson() }))
            .put("comfort", JSONArray(data.comfort.sorted()))
            .put("hud", JSONObject(data.hud))
            .put("wallpaperAccent", data.wallpaper)
        data.notebook?.let { obj.put("notebook", it.toJson()) }
        return obj.toString().toByteArray(Charsets.UTF_8).also { require(it.size <= MAX_BYTES) }
    }

    /** Strict size bound even when a document provider does not expose a length. */
    fun read(input: InputStream): Data {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(n > 0 && output.size() + n <= MAX_BYTES)
            output.write(buffer, 0, n)
        }
        return decode(output.toByteArray())
    }

    fun decode(bytes: ByteArray): Data {
        require(bytes.size in 1..MAX_BYTES)
        val text = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        checkDepth(text)
        val parser = org.json.JSONTokener(text)
        val root = parser.nextValue() as? JSONObject ?: error("Invalid document")
        require(parser.nextClean() == '\u0000')
        val required = setOf("format", "version", "settings", "drafts", "comfort", "hud", "wallpaperAccent")
        require(root.keys().asSequence().toSet() in setOf(required, required + "notebook"))
        require(root.getString("format") == FORMAT && integer(root.get("version"), VERSION, VERSION) == VERSION)
        val settings = root.getJSONObject("settings")
        val schema = SettingsJson.encode(SlengineSettings())
        require(settings.keys().asSequence().toSet() == schema.keys().asSequence().toSet())
        for (key in schema.keys()) when (schema.get(key)) {
            is Boolean -> require(settings.get(key) is Boolean)
            is Int -> when (key) {
                "minBuffies" -> integer(settings.get(key), 0, 3)
                "tapFade" -> integer(settings.get(key), SlengineSettings.MIN_FADE, SlengineSettings.MAX_FADE)
                "glass" -> integer(settings.get(key), 0, SlengineSettings.MAX_GLASS)
                else -> error("Unsupported setting")
            }
            is String -> {
                val value = settings.get(key) as? String ?: error("Invalid string")
                require(when (key) {
                    "lang" -> value.isEmpty() || SlesLang.all.any { it.first == value }
                    "overlayStyle" -> OverlayStyle.entries.any { it.id == value }
                    "markStyle" -> MarkStyle.entries.any { it.id == value }
                    else -> false
                })
            }
            is JSONArray -> keys(settings.getJSONArray(key), 256)
            else -> error("Unsupported setting")
        }
        val drafts = root.getJSONArray("drafts")
        require(drafts.length() <= DraftArchive.MAX)
        val rows = (0 until drafts.length()).map { checkedDraft(drafts.getJSONObject(it)) }
        require(rows.map { it.timeMs }.distinct().size == rows.size)
        val comfort = keys(root.getJSONArray("comfort"), 256).toSet()
        val hud = root.getJSONObject("hud")
        val floats = hud.keys().asSequence().associateWith { key ->
            require(key in hudKeys)
            val value = (hud.get(key) as? Number)?.toDouble() ?: error("Invalid HUD value")
            require(value.isFinite() && if (key in scales) value.toFloat() in OverlayStyle.MIN_SCALE..OverlayStyle.MAX_SCALE else value in 0.0..1.0)
            value.toFloat()
        }
        require(root.get("wallpaperAccent") is Boolean)
        val notes = if (root.has("notebook")) PersonalMatchNotebook.Portable.fromJson(root.getJSONObject("notebook")) else null
        return Data(SettingsJson.decode(settings), rows, comfort, floats, root.getBoolean("wallpaperAccent"), notes)
    }

    private fun checkedDraft(o: JSONObject): SavedDraft {
        require(o.keys().asSequence().toSet() == setOf("t","map","name","mode","fp","a","b","bans","ba","bb","p","h"))
        val time = o.get("t") as? Number ?: error("Invalid timestamp")
        require(time.toLong() > 0 && time.toDouble() == time.toLong().toDouble())
        key(o.get("map")); key(o.get("mode"))
        require(((o.get("name") as? String)?.length ?: 0) in 1..160)
        require(o.get("fp") in setOf("blau", "rot"))
        val a = keys(o.getJSONArray("a"), 3); val b = keys(o.getJSONArray("b"), 3)
        require(a.size == 3 && b.size == 3 && (a + b).distinct().size == 6)
        keys(o.getJSONArray("bans"), 6, unique = false); keys(o.getJSONArray("ba"), 3, unique = false); keys(o.getJSONArray("bb"), 3, unique = false)
        integer(o.get("p"), 0, 100)
        val history = o.getJSONArray("h")
        require(history.length() <= 6)
        repeat(history.length()) { index ->
            val h = history.getJSONObject(index)
            require(h.keys().asSequence().toSet() == setOf("k","s","n","g","r","d","l","c","x"))
            require(key(h.get("k")) in a + b)
            require(h.get("s") in setOf("blau","rot"))
            integer(h.get("n"), 1, 6)
            integer(h.get("r"), 0, 1000)
            require(PickGrade.entries.any { it.name == h.get("g") })
            for (name in listOf("d","l","c")) require((h.get(name) as? Number)?.toDouble()?.isFinite() == true)
            if (h.get("x") != "") key(h.get("x"))
        }
        return SavedDraft.fromJson(o)
    }

    private fun integer(value: Any, min: Int, max: Int): Int {
        val n = (value as? Number)?.toDouble() ?: error("Invalid integer")
        require(n.isFinite() && n in min.toDouble()..max.toDouble() && n == n.toInt().toDouble())
        return n.toInt()
    }

    private fun key(value: Any): String {
        val s = value as? String ?: error("Invalid key")
        require(s.length in 1..64 && s.all { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' })
        return s
    }

    private fun keys(array: JSONArray, max: Int, unique: Boolean = true): List<String> {
        require(array.length() <= max)
        return (0 until array.length()).map { key(array.get(it)) }.also { require(!unique || it.distinct().size == it.size) }
    }

    /** Refuse excessively nested untrusted documents before JSONObject parses recursively. */
    private fun checkDepth(text: String) {
        var level = 0; var quoted = false; var escaped = false
        for (c in text) {
            if (quoted) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '{', '[' -> { level++; require(level <= 12) }
                '}', ']' -> { level--; require(level >= 0) }
            }
        }
        require(level == 0 && !quoted)
    }
}
