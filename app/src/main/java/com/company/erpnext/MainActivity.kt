package com.company.erpnext

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    companion object {
        private const val ALLOWED_HOST = "82.114.181.150"
        private val ALLOWED_PORTS = setOf(80, 443, 4480, 777)
    }

    private lateinit var store: SecureCredentialsStore
    private lateinit var loginContainer: ScrollView
    private lateinit var webContainer: LinearLayout
    private lateinit var erpWebView: WebView
    private lateinit var progressBar: ProgressBar

    private lateinit var urlLayout: TextInputLayout
    private lateinit var urlInput: TextInputEditText
    private lateinit var usernameInput: TextInputEditText
    private lateinit var passwordInput: TextInputEditText
    private lateinit var saveSwitch: SwitchMaterial

    private var pendingUser: String = ""
    private var pendingPass: String = ""
    private var attemptedAutoLogin = false
    private var loginSucceeded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = SecureCredentialsStore(this)

        loginContainer = findViewById(R.id.loginContainer)
        webContainer = findViewById(R.id.webContainer)
        erpWebView = findViewById(R.id.erpWebView)
        progressBar = findViewById(R.id.progressBar)
        urlLayout = findViewById(R.id.urlLayout)
        urlInput = findViewById(R.id.etErpUrl)
        usernameInput = findViewById(R.id.etUsername)
        passwordInput = findViewById(R.id.etPassword)
        saveSwitch = findViewById(R.id.saveCredentialsSwitch)

        val btnLogin: Button = findViewById(R.id.btnLogin)
        val tvClearData: TextView = findViewById(R.id.tvClearData)
        val tvBackToLogin: TextView = findViewById(R.id.tvBackToLogin)

        configureOptimizedWebView()
        setupSavedProfiles()

        btnLogin.setOnClickListener {
            val baseUrl = normalizeAllowedUrl(urlInput.text.toString().trim())
            val user = usernameInput.text.toString().trim()
            val pass = passwordInput.text.toString()

            if (baseUrl == null) {
                urlLayout.error = "أدخل عنوانًا صحيحًا على: $ALLOWED_HOST"
                Toast.makeText(this, "يرجى إدخال عنوان الخادم الصحيح", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            urlLayout.error = null

            if (user.isBlank() || pass.isBlank()) {
                Toast.makeText(this, "يرجى إدخال اسم المستخدم وكلمة المرور", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            openErpNext(baseUrl, user, pass, saveSwitch.isChecked)
        }

        tvClearData.setOnClickListener {
            store.clearAll()
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            urlInput.setText("")
            usernameInput.setText("")
            passwordInput.setText("")
            saveSwitch.isChecked = false
            setupSavedProfiles()
            Toast.makeText(this, "تم مسح الحسابات والبيانات المحفوظة", Toast.LENGTH_SHORT).show()
        }

        tvBackToLogin.setOnClickListener {
            erpWebView.stopLoading()
            webContainer.visibility = View.GONE
            loginContainer.visibility = View.VISIBLE
            pendingUser = ""
            pendingPass = ""
            loginSucceeded = false
            setupSavedProfiles()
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

        val lastProfile = store.loadLastProfile()
        if (lastProfile != null) {
            urlInput.setText(lastProfile.url)
            usernameInput.setText(lastProfile.username)
            passwordInput.setText(lastProfile.password)
            saveSwitch.isChecked = true
            openErpNext(lastProfile.url, lastProfile.username, lastProfile.password, true)
        }
    }

    private fun setupSavedProfiles() {
        val profiles = store.loadProfiles()
        if (profiles.isEmpty()) return

        val labels = profiles.map { it.url }
        val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, labels.distinct())
        urlLayout.editText?.setAdapter(adapter)

        urlLayout.editText?.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && labels.isNotEmpty()) (urlLayout.editText as? android.widget.AutoCompleteTextView)?.showDropDown()
        }

        (urlLayout.editText as? android.widget.AutoCompleteTextView)?.setOnItemClickListener { _, _, position, _ ->
            val url = labels.distinct().getOrNull(position) ?: return@setOnItemClickListener
            val profile = profiles.firstOrNull { it.url == url } ?: return@setOnItemClickListener
            urlInput.setText(profile.url)
            usernameInput.setText(profile.username)
            passwordInput.setText(profile.password)
            saveSwitch.isChecked = true
        }

        val last = profiles.first()
        if (urlInput.text.isNullOrBlank()) {
            urlInput.setText(last.url)
            usernameInput.setText(last.username)
            passwordInput.setText(last.password)
            saveSwitch.isChecked = true
        }
    }

    private fun normalizeAllowedUrl(input: String): String? {
        if (input.isBlank()) return null
        val candidate = if (input.contains("://")) input else "http://$input"
        val uri = try { Uri.parse(candidate) } catch (_: Exception) { return null }
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (!uri.host.equals(ALLOWED_HOST, ignoreCase = true)) return null
        if (uri.userInfo != null) return null

        val port = uri.port
        if (port != -1 && port !in ALLOWED_PORTS) return null
        return uri.toString().trimEnd('/').ifBlank { "$scheme://$ALLOWED_HOST" }
    }

    private fun isAllowedHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = try { Uri.parse(url) } catch (_: Exception) { return false }
        val port = uri.port
        val portAllowed = port == -1 || port in ALLOWED_PORTS
        return (uri.scheme == "http" || uri.scheme == "https") &&
            uri.host.equals(ALLOWED_HOST, ignoreCase = true) && portAllowed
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
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                if (request?.isForMainFrame == true && !isAllowedHost(request.url.toString())) {
                    Toast.makeText(this@MainActivity, "تم منع الانتقال إلى خادم غير معتمد", Toast.LENGTH_SHORT).show()
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (!isAllowedHost(url)) {
                    view?.stopLoading()
                    return
                }
                progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                if (url == null || !isAllowedHost(url)) return

                val isLoginPage = url.contains("/login", ignoreCase = true)
                if (isLoginPage) {
                    if (!attemptedAutoLogin && pendingUser.isNotBlank()) {
                        attemptedAutoLogin = true
                        injectErpNextLogin(view, pendingUser, pendingPass)
                    }
                } else {
                    val arrivedInApp = url.contains("/app", ignoreCase = true) ||
                        url.contains("/desk", ignoreCase = true)
                    if (arrivedInApp && pendingUser.isNotBlank() && !loginSucceeded) {
                        loginSucceeded = true
                        val consented = saveSwitch.isChecked
                        if (consented) {
                            val urlBase = erpWebView.originalUrl?.let { original ->
                                normalizeAllowedUrl(original)
                            } ?: url.substringBefore("/app")
                            store.saveProfile(urlBase, pendingUser, pendingPass)
                        }
                    }
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    Toast.makeText(this@MainActivity, "تعذر الاتصال بالخادم، تحقق من الإنترنت والمنفذ", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun openErpNext(baseUrl: String, username: String, password: String, saveOnSuccess: Boolean) {
        pendingUser = username
        pendingPass = password
        attemptedAutoLogin = false
        loginSucceeded = false
        saveSwitch.isChecked = saveOnSuccess

        loginContainer.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        val destination = if (baseUrl.contains("/app")) baseUrl else "$baseUrl/app"
        erpWebView.loadUrl(destination)
    }

    private fun injectErpNextLogin(view: WebView?, username: String, password: String) {
        val safeUser = JSONObject.quote(username)
        val safePass = JSONObject.quote(password)
        val js = "(function(){" +
            "var u=document.getElementById('login_email');" +
            "var p=document.getElementById('login_password');" +
            "var form=document.querySelector('.form-login');" +
            "if(u&&p&&form){" +
            "u.value=" + safeUser + ";" +
            "p.value=" + safePass + ";" +
            "u.dispatchEvent(new Event('input',{bubbles:true}));" +
            "p.dispatchEvent(new Event('input',{bubbles:true}));" +
            "setTimeout(function(){var btn=form.querySelector(\"button[type='submit']\");if(btn)btn.click();},300);}" +
            "})();"
        view?.evaluateJavascript(js, null)
    }

    override fun onDestroy() {
        erpWebView.stopLoading()
        erpWebView.destroy()
        super.onDestroy()
    }
}
