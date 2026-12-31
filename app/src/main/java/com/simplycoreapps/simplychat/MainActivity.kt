package com.simplycoreapps.simplychat

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebResourceError
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.lang.ref.WeakReference

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uris = WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data)
        fileCallback?.onReceiveValue(uris)
        fileCallback = null
    }

    // 31/12/2026 (Marko): al primo avvio chiede tutti i permessi insieme (notifiche, fotocamera, microfono).
    private val firstPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (false) askFullScreenIntentIfNeeded()
        if (!pageLoaded) webView.reload()
    }

    // 31/12/2026 (Marko): al primo avvio la pagina restava bianca. Se non finisce di caricare, ricarico da solo.
    private var pageLoaded = false
    private val watchdog = Handler(Looper.getMainLooper())
    private val reloadIfStuck = object : Runnable {
        override fun run() {
            if (!pageLoaded && ::webView.isInitialized) { webView.reload(); watchdog.postDelayed(this, 10000) }
        }
    }

    companion object {
        private var current: WeakReference<MainActivity>? = null
        fun onTokenRefreshed(token: String) {
            current?.get()?.let { a -> a.runOnUiThread { a.sendTokenToPage(token) } }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        Notifier.ensureChannel(this)

        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        setContentView(webView)

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportMultipleWindows(false)
            userAgentString = "$userAgentString SimplyChatApp/${BuildConfigCompat.VERSION}" +
                " (free)"
        }
        webView.addJavascriptInterface(SimplyBridge(), "SimplyNative")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                val scheme = uri.scheme ?: ""
                if ((scheme == "http" || scheme == "https") && isOwnHost(uri.host)) return false
                openExternal(uri)
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                if (view.progress >= 100 && url != null && url.startsWith("http")) pageLoaded = true
                storedToken()?.let { sendTokenToPage(it) }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!request.isForMainFrame) return
                pageLoaded = false
                val why = JSONObject.quote(error.description?.toString() ?: "errore")
                view.loadDataWithBaseURL(null,
                    "<html><body style='font-family:sans-serif;text-align:center;padding:40px 20px'>" +
                    "<h3>SimplyChat non si è caricata</h3><p>Motivo: <b id='w'></b></p>" +
                    "<p>Controlla internet e premi Riprova.</p>" +
                    "<button style='font-size:18px;padding:12px 28px' onclick=\"location.href='" + Config.BASE_URL + "'\">Riprova</button>" +
                    "<script>document.getElementById('w').textContent=" + why + "</script></body></html>",
                    "text/html", "utf-8", null)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            // Fotocamera e microfono per chiamate, foto e vocali, solo per il nostro sito.
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    if (isOwnHost(request.origin.host)) request.grant(request.resources) else request.deny()
                }
            }

            override fun onShowFileChooser(
                view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    val intent = params.createIntent().apply {
                        if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                    }
                    fileChooser.launch(intent)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else {
                    isEnabled = false; onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(urlFromIntent(intent) ?: Config.BASE_URL)
        }

        watchdog.postDelayed(reloadIfStuck, 8000)
        fetchToken()
        askPermissionsFirstTime()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        urlFromIntent(intent)?.let { webView.loadUrl(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized && !pageLoaded) webView.reload()
    }

    override fun onDestroy() {
        watchdog.removeCallbacks(reloadIfStuck)
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    /** Legge link/esito dall'intent della notifica e costruisce l'URL da aprire. */
    private fun urlFromIntent(i: Intent?): String? {
        if (i == null) return null
        val link = i.getStringExtra(Config.EXTRA_LINK)
        val esito = i.getStringExtra(Config.EXTRA_ESITO)
        Notifier.cancel(this, i.getIntExtra(Config.EXTRA_NOTIF_ID, 0))
        if (link == null && esito == null) return null
        val base = Uri.parse(Config.BASE_URL)
        var uri = if (link.isNullOrBlank()) base else Uri.parse(link)
        if (uri.scheme == null) {
            // link relativo: lo attacco al sito
            uri = Uri.parse(Config.BASE_URL.trimEnd('/') + "/" + link!!.trimStart('/'))
        }
        if (esito != null) uri = uri.buildUpon().appendQueryParameter("esito", esito).build()
        // un link verso un altro sito si apre nel browser
        if (!isOwnHost(uri.host)) {
            openExternal(uri); return null
        }
        return uri.toString()
    }

    private fun isOwnHost(host: String?): Boolean =
        host != null && (host == Config.BASE_HOST || host.endsWith("." + Config.BASE_HOST))

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) { }
    }

    // ---------- Token FCM ----------

    private fun storedToken(): String? =
        getSharedPreferences(Config.PREFS, MODE_PRIVATE).getString(Config.PREF_TOKEN, null)

    private fun fetchToken() {
        // Versione Free: nessun servizio Google, quindi nessun token di notifica.
    }

    fun sendTokenToPage(token: String) {
        if (!::webView.isInitialized) return
        val t = JSONObject.quote(token)
        webView.evaluateJavascript(
            "(function(){try{window.SimplyFcmToken=$t;" +
                "window.dispatchEvent(new CustomEvent('simply-fcm-token',{detail:{token:$t}}));}catch(e){}})();",
            null
        )
    }

    inner class SimplyBridge {
        @JavascriptInterface
        fun getFcmToken(): String = storedToken() ?: ""

        @JavascriptInterface
        fun isApp(): Boolean = true
    }

    // ---------- Permessi al primo avvio ----------

    private fun askPermissionsFirstTime() {
        val want = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) want += Manifest.permission.POST_NOTIFICATIONS
        val missing = want.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            firstPermissions.launch(missing.toTypedArray())
        } else if (false) {
            askFullScreenIntentIfNeeded()
        }
    }

    private fun askFullScreenIntentIfNeeded() {
        if (Build.VERSION.SDK_INT < 34) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.canUseFullScreenIntent()) return
        val prefs = getSharedPreferences(Config.PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(Config.PREF_ASKED_FSI, false)) return
        prefs.edit().putBoolean(Config.PREF_ASKED_FSI, true).apply()
        AlertDialog.Builder(this)
            .setTitle("Avvisi a schermo intero")
            .setMessage("Per far accendere lo schermo con gli avvisi delle giocate anche a telefono bloccato, consenti \"Notifiche a schermo intero\" per SimplyChat.")
            .setPositiveButton("Apri impostazioni") { _, _ ->
                try {
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))
                    )
                } catch (_: ActivityNotFoundException) { }
            }
            .setNegativeButton("Dopo", null)
            .show()
    }
}

private object BuildConfigCompat {
    const val VERSION = "0.1"
}
