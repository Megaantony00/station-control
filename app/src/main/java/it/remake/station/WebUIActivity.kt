package it.remake.station

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import it.remake.station.data.AppLocale
import it.remake.station.data.SettingsStore
import it.remake.station.ui.StationTheme
import org.json.JSONObject

/** Pagine della Station raggiungibili dal menu della WebView. */
private val STATION_PAGES = listOf(
    AppLocale.t("Panoramica", "Overview") to "/overview.html",
    "Wi-Fi" to "/wifi.html#sub=35",
    AppLocale.t("Programmazione Wi-Fi", "Wi-Fi schedule") to "/wifi.html#sub=36",
    "WPS" to "/wifi.html#sub=37",
    "Band steering" to "/wifi.html#sub=band_steering",
    AppLocale.t("Filtro MAC", "MAC filter") to "/wifi.html#sub=38",
    AppLocale.t("Associazione porte", "Port mapping") to "/internet.html#sub=26",
    "Firewall" to "/internet.html#sub=22",
    "UPnP" to "/internet.html#sub=85",
    AppLocale.t("Stato", "Status") to "/status-and-support.html#sub=1",
    AppLocale.t("Riavvio", "Restart") to "/status-and-support.html#sub=41",
    AppLocale.t("Eventi", "Events") to "/status-and-support.html#sub=6",
    "WAN" to "/settings.html#sub=92",
)

/**
 * Pagina della Station dentro l'app (WebView). Serve per le impostazioni che
 * l'app non riesce a scrivere via API: il motore della pagina fa le POST come il browser.
 */
class WebUIActivity : FragmentActivity() {

    private var webView: WebView? = null
    private var requestedUrl: String? = null
    private var autoLoginDone = false

    companion object {
        const val EXTRA_PATH = "path"

        /** Apre una pagina della Station dentro l'app (login gia' compilato). */
        fun open(context: Context, path: String = "/overview.html") {
            context.startActivity(
                Intent(context, WebUIActivity::class.java).putExtra(EXTRA_PATH, path),
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val routerSettings = SettingsStore(this).load()
        val base = routerSettings.host.trimEnd('/')
        requestedUrl = base + (intent.getStringExtra(EXTRA_PATH) ?: "/overview.html")
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView?.canGoBack() == true) webView?.goBack() else finish()
            }
        })

        setContent {
            StationTheme(SettingsStore(this).load().theme) {
                var menu by remember { mutableStateOf(false) }

                fun goTo(path: String) {
                    val target = base + path
                    requestedUrl = target
                    webView?.loadUrl(target)
                }

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(AppLocale.t("Impostazioni Station", "Station settings"))
                            },
                            actions = {
                                TextButton(onClick = { menu = true }) {
                                    Text(
                                        AppLocale.t("Pagine", "Pages"),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    STATION_PAGES.forEach { (label, path) ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                menu = false
                                                goTo(path)
                                            },
                                        )
                                    }
                                }
                                TextButton(onClick = { finish() }) {
                                    Text(
                                        AppLocale.t("Chiudi", "Close"),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                titleContentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    },
                ) { padding ->
                    AndroidView(
                        modifier = Modifier.padding(padding).fillMaxSize(),
                        factory = { context ->
                            WebView(context).apply {
                                // Come Chrome desktop: la UI della Station è pensata per quel layout.
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.textZoom = 100
                                settings.userAgentString =
                                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                                        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView, pageUrl: String) {
                                        if (pageUrl.contains("login", ignoreCase = true)) {
                                            autoLoginDone = false
                                            view.evaluateJavascript(
                                                loginScript(
                                                    routerSettings.username,
                                                    routerSettings.password,
                                                ),
                                                null,
                                            )
                                            return
                                        }

                                        // Dopo il login la Station porta su overview: torna alla pagina richiesta.
                                        val target = requestedUrl
                                        if (target != null) {
                                            requestedUrl = null
                                            val current = pageUrl.substringBefore('?')
                                            if (current != target.substringBefore('?')) {
                                                view.loadUrl(target)
                                            }
                                        }
                                    }
                                }
                                loadUrl(requestedUrl!!)
                                webView = this
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppState.webUiOpen = true
    }

    override fun onStop() {
        AppState.webUiOpen = false
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    /**
     * Compila utente e password e preme "Accedi" da sola (una volta per pagina di login).
     * Se il campo password e' vuoto non fa nulla.
     */
    private fun loginScript(username: String, password: String): String {
        if (password.isBlank()) return "null"
        val user = JSONObject.quote(username)
        val pass = JSONObject.quote(password)
        val guard = if (autoLoginDone) "true" else "false"
        autoLoginDone = true
        return """
            (function(){
              if ($guard) return;
              var tries=0;
              var iv=setInterval(function(){
                var t=document.querySelector('input[type=text]');
                var p=document.querySelector('input[type=password]');
                if(t && p && !t.value && !p.value){
                  t.value=$user;t.dispatchEvent(new Event('input',{bubbles:true}));t.dispatchEvent(new Event('change',{bubbles:true}));
                  p.value=$pass;p.dispatchEvent(new Event('input',{bubbles:true}));p.dispatchEvent(new Event('change',{bubbles:true}));
                }
                if(t && p && t.value && p.value){
                  clearInterval(iv);
                  setTimeout(function(){
                    var all = Array.prototype.slice.call(document.querySelectorAll('input,button,a'));
                    var byText = all.find(function(el){
                      var txt = ((el.value||'') + ' ' + (el.textContent||'')).trim().toLowerCase();
                      return (el.tagName==='INPUT' || el.tagName==='BUTTON' || el.tagName==='A') &&
                             (txt.indexOf('accedi') >= 0 || txt.indexOf('login') >= 0 || txt.indexOf('entra') >= 0);
                    });
                    var submit = all.find(function(el){
                      return el.tagName==='INPUT' && (el.type==='submit' || el.type==='button');
                    });
                    var btn = byText || submit;
                    if (btn) { btn.click(); return; }
                    var form = document.querySelector('form');
                    if (form) form.submit();
                  }, 400);
                }
                if(++tries > 40) clearInterval(iv);
              }, 250);
            })();
        """.trimIndent()
    }
}



