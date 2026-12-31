package cz.darkwest.napadar

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri

/* Připomenutí. Kanál má vypnutou tečku na ikoně appky. */
object Remind {
    private fun prefs(c: Context) = c.getSharedPreferences("remind", Context.MODE_PRIVATE)

    private fun alarm(c: Context, id: String): PendingIntent = PendingIntent.getBroadcast(
        c, 0, Intent(c, RemindReceiver::class.java).setData(Uri.parse("napadar:remind/$id")).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    @Synchronized
    fun sync(c: Context) {
        try {
            val am = c.getSystemService(AlarmManager::class.java) ?: return
            val p = prefs(c)
            val old = p.getStringSet("ids", emptySet()) ?: emptySet()
            old.forEach { am.cancel(alarm(c, it)) }
            val d = Store.data(c) ?: return
            val items = d.getJSONObject("items")
            val ids = HashSet<String>()
            Store.alive(d).keys.forEach { id ->
                val at = items.getJSONObject(id).optLong("remind")
                // už ohlášené (stejný čas) se neopakuje
                if (at > 0 && p.getLong("done_$id", 0) != at) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, id))
                    ids.add(id)
                }
            }
            p.edit().putStringSet("ids", ids).apply()
        } catch (e: Exception) { android.util.Log.w("napadar", "remind", e) }
    }

    fun fire(c: Context, id: String) {
        val d = Store.data(c) ?: return
        val locked = Store.alive(d)[id] ?: return
        val x = d.getJSONObject("items").getJSONObject(id)
        val at = x.optLong("remind")
        if (at <= 0 || at > System.currentTimeMillis() + 60_000) return
        prefs(c).edit().putLong("done_$id", at).apply()
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel("remind", "Připomenutí", NotificationManager.IMPORTANCE_HIGH)
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
        val open = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java).setData(Uri.parse("napadar:n/$id")).putExtra("akce", "item:$id").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        nm.notify(id, 1, Notification.Builder(c, "remind")
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(if (locked) "Připomenutí" else x.optString("title").ifEmpty { "Připomenutí" })
            .setContentText(if (locked) "" else x.optString("text").take(120))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }
}

class RemindReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getStringExtra("id")
        if (id != null) Remind.fire(c, id) else { Remind.sync(c); Widgets.draw(c) }
    }
}
