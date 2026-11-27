package com.company.erpnext

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var store: SecureCredentialsStore
    private lateinit var loginContainer: ScrollView
    private lateinit var webContainer: LinearLayout
    private lateinit var erpWebView: WebView
    private lateinit var progressBar: ProgressBar

    private lateinit var etErpUrl: EditText
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var cbConsent: CheckBox

    private var activeBaseUrl: String = ""
    private var pendingUser: String = ""
    private var pendingPass: String = ""
    private var attemptedAutoLogin: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = SecureCredentialsStore(this)

        loginContainer = findViewById(R.id.loginContainer)
        webContainer = findViewById(R.id.webContainer)
        erpWebView = findViewById(R.id.erpWebView)
        progressBar = findViewById(R.id.progressBar)

        etErpUrl = findViewById(R.id.etErpUrl)
        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        cbConsent = findViewById(R.id.cbConsent)

        val btnLogin: Button = findViewById(R.id.btnLogin)
        val tvClearData: TextView = findViewById(R.id.tvClearData)
        val tvBackToLogin: TextView = findViewById(R.id.tvBackToLogin)

        configureOptimizedWebView()
        prefillSavedCredentials()

        btnLogin.setOnClickListener {
            val rawUrl = etErpUrl.text.toString().trim().trimEnd('/')
            val user = etUsername.text.toString().trim()
            val pass = etPassword.text.toString()

            if (!rawUrl.startsWith("https://") || !Patterns.WEB_URL.matcher(rawUrl).matches()) {
                Toast.makeText(this, "يرجى إدخال رابط HTTPS صحيح لنظام ERPNext", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (user.isBlank() || pass.isBlank()) {
                Toast.makeText(this, "يرجى إدخال اسم المستخدم وكلمة المرور", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (cbConsent.isChecked) {
                store.saveWithConsent(true, rawUrl, user, pass)
            }

            openErpNext(rawUrl, user, pass)
        }

        tvClearData.setOnClickListener {
            store.clearAll()
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            etErpUrl.setText("")
            etUsername.setText("")
            etPassword.setText("")
            cbConsent.isChecked = false
            Toast.makeText(this, "تم مسح جميع البيانات المحفوظة بأمان", Toast.LENGTH_SHORT).show()
        }

        tvBackToLogin.setOnClickListener {
            webContainer.visibility = View.GONE
            loginContainer.visibility = View.VISIBLE
            erpWebView.stopLoading()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webContainer.visibility == View.VISIBLE && erpWebView.canGoBack()) {
                    erpWebView.goBack()
                } else if (webContainer.visibility == View.VISIBLE) {
                    webContainer.visibility = View.GONE
                    loginContainer.visibility = View.VISIBLE
                } else {
                    finish()
                }
            }
        })
    }

    private fun prefillSavedCredentials() {
        val saved = store.loadIfConsented() ?: return
        etErpUrl.setText(saved.url)
        etUsername.setText(saved.username)
        etPassword.setText(saved.password)
        cbConsent.isChecked = true
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureOptimizedWebView() {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(erpWebView, true)

        erpWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }

        erpWebView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                progressBar.progress = newProgress
            }
        }

        erpWebView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                if (url != null && url.contains("/login") && !attemptedAutoLogin && pendingUser.isNotBlank()) {
                    attemptedAutoLogin = true
                    injectErpNext15Login(view, pendingUser, pendingPass)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    Toast.makeText(
                        this@MainActivity,
                        "تعذر الاتصال بخادم ERPNext، تحقق من الإنترنت أو الرابط",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun openErpNext(baseUrl: String, username: String, password: String) {
        activeBaseUrl = baseUrl
        pendingUser = username
        pendingPass = password
        attemptedAutoLogin = false

        loginContainer.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        erpWebView.loadUrl("$baseUrl/app")
    }

    private fun injectErpNext15Login(view: WebView?, username: String, password: String) {
        val safeUser = JSONObject.quote(username)
        val safePass = JSONObject.quote(password)
        val js = "(function() {" +
            "var u = document.getElementById('login_email');" +
            "var p = document.getElementById('login_password');" +
            "var form = document.querySelector('.form-login');" +
            "if (u && p && form) {" +
            "u.value = " + safeUser + ";" +
            "p.value = " + safePass + ";" +
            "u.dispatchEvent(new Event('input', { bubbles: true }));" +
            "p.dispatchEvent(new Event('input', { bubbles: true }));" +
            "setTimeout(function() {" +
            "var btn = form.querySelector(\"button[type='submit']\");" +
            "if (btn) btn.click();" +
            "}, 300);" +
            "}" +
            "})();"
        view?.evaluateJavascript(js, null)
    }

    override fun onDestroy() {
        erpWebView.stopLoading()
        erpWebView.destroy()
        super.onDestroy()
    }
}
