package cz.darkwest.napadar

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.File

/* Obrázky jsou jako soubory v soukromé složce appky; v data.json je jen jejich jméno. */
object Images {
    private val NAME = Regex("[a-z0-9]+\\.jpg")

    fun dir(c: Context) = File(c.filesDir, "img").apply { mkdirs() }

    fun save(c: Context, b64: String): String = try {
        val name = "i" + System.currentTimeMillis().toString(36) + ".jpg"
        File(dir(c), name).writeBytes(Base64.decode(b64, Base64.DEFAULT))
        name
    } catch (e: Exception) { "" }

    /* smaže soubory, na které už neodkazují data ani jejich záloha */
    fun clean(c: Context) {
        val used = listOf("data.json", "data.bak").map { File(c.filesDir, it) }.filter { it.isFile }.joinToString("") { it.readText() }
        if (used.isEmpty()) return
        dir(c).listFiles()?.forEach { if (!used.contains(it.name)) it.delete() }
    }

    /* do zálohy se obrázky přibalí, při obnově se zase rozbalí */
    fun pack(c: Context, json: String): String {
        val d = JSONObject(json)
        val imgs = JSONObject()
        dir(c).listFiles()?.filter { json.contains(it.name) }?.forEach { imgs.put(it.name, Base64.encodeToString(it.readBytes(), Base64.NO_WRAP)) }
        return d.put("images", imgs).toString()
    }

    fun unpack(c: Context, json: String): String {
        val d = JSONObject(json)
        val imgs = d.optJSONObject("images") ?: return json
        for (k in imgs.keys()) if (NAME.matches(k)) File(dir(c), k).writeBytes(Base64.decode(imgs.getString(k), Base64.DEFAULT))
        d.remove("images")
        return d.toString()
    }
}
