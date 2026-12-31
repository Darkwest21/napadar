package cz.darkwest.napadar

import android.content.Context
import org.json.JSONObject
import java.io.File

/* Všechny zápisy v jednom souboru v telefonu; vedle něj záloha předchozího dobrého stavu. */
object Store {
    private fun file(c: Context) = File(c.filesDir, "data.json")
    private fun bak(c: Context) = File(c.filesDir, "data.bak")

    private fun valid(s: String) = try { JSONObject(s).getJSONObject("items").has("root") } catch (e: Exception) { false }

    @Synchronized
    fun load(c: Context): String {
        for (f in listOf(file(c), bak(c))) {
            val s = try { f.readText() } catch (e: Exception) { "" }
            if (valid(s)) return s
        }
        return ""
    }

    @Synchronized
    fun save(c: Context, s: String) {
        if (!valid(s)) return
        val tmp = File(c.filesDir, "data.tmp")
        tmp.writeText(s)
        val f = file(c)
        if (f.exists()) f.copyTo(bak(c), overwrite = true)
        tmp.renameTo(f)
    }

    fun data(c: Context): JSONObject? = load(c).let { if (it.isEmpty()) null else JSONObject(it) }

    /* id všech položek mimo koš, s příznakem, že leží v zamčené složce nebo je sama zamčená */
    fun alive(d: JSONObject): LinkedHashMap<String, Boolean> {
        val out = LinkedHashMap<String, Boolean>()
        val items = d.getJSONObject("items")
        fun walk(id: String, locked: Boolean) {
            val kids = items.optJSONObject(id)?.optJSONArray("kids") ?: return
            for (i in 0 until kids.length()) {
                val k = kids.getString(i)
                val x = items.optJSONObject(k) ?: continue
                val l = locked || x.optBoolean("lock")
                out[k] = l
                walk(k, l)
            }
        }
        walk("root", false)
        return out
    }
}
