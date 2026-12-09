package app.notibridge

import org.json.JSONObject

/** type: "post" (mirror a notification) or "dismiss" (two-way dismissal sync). */
data class Msg(
    val type: String,
    val from: String,
    val key: String,
    val pkg: String = "",
    val app: String = "",
    val title: String = "",
    val text: String = "",
    val ts: Long = 0L,
) {
    fun toBytes(): ByteArray = JSONObject().apply {
        put("t", type); put("f", from); put("k", key); put("p", pkg)
        put("a", app); put("ti", title); put("tx", text); put("ts", ts)
    }.toString().toByteArray()

    companion object {
        fun parse(b: ByteArray): Msg {
            val o = JSONObject(String(b))
            return Msg(
                o.getString("t"), o.getString("f"), o.getString("k"),
                o.optString("p"), o.optString("a"), o.optString("ti"),
                o.optString("tx"), o.optLong("ts"),
            )
        }
    }
}
