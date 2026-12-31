package cz.darkwest.napadar

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.speech.RecognizerIntent
import android.view.WindowInsets
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar

class MainActivity : Activity() {
    private lateinit var web: WebView
    @Volatile private var action = ""
    @Volatile private var updating = false
    private var away = false
    private var asking = false
    private var files: ValueCallback<Array<Uri>>? = null

    inner class Bridge {
        @JavascriptInterface fun saveImage(b64: String): String = Images.save(applicationContext, b64)

        @JavascriptInterface fun load(): String = Store.load(applicationContext)

        @JavascriptInterface
        fun save(json: String) {
            Store.save(applicationContext, json)
            Remind.sync(applicationContext)
            Widgets.draw(applicationContext)
        }

        @JavascriptInterface
        fun pending(): String = action.also { action = "" }

        @JavascriptInterface fun canLock(): Boolean = getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

        @JavascriptInterface fun auth() { runOnUiThread { this@MainActivity.auth() } }

        @JavascriptInterface fun pickTime() { runOnUiThread { this@MainActivity.pickTime() } }

        @JavascriptInterface
        fun askNotif() {
            runOnUiThread { if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) }
        }

        @JavascriptInterface fun pinWidget(id: String) { runOnUiThread { pin(id) } }

        @JavascriptInterface
        fun exportBackup() {
            runOnUiThread {
                start(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "Napadar-zaloha.json"), 3, "Uložení zálohy tenhle telefon neumí.")
            }
        }

        @JavascriptInterface
        fun importBackup() {
            runOnUiThread {
                start(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 4, "Výběr souboru tenhle telefon neumí.")
            }
        }

        /* aktualizace: nejdřív jen obsah, APK jen když se změnila nativní část. Vše uvnitř appky. */
        @JavascriptInterface
        fun update(n: Int) {
            WebUpdate.update(this@MainActivity, n, { t -> msg(t) }, { installApk(n) },
                { runOnUiThread { web.clearCache(true); loadWeb() } })
        }

        @JavascriptInterface fun webOk() = WebUpdate.ok(this@MainActivity)

        /* číslo poslední verze je v přesměrování, bez limitů GitHub API */
        @JavascriptInterface
        fun latest() {
            Thread {
                var n = 0
                var con: HttpURLConnection? = null
                try {
                    con = URL("https://github.com/Darkwest21/napadar/releases/latest").openConnection() as HttpURLConnection
                    con.instanceFollowRedirects = false
                    con.connectTimeout = 8000
                    con.readTimeout = 8000
                    n = Regex("apk-(\\d+)").find(con.getHeaderField("Location") ?: "")?.groupValues?.get(1)?.toIntOrNull() ?: 0
                } catch (e: Exception) { } finally { con?.disconnect() }
                js("window.napTag&&napTag($n)")
            }.start()
        }
    }

    private fun installApk(n: Int) {
        if (updating) return
        if (!Updater.canInstall(this)) {
            msg("Povol Nápadáři instalaci aktualizací (jen jednou), vrať se a klepni znovu.")
            runOnUiThread { Updater.openPermission(this) }
            return
        }
        updating = true
        Thread {
            try { Updater.run(this, "https://github.com/Darkwest21/napadar/releases/download/apk-$n/napadar.apk") { msg(it) } }
            finally { updating = false }
        }.start()
    }

    private fun auth() {
        asking = true
        if (Build.VERSION.SDK_INT >= 30) {
            BiometricPrompt.Builder(this).setTitle("Nápadář")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
                .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { asking = false; js("window.napAuthDone&&napAuthDone(true)") }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { asking = false }
                })
        } else {
            val km = getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val i = km?.createConfirmDeviceCredentialIntent("Nápadář", "Odemkni zápis")
            if (i != null) start(i, 2, "Nejde ověřit zámek telefonu.")
        }
    }

    private fun pickTime() {
        val c = Calendar.getInstance()
        DatePickerDialog(this, { _, y, m, d ->
            TimePickerDialog(this, { _, h, min ->
                val t = Calendar.getInstance().apply { set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                if (t > System.currentTimeMillis()) js("window.napPicked&&napPicked($t)")
                else Toast.makeText(this, "Ten čas už byl.", Toast.LENGTH_LONG).show()
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun pin(id: String) {
        val d = Store.data(this) ?: return
        val list = d.getJSONObject("items").optJSONObject(id)?.optString("kind") == "seznam"
        val m = getSystemService(AppWidgetManager::class.java)
        if (m != null && m.isRequestPinAppWidgetSupported) {
            // systém do zprávy doplní číslo nového widgetu, proto musí být MUTABLE
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val done = PendingIntent.getBroadcast(this, 0,
                Intent(this, WidgetAction::class.java).setData(android.net.Uri.parse("napadar:pin/$id")).putExtra("id", id), flags)
            m.requestPinAppWidget(ComponentName(this, if (list) ListWidget::class.java else NoteWidget::class.java), null, done)
        } else Toast.makeText(this, "Podrž prst na ploše → Widgety → Nápadář", Toast.LENGTH_LONG).show()
    }

    private fun voice() {
        start(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "cs-CZ"), 5, "V telefonu chybí rozpoznávání hlasu.")
    }

    private fun start(i: Intent, code: Int, fail: String) {
        try { startActivityForResult(i, code) } catch (e: Exception) { Toast.makeText(this, fail, Toast.LENGTH_LONG).show() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 6) {
            // po výběru obrázku se nic nezamyká ani nenačítá znovu; odpovědět se musí i po zrušení
            away = false
            files?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            files = null
            return
        }
        if (resultCode != RESULT_OK) return
        try {
            val uri = data?.data
            when (requestCode) {
                2 -> js("window.napAuthDone&&napAuthDone(true)")
                3 -> if (uri != null) {
                    contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Images.pack(this, Store.load(this)).toByteArray()) }
                    Toast.makeText(this, "Záloha uložena.", Toast.LENGTH_LONG).show()
                }
                4 -> if (uri != null) {
                    val s = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    js("window.napImported&&napImported(" + JSONObject.quote(Images.unpack(this, s)) + ")")
                }
                5 -> {
                    val t = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
                    action = "text:$t"
                    js("window.napResume&&napResume()")
                }
            }
        } catch (e: Exception) { Toast.makeText(this, "Nepovedlo se to.", Toast.LENGTH_LONG).show() }
    }

    private fun take(i: Intent?) {
        val a = i?.getStringExtra("akce") ?: return
        i.removeExtra("akce")
        // otevření z historie nesmí akci widgetu zopakovat
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (a.startsWith("voice:")) voice() else action = a
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
        js("window.napResume&&napResume()")
    }

    private fun js(code: String) { runOnUiThread { web.evaluateJavascript(code, null) } }
    private fun msg(t: String) = js("window.napUpd&&napUpd(" + JSONObject.quote(t) + ")")

    private fun loadWeb() {
        WebUpdate.loading()
        web.loadUrl(START_URL)
        web.removeCallbacks(watchdog)
        web.postDelayed(watchdog, 20_000)
    }

    private val watchdog = Runnable { if (WebUpdate.broken(this)) { web.clearCache(true); web.loadUrl(START_URL) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WebUpdate.start(this)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.textZoom = 100
        web.addJavascriptInterface(Bridge(), "NapApp")
        val loader = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebUpdate.handler(applicationContext))
            .addPathHandler("/img/", WebViewAssetLoader.InternalStoragePathHandler(applicationContext, Images.dir(applicationContext))).build()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? = loader.shouldInterceptRequest(req.url)
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean = req.url.host != HOST
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                files?.onReceiveValue(null)
                files = callback
                try { startActivityForResult(params.createIntent(), 6) } catch (e: Exception) {
                    files = null
                    Toast.makeText(this@MainActivity, "Výběr obrázku tenhle telefon neumí.", Toast.LENGTH_LONG).show()
                    return false
                }
                return true
            }
        }
        val bg = android.graphics.Color.parseColor("#151624")
        web.setBackgroundColor(bg)
        val root = FrameLayout(this)
        root.setBackgroundColor(bg)
        root.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        setContentView(root)
        @Suppress("DEPRECATION")
        window.statusBarColor = bg
        @Suppress("DEPRECATION")
        window.navigationBarColor = bg
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { doBack() }
        }
        if (savedInstanceState == null) take(intent)
        loadWeb()
        Remind.sync(this)
        Images.clean(this)
    }

    override fun onStop() {
        super.onStop()
        away = true
    }

    override fun onResume() {
        super.onResume()
        // po návratu z pozadí se načtou změny z widgetů a zamčené zápisy se zase zamknou
        if (away) {
            away = false
            // návrat z ověřovacího okna nesmí hned zase zamknout
            if (asking) asking = false else js("window.napHide&&napHide();window.napResume&&napResume()")
        }
        try { getSystemService(NotificationManager::class.java)?.cancelAll() } catch (e: Exception) { }
    }

    private fun doBack() {
        web.evaluateJavascript("window.napBack?napBack():false") { r -> if (r != "true") moveTaskToBack(true) }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { doBack() }

    companion object {
        const val HOST = "appassets.androidplatform.net"
        const val START_URL = "https://appassets.androidplatform.net/assets/www/index.html"
    }
}
