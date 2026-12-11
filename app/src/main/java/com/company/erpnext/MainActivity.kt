package com.company.erpnext

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    companion object {
        private const val ALLOWED_HOST = "82.114.181.150"
        private const val ASSISTANT_URL = "https://udify.app/chat/u5xXturajzDCP1F5"
        private const val ASSISTANT_HOST = "udify.app"
    }

    private data class BrowserTab(
        val webView: WebView,
        var title: String,
        val isAssistant: Boolean
    )

    private data class PendingDownload(
        val url: String,
        val userAgent: String?,
        val contentDisposition: String?,
        val mimeType: String?
    )

    private lateinit var store: SecureCredentialsStore
    private lateinit var loginContainer: ScrollView
    private lateinit var webContainer: LinearLayout
    private lateinit var webContentContainer: FrameLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var tabList: LinearLayout
    private lateinit var progressBar: ProgressBar

    private lateinit var urlLayout: TextInputLayout
    private lateinit var urlInput: MaterialAutoCompleteTextView
    private lateinit var usernameInput: TextInputEditText
    private lateinit var passwordInput: TextInputEditText
    private lateinit var saveSwitch: SwitchMaterial

    private lateinit var singleUploadPicker: ActivityResultLauncher<Array<String>>
    private lateinit var multipleUploadPicker: ActivityResultLauncher<Array<String>>
    private lateinit var createDocumentPicker: ActivityResultLauncher<String>
    private var pendingUploadCallback: android.webkit.ValueCallback<Array<Uri>>? = null
    private var pendingDownload: PendingDownload? = null

    private val tabs = mutableListOf<BrowserTab>()
    private var activeTab: BrowserTab? = null
    private var pendingUser: String = ""
    private var pendingPass: String = ""
    private var attemptedAutoLogin = false
    private var loginSucceeded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerDocumentPickers()
        setContentView(R.layout.activity_main)

        store = SecureCredentialsStore(this)

        loginContainer = findViewById(R.id.loginContainer)
        webContainer = findViewById(R.id.webContainer)
        webContentContainer = findViewById(R.id.webContentContainer)
        tabScroll = findViewById(R.id.tabScroll)
        tabList = findViewById(R.id.tabList)
        progressBar = findViewById(R.id.progressBar)
        urlLayout = findViewById(R.id.urlLayout)
        urlInput = findViewById(R.id.etErpUrl)
        usernameInput = findViewById(R.id.etUsername)
        passwordInput = findViewById(R.id.etPassword)
        saveSwitch = findViewById(R.id.saveCredentialsSwitch)

        val btnLogin: Button = findViewById(R.id.btnLogin)
        val tvClearData: TextView = findViewById(R.id.tvClearData)
        val tvBackToLogin: TextView = findViewById(R.id.tvBackToLogin)
        val btnAssistant: ImageButton = findViewById(R.id.btnAssistant)
        val btnAssistantLogin: ImageButton = findViewById(R.id.btnAssistantLogin)

        setupSavedProfiles()
        btnAssistant.setOnClickListener { openAssistant() }
        btnAssistantLogin.setOnClickListener { openAssistant() }

        btnLogin.setOnClickListener {
            val baseUrl = normalizeAllowedUrl(urlInput.text.toString().trim())
            val user = usernameInput.text.toString().trim()
            val pass = passwordInput.text.toString()

            if (baseUrl == null) {
                urlLayout.error = "أدخل عنوانًا صحيحًا على: $ALLOWED_HOST مع المنفذ المطلوب"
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
            val selected = activeTab
            if (selected?.isAssistant == true) {
                closeTab(selected)
                return@setOnClickListener
            }
            clearTabs()
            loginContainer.visibility = View.VISIBLE
            webContainer.visibility = View.GONE
            pendingUser = ""
            pendingPass = ""
            loginSucceeded = false
            setupSavedProfiles()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val selected = activeTab
                when {
                    selected?.isAssistant == true -> closeTab(selected)
                    selected?.webView?.canGoBack() == true -> selected.webView.goBack()
                    selected != null && tabs.size > 1 -> closeTab(selected)
                    selected != null -> {
                        clearTabs()
                        loginContainer.visibility = View.VISIBLE
                        webContainer.visibility = View.GONE
                    }
                    else -> finish()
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

    private fun registerDocumentPickers() {
        singleUploadPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            completeUpload(uri?.let { arrayOf(it) })
        }
        multipleUploadPicker =
            registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                completeUpload(uris.toTypedArray().takeIf { it.isNotEmpty() })
            }
        createDocumentPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            val download = pendingDownload
            pendingDownload = null
            if (uri != null && download != null) downloadToUri(uri, download)
        }
    }

    private fun completeUpload(uris: Array<Uri>?) {
        pendingUploadCallback?.onReceiveValue(uris)
        pendingUploadCallback = null
    }

    private fun openAssistant() {
        loginContainer.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        createTab("المساعد الذكي", isAssistant = true).webView.loadUrl(ASSISTANT_URL)
    }

    private fun setupSavedProfiles() {
        val profiles = store.loadProfiles()
        val labels = profiles.map { it.url }.distinct()
        val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, labels)
        urlInput.setAdapter(adapter)
        urlInput.setOnClickListener {
            if (labels.isNotEmpty()) urlInput.showDropDown()
        }
        urlInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && labels.isNotEmpty()) urlInput.showDropDown()
        }
        urlInput.setOnItemClickListener { _, _, position, _ ->
            val selectedUrl = labels.getOrNull(position) ?: return@setOnItemClickListener
            val profile = profiles.firstOrNull { it.url == selectedUrl } ?: return@setOnItemClickListener
            urlInput.setText(profile.url)
            usernameInput.setText(profile.username)
            passwordInput.setText(profile.password)
            saveSwitch.isChecked = true
        }

        val last = profiles.firstOrNull()
        if (last != null && urlInput.text.isNullOrBlank()) {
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
        if (!uri.host.equals(ALLOWED_HOST, ignoreCase = true) || uri.userInfo != null) return null
        if (uri.port != -1 && uri.port !in 1..65535) return null
        return uri.toString().trimEnd('/').ifBlank { "$scheme://$ALLOWED_HOST" }
    }

    private fun isAllowedHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = try { Uri.parse(url) } catch (_: Exception) { return false }
        val isWebUrl = uri.scheme == "http" || uri.scheme == "https"
        val validPort = uri.port == -1 || uri.port in 1..65535
        return isWebUrl && validPort &&
            (uri.host.equals(ALLOWED_HOST, ignoreCase = true) ||
                (uri.scheme == "https" && uri.host.equals(ASSISTANT_HOST, ignoreCase = true)))
    }

    private fun isErpHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = try { Uri.parse(url) } catch (_: Exception) { return false }
        return uri.host.equals(ALLOWED_HOST, ignoreCase = true)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTab(title: String, isAssistant: Boolean): BrowserTab {
        val webView = WebView(this)
        val tab = BrowserTab(webView, title, isAssistant)
        tabs.add(tab)
        webContentContainer.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        configureWebView(tab)
        selectTab(tab)
        return tab
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(tab: BrowserTab) {
        val webView = tab.webView
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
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
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (activeTab === tab) {
                    progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                    progressBar.progress = newProgress
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    tab.title = title
                    renderTabs()
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: android.webkit.ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null || fileChooserParams == null) return false
                pendingUploadCallback?.onReceiveValue(null)
                pendingUploadCallback = filePathCallback
                val types = fileChooserParams.acceptTypes
                    .filter { it.isNotBlank() }
                    .distinct()
                    .toTypedArray()
                    .ifEmpty { arrayOf("*/*") }
                if (fileChooserParams.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    multipleUploadPicker.launch(types)
                } else {
                    singleUploadPicker.launch(types)
                }
                return true
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                if (!isUserGesture || resultMsg == null) return false
                val newTab = createTab("تبويب جديد", isAssistant = false)
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: run {
                    closeTab(newTab)
                    return false
                }
                transport.webView = newTab.webView
                resultMsg.sendToTarget()
                return true
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                if (request?.isForMainFrame == true && !isAllowedHost(request.url.toString())) {
                    Toast.makeText(this@MainActivity, "تم منع الانتقال إلى موقع غير معتمد", Toast.LENGTH_SHORT).show()
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (!isAllowedHost(url)) {
                    view?.stopLoading()
                    return
                }
                if (activeTab === tab) progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (activeTab === tab) progressBar.visibility = View.GONE
                if (url == null || !isAllowedHost(url)) return

                applyDefaultBrowserFont(view)
                if (!isErpHost(url)) return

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
                        if (saveSwitch.isChecked) {
                            val baseUrl = normalizeAllowedUrl(urlInput.text.toString().trim())
                            if (baseUrl != null) store.saveProfile(baseUrl, pendingUser, pendingPass)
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

        webView.setOnLongClickListener {
            val hit = webView.hitTestResult
            val target = hit.extra
            val isLink = hit.type == WebView.HitTestResult.ANCHOR_TYPE ||
                hit.type == WebView.HitTestResult.IMAGE_ANCHOR_TYPE ||
                hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE
            if (!isLink || target.isNullOrBlank() || !isAllowedHost(target)) {
                return@setOnLongClickListener false
            }
            AlertDialog.Builder(this)
                .setMessage("كيف تريد فتح هذا الرابط؟")
                .setPositiveButton("في تبويب جديد") { _, _ -> openUrlInNewTab(target) }
                .setNegativeButton("في التبويب الحالي") { _, _ -> webView.loadUrl(target) }
                .setNeutralButton("إلغاء", null)
                .show()
            true
        }

        webView.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            if (!isAllowedHost(url)) {
                Toast.makeText(this, "تعذر تنزيل ملف من موقع غير معتمد", Toast.LENGTH_LONG).show()
                return@DownloadListener
            }
            pendingDownload = PendingDownload(url, userAgent, contentDisposition, mimeType)
            val filename = URLUtil.guessFileName(url, contentDisposition, mimeType)
            createDocumentPicker.launch(filename)
        })
    }

    private fun applyDefaultBrowserFont(view: WebView?) {
        val css = "html,body,input,textarea,select,button," +
            "body *:not(i):not(svg):not([class*='icon']):not([class*='Icon'])" +
            "{font-family:Roboto,Arial,sans-serif!important;}"
        val script = "(function(){var s=document.getElementById('gasmed-default-font');" +
            "if(!s){s=document.createElement('style');s.id='gasmed-default-font';" +
            "document.head.appendChild(s);}s.textContent=${JSONObject.quote(css)};})();"
        view?.evaluateJavascript(script, null)
    }

    private fun openUrlInNewTab(url: String) {
        if (!isAllowedHost(url)) {
            Toast.makeText(this, "تم منع الانتقال إلى موقع غير معتمد", Toast.LENGTH_SHORT).show()
            return
        }
        loginContainer.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        createTab("تبويب جديد", isAssistant = false).webView.loadUrl(url)
    }

    private fun selectTab(tab: BrowserTab) {
        activeTab = tab
        tabs.forEach { it.webView.visibility = if (it === tab) View.VISIBLE else View.GONE }
        progressBar.visibility = if (tab.webView.progress < 100) View.VISIBLE else View.GONE
        renderTabs()
    }

    private fun renderTabs() {
        tabList.removeAllViews()
        tabScroll.visibility = if (tabs.size > 1) View.VISIBLE else View.GONE
        tabs.forEach { tab ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(10, 0, 6, 0)
                setBackgroundColor(if (tab === activeTab) 0xFFFFFFFF.toInt() else 0xFFE5EEF1.toInt())
                isClickable = true
                isFocusable = true
                setOnClickListener { selectTab(tab) }
            }
            val label = TextView(this).apply {
                text = tab.title.take(18)
                textSize = 12f
                setTextColor(0xFF185974.toInt())
                maxLines = 1
                setOnClickListener { selectTab(tab) }
            }
            val close = TextView(this).apply {
                text = "×"
                textSize = 18f
                setTextColor(0xFF185974.toInt())
                setPadding(8, 0, 4, 0)
                setOnClickListener { closeTab(tab) }
            }
            item.addView(label)
            item.addView(close)
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                marginEnd = 4
            }
            tabList.addView(item, params)
        }
    }

    private fun closeTab(tab: BrowserTab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        val wasActive = activeTab === tab
        tab.webView.stopLoading()
        webContentContainer.removeView(tab.webView)
        tab.webView.destroy()
        tabs.removeAt(index)
        if (wasActive) {
            val nextTab = tabs.getOrNull(index.coerceAtMost(tabs.lastIndex))
            if (nextTab != null) {
                selectTab(nextTab)
            } else {
                activeTab = null
                progressBar.visibility = View.GONE
                renderTabs()
                webContainer.visibility = View.GONE
                loginContainer.visibility = View.VISIBLE
            }
        } else {
            renderTabs()
        }
    }

    private fun clearTabs() {
        tabs.toList().forEach { tab ->
            tab.webView.stopLoading()
            webContentContainer.removeView(tab.webView)
            tab.webView.destroy()
        }
        tabs.clear()
        activeTab = null
        renderTabs()
    }

    private fun openErpNext(baseUrl: String, username: String, password: String, saveOnSuccess: Boolean) {
        pendingUser = username
        pendingPass = password
        attemptedAutoLogin = false
        loginSucceeded = false
        saveSwitch.isChecked = saveOnSuccess

        clearTabs()
        loginContainer.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        val destination = if (baseUrl.contains("/app")) baseUrl else "$baseUrl/app"
        createTab("نظام إدارة المشاريع", isAssistant = false).webView.loadUrl(destination)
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

    private fun downloadToUri(destination: Uri, download: PendingDownload) {
        Thread {
            try {
                var currentUrl = download.url
                var redirectCount = 0
                while (true) {
                    if (!isAllowedHost(currentUrl)) throw IOException("تم منع إعادة التوجيه إلى موقع غير معتمد")
                    val connection = URL(currentUrl).openConnection() as HttpURLConnection
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 20_000
                    connection.readTimeout = 30_000
                    connection.setRequestProperty("User-Agent", download.userAgent ?: "Android WebView")
                    CookieManager.getInstance().getCookie(currentUrl)?.let {
                        connection.setRequestProperty("Cookie", it)
                    }
                    val status = connection.responseCode
                    if (status in 300..399) {
                        val location = connection.getHeaderField("Location")
                        connection.disconnect()
                        if (location.isNullOrBlank() || ++redirectCount > 5) {
                            throw IOException("تعذر اتباع رابط التنزيل")
                        }
                        currentUrl = URL(URL(currentUrl), location).toString()
                        continue
                    }
                    if (status !in 200..299) {
                        connection.disconnect()
                        throw IOException("فشل التنزيل (HTTP $status)")
                    }
                    val output = contentResolver.openOutputStream(destination)
                        ?: throw IOException("تعذر فتح الملف للحفظ")
                    output.use { stream ->
                        connection.inputStream.use { input -> input.copyTo(stream) }
                    }
                    connection.disconnect()
                    runOnUiThread { Toast.makeText(this, "اكتمل تنزيل الملف", Toast.LENGTH_SHORT).show() }
                    return@Thread
                }
            } catch (error: Exception) {
                runOnUiThread {
                    Toast.makeText(this, error.message ?: "تعذر تنزيل الملف", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    override fun onDestroy() {
        pendingUploadCallback?.onReceiveValue(null)
        pendingUploadCallback = null
        clearTabs()
        super.onDestroy()
    }
}
