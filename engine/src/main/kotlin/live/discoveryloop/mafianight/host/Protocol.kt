package live.discoveryloop.mafianight.host

import java.net.URLDecoder
import java.net.URLEncoder

/** One line on the wire: type?key=value&key=value (values URL-encoded). No external JSON library needed. */
data class Message(val type: String, val fields: Map<String, String> = emptyMap()) {
    operator fun get(k: String): String? = fields[k]

    fun encode(): String {
        if (fields.isEmpty()) return type
        return type + "?" + fields.entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
    }

    companion object {
        fun of(type: String, vararg pairs: Pair<String, String>) = Message(type, pairs.toMap())

        fun decode(line: String): Message? {
            val t = line.trim()
            if (t.isEmpty()) return null
            val q = t.indexOf('?')
            if (q < 0) return Message(t)
            val type = t.substring(0, q)
            val map = LinkedHashMap<String, String>()
            t.substring(q + 1).split('&').forEach { kv ->
                if (kv.isEmpty()) return@forEach
                val i = kv.indexOf('=')
                if (i < 0) return@forEach
                map[URLDecoder.decode(kv.substring(0, i), "UTF-8")] = URLDecoder.decode(kv.substring(i + 1), "UTF-8")
            }
            return Message(type, map)
        }
    }
}

object Names {
    const val MAX = 16
    fun clean(raw: String): String {
        val s = raw.filter { it.isLetterOrDigit() || it == ' ' || it == '.' || it == '-' || it == '_' }.trim().take(MAX)
        return s.ifEmpty { "Player" }
    }
}

/** Client to host message types. */
object C2H {
    const val JOIN = "join"          // name, [id] to rejoin
    const val READY = "ready"        // role card seen
    const val PICK = "pick"          // night target
    const val VOTE = "vote"          // target, empty = abstain
    const val CHAT = "chat"          // mafia night chat, text
    const val SKIP = "skip"          // host only: skip timer
    const val START = "start"        // host only
    const val KICK = "kick"          // host only, id
    const val BOTS = "bots"          // host only, n = number of fake test players
    const val SETTINGS = "settings"  // host only
    const val LEAVE = "leave"
    const val PING = "ping"
}

/** Host to client message types. */
object H2C {
    const val WELCOME = "welcome"    // id, room, isHost
    const val STATE = "state"        // full personal view
    const val CHAT = "chat"          // from, text
    const val ERROR = "error"        // reason
    const val KICKED = "kicked"
    const val PONG = "pong"
}
