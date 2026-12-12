package kr.zbd.android

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/** 연결된 업체의 메신저 화면(WebView) — 음성·영상 통화·대화 모드·음성 입력·파일 첨부·알림 이동을 웹과 똑같이 */
class MessengerActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private lateinit var bridge: AppBridge
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var homeShown = false
    private var clearHistoryPending = false
    private var homePath: String? = null // 첫 화면을 불러온 뒤 실제로 도착한 경로(앱마다 /admin/mail 등으로 넘어간다)

    /** 지금 이미 앱의 첫 화면(목록)이면 다시 불러오지 않고 바로 뒤로 보낸다 */
    private fun atHome(): Boolean {
        val u = try { Uri.parse(web.url ?: return false) } catch (_: Exception) { return false }
        if (!u.query.isNullOrEmpty()) return false
        val p = (u.path ?: "").trimEnd('/')
        return p == (homePath ?: "") || p == "" || p in setOf("/admin/messenger", "/admin/mail", "/admin/office", "/admin/photoshop", "/talk")
    }
    private var micWait: ((Boolean) -> Unit)? = null
    private var permReq: PermissionRequest? = null
    private var appKey = "chat" // 이 화면이 보여 주는 업체 앱(chat·mail·office·photo) — 앱마다 최근 앱 목록에 따로 뜬다
    private lateinit var tabs: android.widget.LinearLayout
    private val appHostNow get() = Site.appHost(this, appKey) ?: Site.host(this)

    private val pickFiles = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { list ->
        fileCb?.onReceiveValue(list.toTypedArray())
        fileCb = null
    }
    private val askPerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        micWait?.invoke(r[Manifest.permission.RECORD_AUDIO] == true || has(Manifest.permission.RECORD_AUDIO))
        micWait = null
        permReq?.let { req ->
            val ok = mutableListOf<String>()
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in req.resources && has(Manifest.permission.RECORD_AUDIO)) ok += PermissionRequest.RESOURCE_AUDIO_CAPTURE
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in req.resources && has(Manifest.permission.CAMERA)) ok += PermissionRequest.RESOURCE_VIDEO_CAPTURE
            if (ok.isEmpty()) req.deny() else req.grant(ok.toTypedArray())
        }
        permReq = null
        tokenChanged() // 알림 권한을 허용한 직후 — 푸시 등록 다시 시도
    }

    private fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        appKey = appOf(intent)
        applyTask()
        val base = Site.appHost(this, appKey)?.let { "https://$it" } ?: run {
            startActivity(Intent(this, ConnectActivity::class.java))
            finish()
            return
        }
        web = WebView(this)
        // 앱의 당겨 새로고침은 쓰지 않는다 — 메신저는 문서 스크롤을 잠가 두고 목록이 안쪽에서 스크롤돼 목록을 가로채 버린다(웹이 자체 당겨 새로고침 제공)
        tabs = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            setBackgroundColor(0xFF173B37.toInt())
            visibility = View.GONE
        }
        val root = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(web, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            addView(tabs, android.widget.LinearLayout.LayoutParams(-1, (52 * resources.displayMetrics.density).toInt()))
        }
        setContentView(root)
        // 안드로이드 15+ 는 화면이 상태 표시줄 밑까지 그려진다 — 웹이 시스템 막대·키보드와 겹치지 않게 안쪽 여백
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        window.decorView.setBackgroundColor(0xFFFFFFFF.toInt())
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, w ->
            val i = w.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout() or
                    androidx.core.view.WindowInsetsCompat.Type.ime()
            )
            v.setPadding(i.left, i.top, i.right, i.bottom)
            androidx.core.view.WindowInsetsCompat.CONSUMED
        }
        bridge = AppBridge(this)

        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.allowFileAccess = false
        s.allowContentAccess = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.textZoom = 100
        s.setSupportMultipleWindows(false)
        s.userAgentString = s.userAgentString + " ZBDMessenger/" + BuildConfig.VERSION_NAME
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, false)
        }
        web.addJavascriptInterface(bridge, "ZbdApp")
        web.setDownloadListener { url, ua, cd, mime, _ ->
            try {
                val rq = DownloadManager.Request(Uri.parse(url))
                    .setMimeType(mime)
                    .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                    .addRequestHeader("User-Agent", ua)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(url, cd, mime))
                getSystemService(Context.DOWNLOAD_SERVICE).let { (it as DownloadManager).enqueue(rq) }
                Toast.makeText(this, "다운로드를 시작합니다", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme == "blob" || u.scheme == "data" || u.scheme == "about") return false
                if (ExtLink.isAppLink(u)) { ExtLink.open(this@MessengerActivity, u); return true } // intent:…·앱주소://… — 그 앱으로
                val other = Site.appOf(this@MessengerActivity, u.host)
                if (other == appKey) return false
                if (other != null) { openApp(this@MessengerActivity, other, u.toString()); return true } // 다른 업체 앱 주소 — 그 앱으로
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {}
                return true
            }

            override fun onPageStarted(v: WebView, url: String, f: Bitmap?) {
                Foreground.url = url
                currentHost()
                v.evaluateJavascript(AppBridge.SPEECH_SHIM, null); v.evaluateJavascript(AppBridge.HIDE_BELL, null)
            }

            override fun onPageFinished(v: WebView, url: String) {
                android.webkit.CookieManager.getInstance().flush()
                if (clearHistoryPending) { clearHistoryPending = false; v.clearHistory(); homePath = try { Uri.parse(url).path?.trimEnd('/') } catch (_: Exception) { null } } else if (v.canGoBack()) homeShown = false
                // 처음 열린 화면이 앱 첫 화면(쿼리 없는 경로)이면 그 경로를 첫 화면으로 기억 — 안 그러면 첫 뒤로가기가 첫 화면을 다시 불러 깜빡이고 두 번 눌러야 닫힌다
                if (homePath == null) { val u = Uri.parse(url); if (u.query.isNullOrEmpty() && u.host?.let { Site.appOf(this@MessengerActivity, it) } == appKey) homePath = (u.path ?: "").trimEnd('/') }
                currentHost()
                v.evaluateJavascript(AppBridge.SPEECH_SHIM, null); v.evaluateJavascript(AppBridge.HIDE_BELL, null)
            }

            override fun doUpdateVisitedHistory(v: WebView, url: String, reload: Boolean) {
                Foreground.url = url
                currentHost()
            }

            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (r.isForMainFrame) showOffline()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                val t = p.acceptTypes?.firstOrNull { it.isNotBlank() } ?: "*/*"
                pickFiles.launch(t)
                return true
            }

            // 음성·영상 통화(WebRTC) — 앱의 마이크·카메라 권한을 받은 뒤 웹에 허용
            override fun onPermissionRequest(req: PermissionRequest) {
                if (!Site.isAppHost(this@MessengerActivity, Uri.parse(req.origin.toString()).host)) { req.deny(); return }
                val need = mutableListOf<String>()
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in req.resources && !has(Manifest.permission.RECORD_AUDIO)) need += Manifest.permission.RECORD_AUDIO
                if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in req.resources && !has(Manifest.permission.CAMERA)) need += Manifest.permission.CAMERA
                if (need.isEmpty()) {
                    req.grant(req.resources.filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }.toTypedArray())
                } else {
                    permReq = req
                    askPerms.launch(need.toTypedArray())
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack()
                else if (!homeShown && !atHome()) { // 마지막으로 닫히기 전에는 목록(앱 첫 화면)을 한 번 보여 준다
                    homeShown = true; clearHistoryPending = true; web.loadUrl(base)
                } else {
                    // 그냥 moveTaskToBack 만 하면 시스템이 바로 아래 작업(마지막에 쓴 다른 앱 — 친구 채팅 등)을 앞에 올려 그 앱이 닫히는 것처럼 보인다 → 홈 화면으로
                    try { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
                    moveTaskToBack(true)
                }
            }
        })
        web.loadUrl(intentUrl(intent) ?: base)
        askNotify()
        SettingsFab.sync(this)
        tabs.visibility = View.GONE // 하단 앱 선택 막대는 쓰지 않는다(길게 눌러 바로가기로 선택)
        Shortcuts.refresh(this)
    }

    private fun appOf(i: Intent?): String {
        val d = i?.data
        if (d?.scheme == "zbdapp" && d.host in Site.apps.keys) return d.host!!
        return Site.appOf(this, i?.getStringExtra("url")?.let { Uri.parse(it).host }) ?: "chat"
    }

    /** 최근 앱 목록에 이 앱의 이름·아이콘으로 보이게(앱마다 따로 뜨는 화면이라) */
    private fun applyTask() {
        try {
            val bmp = Shortcuts.icons[appKey]?.let { android.graphics.BitmapFactory.decodeResource(resources, it) } ?: return
            val label = Shortcuts.labels[appKey]?.second ?: "즈비드"
            if (android.os.Build.VERSION.SDK_INT >= 28) setTaskDescription(android.app.ActivityManager.TaskDescription(label, bmp, 0xFF173B37.toInt()))
            else @Suppress("DEPRECATION") setTaskDescription(android.app.ActivityManager.TaskDescription(label, bmp))
        } catch (_: Exception) {}
    }

    private fun intentUrl(i: Intent?): String? {
        val u = i?.getStringExtra("url") ?: return null
        return if (Site.appOf(this, Uri.parse(u).host) == appKey) u else null
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        // 다른 앱(예: 알림은 메신저인데 마지막에 메일이 떠 있던 화면)이 받았으면 이 화면을 그 앱으로 바꿔 그 주소를 연다
        val k = appOf(i)
        if (k != appKey) {
            val home = Site.appHost(this, k)?.let { "https://$it" } ?: return
            appKey = k
            applyTask()
            web.loadUrl(i.getStringExtra("url")?.takeIf { Site.appOf(this, Uri.parse(it).host) == k } ?: home)
            return
        }
        intentUrl(i)?.let { web.loadUrl(it) }
    }

    /** 아래 앱 전환 막대 — 이 업체가 쓰는 앱만(처음엔 메신저·즈비드, 확인되면 메일·오피스·포토샵) */
    private fun buildTabs() {
        val known = Site.savedApps(this)
        renderTabs(known ?: setOf("chat"))
        if (known != null) return
        Thread {
            val ok = Site.apps.keys.filter { it == "chat" || Site.appHost(this, it)?.let { h -> Site.verifyApp(h, it) } == true }.toSet()
            Site.saveApps(this, ok)
            runOnUiThread { renderTabs(ok) }
        }.start()
    }

    private fun renderTabs(ok: Set<String>) {
        tabs.removeAllViews()
        val list = Site.apps.entries.filter { it.key in ok }.map { it.key to it.value.third } + ("zbd" to "즈비드")
        if (list.size <= 2 && ok.size <= 1) { tabs.visibility = View.GONE; return } // 메신저뿐이면 막대 없이
        tabs.visibility = View.VISIBLE
        for ((k, label) in list) {
            tabs.addView(android.widget.TextView(this).apply {
                text = label
                textSize = 13f
                gravity = android.view.Gravity.CENTER
                setTextColor(if (k == appKey) 0xFFFFFFFF.toInt() else 0xFF8DB5B0.toInt())
                if (k == appKey) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setOnClickListener {
                    if (k == appKey) return@setOnClickListener
                    if (k == "zbd") startActivity(Intent(this@MessengerActivity, MainActivity::class.java).putExtra("stay", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    else openApp(this@MessengerActivity, k, null)
                }
            }, android.widget.LinearLayout.LayoutParams(0, -1, 1f))
        }
    }

    override fun onResume() {
        super.onResume()
        current = this
        SettingsFab.sync(this)
        if (::web.isInitialized) tokenChanged()
        Foreground.visible = true
        web.onResume()
        // 푸시 토큰이 바뀌었을 수 있다 — 웹이 다시 등록하도록
        tokenChanged()
    }

    override fun onPause() {
        android.webkit.CookieManager.getInstance().flush()
        Foreground.visible = false
        super.onPause()
    }

    override fun onDestroy() {
        if (current === this) current = null
        if (::bridge.isInitialized) bridge.end()
        super.onDestroy()
    }

    // JS 브리지는 별도 스레드에서 불리는데 web.url 은 메인 스레드에서만 읽힌다 → 주소는 메인에서 미리 적어 둔다
    @Volatile private var hostCache: String? = null
    fun currentHost(): String? {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            hostCache = try { Uri.parse(web.url).host } catch (_: Exception) { hostCache }
        }
        return hostCache
    }
    fun js(code: String) = runOnUiThread { web.evaluateJavascript(code, null) }
    fun tokenChanged() = js("window.dispatchEvent(new Event('zbd:app-push-token'))")
    fun reloadPage() { web.loadUrl(Site.appHost(this, appKey)?.let { "https://$it" } ?: return) }

    fun changeSite() {
        Site.clear(this)
        startActivity(Intent(this, ConnectActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    fun notifyGranted() = Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS)
    fun askNotify() {
        if (!notifyGranted()) askPerms.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
    }

    fun ensureMic(cb: (Boolean) -> Unit) {
        if (has(Manifest.permission.RECORD_AUDIO)) cb(true)
        else { micWait = cb; askPerms.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) }
    }

    private fun showOffline() {
        val host = appHostNow ?: ""
        web.loadDataWithBaseURL(
            "https://$host/",
            """<html><meta name=viewport content="width=device-width,initial-scale=1"><body style="font-family:sans-serif;background:#173B37;color:#fff;text-align:center;padding:48px 24px">
<h3>연결할 수 없어요</h3><p style="color:#B7D3CF">$host</p>
<button style="font-size:16px;padding:10px 24px" onclick="ZbdApp.reload()">다시 시도</button>
<p><a style="color:#B7D3CF" href="#" onclick="ZbdApp.changeSite();return false">업체 변경</a></p></body></html>""",
            "text/html", "utf-8", null
        )
    }

    companion object {
        @Volatile var current: MessengerActivity? = null

        /** 업체 앱 열기 — 앱마다 따로 된 작업(최근 앱 목록에 카드가 따로 뜬다). url 은 그 앱 주소일 때만 쓴다 */
        fun openApp(c: Context, app: String, url: String?) {
            val i = Intent(c, MessengerActivity::class.java).setData(Uri.parse("zbdapp://$app")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (url != null) i.putExtra("url", url)
            c.startActivity(i)
        }
    }
}
