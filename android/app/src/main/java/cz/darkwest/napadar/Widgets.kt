package cz.darkwest.napadar

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import org.json.JSONObject

object Widgets {
    private val COLORS = arrayOf("#f5b942", "#5fd0c5", "#ff8f7a", "#b7a2ff", "#8fd16a", "#7fb4ff")
    private val ROWS = intArrayOf(R.id.r0, R.id.r1, R.id.r2, R.id.r3, R.id.r4, R.id.r5, R.id.r6, R.id.r7)

    fun color(x: JSONObject) = Color.parseColor(COLORS[x.optInt("color").coerceIn(0, 5)])

    fun prefs(c: Context) = c.getSharedPreferences("wid", Context.MODE_PRIVATE)

    private fun open(c: Context, action: String): PendingIntent = PendingIntent.getActivity(
        c, action.hashCode(),
        Intent(c, MainActivity::class.java).setData(Uri.parse("napadar:" + Uri.encode(action))).putExtra("akce", action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun draw(c: Context) {
        try {
            val m = AppWidgetManager.getInstance(c) ?: return
            m.getAppWidgetIds(ComponentName(c, QuickWidget::class.java)).forEach { m.updateAppWidget(it, quick(c)) }
            val d = Store.data(c)
            m.getAppWidgetIds(ComponentName(c, NoteWidget::class.java)).forEach { m.updateAppWidget(it, note(c, d, it)) }
            m.getAppWidgetIds(ComponentName(c, ListWidget::class.java)).forEach { m.updateAppWidget(it, list(c, d, it)) }
        } catch (e: Exception) { android.util.Log.w("napadar", "widget", e) }
    }

    private fun quick(c: Context) = RemoteViews(c.packageName, R.layout.widget_quick).apply {
        setOnClickPendingIntent(R.id.q_idea, open(c, "new:napad"))
        setOnClickPendingIntent(R.id.q_note, open(c, "new:poznamka"))
        setOnClickPendingIntent(R.id.q_list, open(c, "new:seznam"))
        setOnClickPendingIntent(R.id.q_voice, open(c, "voice:"))
    }

    /* položka widgetu: ta, kterou uživatel poslal „Na plochu“, jinak první vhodná (připnuté mají přednost) */
    private fun pick(c: Context, d: JSONObject?, wid: Int, list: Boolean): Pair<String, Boolean>? {
        if (d == null) return null
        val alive = Store.alive(d)
        val items = d.getJSONObject("items")
        val saved = prefs(c).getString("w$wid", null)
        if (saved != null) return alive[saved]?.let { saved to it }
        val ok = alive.entries.filter { !it.value && (items.getJSONObject(it.key).optString("kind") == "seznam") == list }
        val best = ok.firstOrNull { items.getJSONObject(it.key).optBoolean("pin") } ?: ok.firstOrNull()
        return best?.let { it.key to false }
    }

    private fun note(c: Context, d: JSONObject?, wid: Int): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_note)
        val p = pick(c, d, wid, false)
        if (p == null) {
            v.setTextViewText(R.id.title, "Nápadář")
            v.setTextViewText(R.id.body, "Otevři poznámku a dej „Na plochu“.")
            v.setTextViewText(R.id.meta, "")
            v.setOnClickPendingIntent(R.id.wroot, open(c, "open:"))
            return v
        }
        val items = d!!.getJSONObject("items")
        val x = items.getJSONObject(p.first)
        val kids = x.getJSONArray("kids")
        val names = (0 until kids.length()).mapNotNull { items.optJSONObject(kids.getString(it)) }
            .joinToString("\n") { "• " + it.optString("title").ifEmpty { "bez názvu" } }
        v.setTextViewText(R.id.title, x.optString("title").ifEmpty { "bez názvu" })
        v.setTextViewText(R.id.body, if (p.second) "zamčeno" else listOf(x.optString("text").take(300), names).filter { it.isNotEmpty() }.joinToString("\n"))
        v.setTextViewText(R.id.meta, if (kids.length() > 0) "složka · větve: ${kids.length()}" else "")
        v.setInt(R.id.stripe, "setBackgroundColor", color(x))
        v.setTextColor(R.id.meta, color(x))
        v.setOnClickPendingIntent(R.id.wroot, open(c, "item:" + p.first))
        return v
    }

    private fun list(c: Context, d: JSONObject?, wid: Int): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_list)
        ROWS.forEach { v.setViewVisibility(it, View.GONE) }
        val p = pick(c, d, wid, true)
        if (p == null) {
            v.setTextViewText(R.id.title, "Zatím žádný seznam")
            v.setOnClickPendingIntent(R.id.title, open(c, "new:seznam"))
            return v
        }
        val x = d!!.getJSONObject("items").getJSONObject(p.first)
        v.setTextViewText(R.id.title, x.optString("title").ifEmpty { "bez názvu" } + if (p.second) " (zamčeno)" else "")
        v.setInt(R.id.stripe, "setBackgroundColor", color(x))
        v.setOnClickPendingIntent(R.id.title, open(c, "item:" + p.first))
        if (p.second) return v
        val todos = x.getJSONArray("todos")
        // nehotové napřed, ať se na widget vejdou
        val order = (0 until todos.length()).sortedBy { todos.getJSONObject(it).optBoolean("d") }
        order.take(ROWS.size).forEachIndexed { row, i ->
            val t = todos.getJSONObject(i)
            val done = t.optBoolean("d")
            v.setViewVisibility(ROWS[row], View.VISIBLE)
            v.setTextViewText(ROWS[row], (if (done) "☑  " else "☐  ") + t.optString("t"))
            v.setInt(ROWS[row], "setPaintFlags", Paint.ANTI_ALIAS_FLAG or if (done) Paint.STRIKE_THRU_TEXT_FLAG else 0)
            val intent = Intent(c, WidgetAction::class.java).setData(Uri.parse("napadar:tick/${p.first}/$i"))
                .putExtra("id", p.first).putExtra("i", i).putExtra("t", t.optString("t"))
            v.setOnClickPendingIntent(ROWS[row], PendingIntent.getBroadcast(c, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        return v
    }
}

/* odškrtnutí položky přímo na ploše; po kliknutí „Na plochu“ si widget zapamatuje svou položku */
class WidgetAction : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getStringExtra("id") ?: return
        val wid = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        if (wid != 0) {
            Widgets.prefs(c).edit().putString("w$wid", id).commit()
        } else synchronized(Store) {
            val d = Store.data(c) ?: return
            val t = d.getJSONObject("items").optJSONObject(id)?.optJSONArray("todos")?.optJSONObject(i.getIntExtra("i", -1))
            if (t != null && t.optString("t") == i.getStringExtra("t")) {
                t.put("d", !t.optBoolean("d"))
                Store.save(c, d.toString())
            }
        }
        Widgets.draw(c)
    }
}

abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = Widgets.draw(context)
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val e = Widgets.prefs(context).edit()
        appWidgetIds.forEach { e.remove("w$it") }
        e.apply()
    }
}

class QuickWidget : BaseWidget()
class NoteWidget : BaseWidget()
class ListWidget : BaseWidget()
