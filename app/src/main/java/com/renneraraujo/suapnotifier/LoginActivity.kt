package com.renneraraujo.suapnotifier

import android.app.Activity
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Abre a página de login do SUAP numa WebView (navegador real, por causa do reCAPTCHA).
 * Quando aparece o cookie `sessionid`, captura os cookies da sessão e volta.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var captured = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        webView = findViewById(R.id.webview)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                tryCaptureSession(view)
            }
        }

        webView.loadUrl("${SuapClient.BASE_URL}/accounts/login/?next=/")
    }

    private fun tryCaptureSession(view: WebView) {
        if (captured) return
        // Só captura depois de sair da tela de login, quando todos os cookies (sessão + dispositivo) já existem.
        val currentUrl = view.url ?: ""
        if (currentUrl.contains("/accounts/login")) return
        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()
        val raw = cookieManager.getCookie(SuapClient.BASE_URL) ?: return
        if (!raw.contains("sessionid")) return

        val cookies = raw.split(";").mapNotNull { piece ->
            val parts = piece.trim().split("=", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank()) parts[0].trim() to parts[1].trim() else null
        }.toMap()

        if (cookies.isEmpty()) return

        captured = true
        val userAgent = view.settings.userAgentString ?: SuapClient.DEFAULT_USER_AGENT
        Storage.saveSession(this, cookies, userAgent)
        Toast.makeText(this, "Sessão do SUAP salva.", Toast.LENGTH_SHORT).show()
        setResult(Activity.RESULT_OK)
        finish()
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}
