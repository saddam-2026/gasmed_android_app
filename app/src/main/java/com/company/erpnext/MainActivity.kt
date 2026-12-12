package com.company.erpnext

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.PopupWindow
import android.print.PrintManager
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    companion object {
        private const val ALLOWED_HOST = "82.114.181.150"
        private const val ASSISTANT_URL = "https://udify.app/chat/u5xXturajzDCP1F5"
        private const val ASSISTANT_HOST = "udify.app"
        private const val DOWNLOAD_PERMISSION_REQUEST = 1001
    }

    private lateinit var store: SecureCredentialsStore
    private lateinit var loginContainer: ScrollView
    private lateinit var webContainer: LinearLayout
    private lateinit var erpWebView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var connectionErrorView: LinearLayout
    private var retryUrl: String? = null

    private lateinit var urlLayout: TextInputLayout
    private lateinit var urlInput: MaterialAutoCompleteTextView
    private lateinit var usernameInput: TextInputEditText
    private lateinit var passwordInput: TextInputEditText
    private lateinit var saveSwitch: SwitchMaterial

    private var pendingUser: String = ""
    private var pendingPass: String = ""
    private var attemptedAutoLogin = false
    private var loginSucceeded = false
    private var assistantMode = false
    private var assistantReturnUrl: String? = null
    private var assistantReturnToLogin = false
    private var pendingAttachmentUrl: String? = null
    private var pendingDownloadUrl: String? = null
    private lateinit var btnDownloadAttachment: ImageButton
    private lateinit var btnPrintAttachment: ImageButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = SecureCredentialsStore(this)

        loginContainer = findViewById(R.id.loginContainer)
        webContainer = findViewById(R.id.webContainer)
        erpWebView = findViewById(R.id.erpWebView)
        progressBar = findViewById(R.id.progressBar)
        connectionErrorView = findViewById(R.id.connectionErrorView)
        urlLayout = findViewById(R.id.urlLayout)
        urlInput = findViewById(R.id.etErpUrl)
        usernameInput = findViewById(R.id.etUsername)
        passwordInput = findViewById(R.id.etPassword)
        saveSwitch = findViewById(R.id.saveCredentialsSwitch)

        val btnLogin: Button = findViewById(R.id.btnLogin)
        val tvClearData: TextView = findViewById(R.id.tvClearData)
        val btnAssistant: ImageButton = findViewById(R.id.btnAssistant)
        val btnAssistantLogin: ImageButton = findViewById(R.id.btnAssistantLogin)
        val btnAppMenu: ImageButton = findViewById(R.id.btnAppMenu)
        val btnRetryConnection: Button = findViewById(R.id.btnRetryConnection)
        btnDownloadAttachment = findViewById(R.id.btnDownloadAttachment)
        btnPrintAttachment = findViewById(R.id.btnPrintAttachment)

        configureOptimizedWebView()
        setupSavedProfiles()

        btnAssistant.setOnClickListener { openAssistant(fromLogin = false) }
        btnAssistantLogin.setOnClickListener { openAssistant(fromLogin = true) }
        btnAppMenu.setOnClickListener { showAppMenu(it) }
        btnRetryConnection.setOnClickListener { retryConnection() }
        btnDownloadAttachment.setOnClickListener { downloadCurrentAttachment() }
        btnPrintAttachment.setOnClickListener { printCurrentDocument() }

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
            clearCookiesAndReturnToLogin()
            Toast.makeText(this, "تم مسح الحسابات والبيانات المحفوظة", Toast.LENGTH_SHORT).show()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (connectionErrorView.visibility == View.VISIBLE && webContainer.visibility == View.VISIBLE) {
                    webContainer.visibility = View.GONE
                    loginContainer.visibility = View.VISIBLE
                } else if (assistantMode) {
                    closeAssistant()
                } else if (webContainer.visibility == View.VISIBLE && erpWebView.canGoBack()) {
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

    private fun showAppMenu(anchor: View) {
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundResource(R.drawable.bg_app_menu)
        }
        lateinit var popup: PopupWindow
        val items = listOf(
            R.string.btn_logout to { logout() },
            R.string.menu_refresh to { refreshCurrentPage() },
            R.string.menu_about_us to { showAboutUs() },
            R.string.menu_about_app to { showAboutApp() }
        )
        items.forEach { (label, action) ->
            val item = TextView(this).apply {
                text = getString(label)
                textSize = 15f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                setPadding(dp(18), dp(14), dp(18), dp(14))
                isClickable = true
                isFocusable = true
                setBackgroundResource(android.R.drawable.list_selector_background)
                setOnClickListener {
                    popup.dismiss()
                    action()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            menu.addView(item)
        }
        popup = PopupWindow(
            menu,
            dp(210),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            animationStyle = android.R.style.Animation_Dialog
        }
        popup.showAsDropDown(anchor, dp(-8), dp(6), android.view.Gravity.END)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun logout() {
        if (assistantMode) closeAssistant()
        clearCookiesAndReturnToLogin()
    }

    private fun clearCookiesAndReturnToLogin() {
        erpWebView.stopLoading()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        connectionErrorView.visibility = View.GONE
        webContainer.visibility = View.GONE
        loginContainer.visibility = View.VISIBLE
        retryUrl = null
        pendingUser = ""
        pendingPass = ""
        loginSucceeded = false
        attemptedAutoLogin = false
        urlInput.setText("")
        usernameInput.setText("")
        passwordInput.setText("")
        saveSwitch.isChecked = false
        setupSavedProfiles()
    }

    private fun refreshCurrentPage() {
        if (assistantMode) {
            erpWebView.reload()
        } else if (webContainer.visibility == View.VISIBLE) {
            erpWebView.reload()
            Toast.makeText(this, getString(R.string.menu_refresh), Toast.LENGTH_SHORT).show()
        }
    }

    private fun retryConnection() {
        val targetUrl = retryUrl?.takeIf { isAllowedHost(it) } ?: erpWebView.url
        if (targetUrl.isNullOrBlank() || !isAllowedHost(targetUrl)) {
            connectionErrorView.visibility = View.GONE
            webContainer.visibility = View.GONE
            loginContainer.visibility = View.VISIBLE
            return
        }
        connectionErrorView.visibility = View.GONE
        erpWebView.visibility = View.VISIBLE
        erpWebView.loadUrl(targetUrl)
    }

    private fun showConnectionError(failedUrl: String?) {
        retryUrl = failedUrl?.takeIf { isAllowedHost(it) } ?: erpWebView.url
        progressBar.visibility = View.GONE
        erpWebView.visibility = View.GONE
        connectionErrorView.visibility = View.VISIBLE
    }

    private fun showAboutUs() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.menu_about_us))
            .setMessage(getString(R.string.company_name))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showAboutApp() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.about_app_title))
            .setMessage(getString(R.string.about_app_message))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun downloadCurrentAttachment() {
        val url = pendingAttachmentUrl ?: erpWebView.url
        if (url.isNullOrBlank() || !isAllowedHost(url)) {
            Toast.makeText(this, R.string.download_invalid_url, Toast.LENGTH_SHORT).show()
            return
        }
        requestAttachmentDownload(url)
    }

    private fun requestAttachmentDownload(url: String) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownloadUrl = url
            requestPermissions(
                arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
                DOWNLOAD_PERMISSION_REQUEST
            )
            return
        }
        enqueueAttachmentDownload(url)
    }

    private fun enqueueAttachmentDownload(url: String) {
        val mimeType = guessAttachmentMimeType(url)
        val fileName = URLUtil.guessFileName(url, null, mimeType)
            .substringAfterLast('/').substringAfterLast('\\')
            .takeIf { it.isNotBlank() && it != "." && it != ".." } ?: "attachment"
        try {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(fileName)
                .setDescription(getString(R.string.download_attachment_title))
                .setMimeType(mimeType)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            request.addRequestHeader("User-Agent", erpWebView.settings.userAgentString)
            CookieManager.getInstance().getCookie(url)?.let {
                request.addRequestHeader("Cookie", it)
            }
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            if (manager.enqueue(request) != -1L) {
                Toast.makeText(this, R.string.download_started, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, R.string.download_failed, Toast.LENGTH_LONG).show()
            }
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_LONG).show()
        } catch (_: IllegalArgumentException) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != DOWNLOAD_PERMISSION_REQUEST) return
        val url = pendingDownloadUrl
        pendingDownloadUrl = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && url != null) {
            enqueueAttachmentDownload(url)
        } else {
            Toast.makeText(this, R.string.download_permission_required, Toast.LENGTH_LONG).show()
        }
    }

    private fun printCurrentDocument() {
        val printManager = getSystemService(Context.PRINT_SERVICE) as PrintManager
        val adapter = erpWebView.createPrintDocumentAdapter("GASMED_document")
        printManager.print(
            "GASMED - " + (erpWebView.title ?: getString(R.string.app_name)),
            adapter,
            android.print.PrintAttributes.Builder().build()
        )
    }

    private fun guessAttachmentMimeType(url: String): String =
        when (Uri.parse(url).path?.substringAfterLast('.', "")?.lowercase()) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "txt" -> "text/plain"
            "csv" -> "text/csv"
            else -> "application/octet-stream"
        }

    private fun isAttachmentUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val path = Uri.parse(url).path?.lowercase().orEmpty()
        return path.contains("/files/") ||
            path.contains("/private/files/") ||
            path.contains("/printview") ||
            path.matches(Regex(".*\\.(pdf|png|jpe?g|gif|webp|docx?|xlsx?|pptx?|txt|csv|zip)$"))
    }

    private fun setAttachmentActionsVisible(url: String?) {
        val visible = isAttachmentUrl(url)
        pendingAttachmentUrl = if (visible) url else null
        val visibility = if (visible) View.VISIBLE else View.GONE
        btnDownloadAttachment.visibility = visibility
        btnPrintAttachment.visibility = visibility
    }

    private fun openAssistant(fromLogin: Boolean) {
        assistantReturnToLogin = fromLogin
        assistantReturnUrl = if (fromLogin) null else erpWebView.url
        assistantMode = true
        connectionErrorView.visibility = View.GONE
        erpWebView.visibility = View.VISIBLE
        loginContainer.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        erpWebView.loadUrl(ASSISTANT_URL)
    }

    private fun closeAssistant() {
        assistantMode = false
        erpWebView.stopLoading()
        val returnUrl = assistantReturnUrl
        assistantReturnUrl = null

        if (assistantReturnToLogin || returnUrl.isNullOrBlank()) {
            webContainer.visibility = View.GONE
            loginContainer.visibility = View.VISIBLE
        } else {
            connectionErrorView.visibility = View.GONE
            erpWebView.visibility = View.VISIBLE
            webContainer.visibility = View.VISIBLE
            erpWebView.loadUrl(returnUrl)
        }
        assistantReturnToLogin = false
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

        erpWebView.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            if (isAllowedHost(url)) {
                pendingAttachmentUrl = url
                setAttachmentActionsVisible(url)
                requestAttachmentDownload(url)
            } else {
                Toast.makeText(this, R.string.download_invalid_url, Toast.LENGTH_SHORT).show()
            }
        })

        erpWebView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                progressBar.progress = newProgress
            }
        }

        erpWebView.webViewClient = object : WebViewClient() {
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
                setAttachmentActionsVisible(url)
                connectionErrorView.visibility = View.GONE
                view?.visibility = View.VISIBLE
                progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                setAttachmentActionsVisible(url)
                if (url == null || !isErpHost(url)) return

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
                    showConnectionError(request.url.toString())
                }
            }
        }
    }

    private fun openErpNext(baseUrl: String, username: String, password: String, saveOnSuccess: Boolean) {
        pendingUser = username
        pendingPass = password
        attemptedAutoLogin = false
        loginSucceeded = false
        assistantMode = false
        retryUrl = if (baseUrl.contains("/app")) baseUrl else "$baseUrl/app"
        saveSwitch.isChecked = saveOnSuccess

        connectionErrorView.visibility = View.GONE
        erpWebView.visibility = View.VISIBLE
        loginContainer.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        erpWebView.loadUrl(retryUrl!!)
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
