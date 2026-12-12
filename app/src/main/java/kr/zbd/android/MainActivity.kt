package kr.zbd.android

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.github.chrisbanes.photoview.PhotoView
import kr.zbd.android.databinding.ActivityMainBinding
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    // ViewBinding 객체. 레이아웃의 뷰에 접근할 때 사용
    private lateinit var binding: ActivityMainBinding
    // 웹페이지를 표시하는 WebView
    lateinit var webView: WebView
    private var homeShown = false
    private var clearHistoryPending = false
    private var homeRecordPending = false
    private var homePath: String? = null
    // 당겨서 새로고침(Pull to Refresh) 기능을 위한 레이아웃
    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    // 파일 업로드 콜백 (웹에서 파일 업로드 시 사용)
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    // 카메라로 촬영한 사진의 임시 경로
    private var cameraPhotoPath: String? = null

    // 이미지 뷰어 관련 변수들 (이미지 전체보기 등)
    private var imageViewerContainer: ConstraintLayout? = null
    private var photoView: PhotoView? = null
    private var isImageViewerActive = false

    // 스플래시 화면 관련 변수들 (앱 실행 시 로딩 화면)
    private var splashScreen: androidx.core.splashscreen.SplashScreen? = null
    private var isWebViewReady = false

    // 오프라인 처리 관련 변수들 (네트워크 연결 상태 관리)
    private var isOffline = false
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var networkCallback: ConnectivityManager.NetworkCallback

    companion object {
        private const val CAMERA_PERMISSION_REQUEST_CODE = 100
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        // 스플래시 화면 설치 및 WebView 준비 전까지 유지
        splashScreen = installSplashScreen()
        splashScreen?.setKeepOnScreenCondition { !isWebViewReady && !isOffline }

        super.onCreate(savedInstanceState)
        Shortcuts.refresh(this)
        // 설정에서 즈비드 말고 다른 앱을 기본으로 골랐으면 런처 아이콘을 눌렀을 때 그 앱으로
        val def = Site.defaultApp(this)
        if (def != "zbd" && Site.appHost(this, def) != null && (Site.savedApps(this)?.contains(def) ?: true) && intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER) && !intent.getBooleanExtra("stay", false)) {
            isWebViewReady = true
            MessengerActivity.openApp(this, def, null)
            finish()
            return
        }

        // Android 15 이상에서 엣지-투-엣지 레이아웃 적용
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            try {
                enableEdgeToEdge()
            } catch (e: Exception) {
                // 실패 시 기존 방식으로 대체
                Log.w("MainActivity", "enableEdgeToEdge failed, using fallback", e)
                WindowCompat.setDecorFitsSystemWindows(window, false)
            }
        } else {
            // Android 15 미만에서는 기존 방식 사용
            WindowCompat.setDecorFitsSystemWindows(window, false)
        }

        // ViewBinding 초기화 및 레이아웃 설정
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 상태바 아이콘 색상 설정 (밝은 색)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false

        // Android 15+ 네비게이션 바 아이콘 색상 설정
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = false
        }

        // 시스템 바, 키보드, 디스플레이 컷아웃 등 인셋 적용
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainLayout) { view, windowInsets ->
            val systemBarsInsets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val imeInsets = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            val displayCutoutInsets = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val mandatorySystemGesturesInsets = windowInsets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())

            Log.d("MainActivity", "WindowInsets - systemBars: $systemBarsInsets, ime: $imeInsets, cutout: $displayCutoutInsets")

            // 상태바 높이만큼 배경 뷰 높이 조정
            val statusBarHeight = maxOf(systemBarsInsets.top, displayCutoutInsets.top)
            val params = binding.statusBarBackground.layoutParams
            params.height = statusBarHeight
            binding.statusBarBackground.layoutParams = params

            // 키보드 높이 및 표시 여부 계산
            val keyboardHeight = imeInsets.bottom
            val isKeyboardVisible = keyboardHeight > 0

            // 좌우/하단 패딩 계산 (디스플레이 컷아웃, 시스템 제스처, 시스템 바 고려)
            val leftPadding = maxOf(
                systemBarsInsets.left,
                displayCutoutInsets.left,
                mandatorySystemGesturesInsets.left
            )
            val rightPadding = maxOf(
                systemBarsInsets.right,
                displayCutoutInsets.right,
                mandatorySystemGesturesInsets.right
            )
            val bottomPadding = if (isKeyboardVisible) {
                keyboardHeight
            } else {
                maxOf(systemBarsInsets.bottom, mandatorySystemGesturesInsets.bottom)
            }

            binding.swipeRefreshLayout.setPadding(leftPadding, 0, rightPadding, bottomPadding)

            // 웹뷰에 인셋 및 키보드 상태를 JS로 전달
            val insetsInfo = """
                {
                    "systemBars": {"left": ${systemBarsInsets.left}, "top": ${systemBarsInsets.top}, "right": ${systemBarsInsets.right}, "bottom": ${systemBarsInsets.bottom}},
                    "displayCutout": {"left": ${displayCutoutInsets.left}, "top": ${displayCutoutInsets.top}, "right": ${displayCutoutInsets.right}, "bottom": ${displayCutoutInsets.bottom}},
                    "keyboard": {"visible": $isKeyboardVisible, "height": $keyboardHeight},
                    "safePadding": {"left": $leftPadding, "top": $statusBarHeight, "right": $rightPadding, "bottom": $bottomPadding}
                }
            """.trimIndent()

            webView.evaluateJavascript(
                "window.dispatchEvent(new CustomEvent('windowInsetsChanged', { detail: $insetsInfo }));",
                null
            )

            WindowInsetsCompat.CONSUMED
        }

        // WebView, SwipeRefreshLayout 뷰 객체 할당
        webView = binding.webView
        swipeRefreshLayout = binding.swipeRefreshLayout
        
        // WebView 기본 설정 이전에 User Agent 먼저 설정
        val originalUserAgent = android.webkit.WebSettings.getDefaultUserAgent(this)
        val customUserAgent = "$originalUserAgent ZBD"
        
        Log.d("MainActivity", "=== User Agent 설정 시작 ===")
        Log.d("MainActivity", "Original UserAgent: $originalUserAgent")
        Log.d("MainActivity", "Custom UserAgent: $customUserAgent")
        
        // Pull to Refresh 설정
        swipeRefreshLayout.setOnRefreshListener {
            if (isNetworkAvailable()) {
                webView.reload()
            } else {
                Toast.makeText(this, "인터넷 연결을 확인해주세요.", Toast.LENGTH_SHORT).show()
                swipeRefreshLayout.isRefreshing = false
            }
        }
        
        // WebView가 최상단에 있을 때만 Pull to Refresh 활성화
        webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            swipeRefreshLayout.isEnabled = scrollY == 0
        }

        // Enable JavaScript and other settings
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.databaseEnabled = true
        webView.settings.javaScriptCanOpenWindowsAutomatically = true
        webView.settings.allowFileAccess = true
        webView.settings.allowContentAccess = true
        webView.settings.allowFileAccessFromFileURLs = true
        webView.settings.allowUniversalAccessFromFileURLs = true
        
        // UserAgent 설정 - javascript navigator.userAgent 호출시 ZBD 붙는것 확인됨
        webView.settings.userAgentString = customUserAgent

        // 시스템 글꼴 크기(접근성 글꼴 배율)를 WebView 글자에 적용하지 않는다.
        // 기본값은 fontScale 을 따라가서(예: 130%) 웹 레이아웃이 깨졌음 — 브라우저·PC 와 같은 크기로 고정.
        webView.settings.textZoom = 100

        
        // WebView 줌 기능 완전 비활성화
        webView.settings.builtInZoomControls = false
        webView.settings.displayZoomControls = false
        webView.settings.setSupportZoom(false)
        webView.settings.loadWithOverviewMode = true
        webView.settings.useWideViewPort = true
        
        // 캐시 설정
        webView.settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
        
        // 하드웨어 가속 활성화
        webView.setLayerType(WebView.LAYER_TYPE_HARDWARE, null)
        
        // 다운로드 리스너 추가
        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
            Log.d("DownloadListener", "onDownloadStart triggered for URL: $url")
            if (url.startsWith("blob:")) {
                Log.d("DownloadListener", "Blob URL detected and ignored.")
                return@setDownloadListener
            }
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mimetype)

            val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            request.allowScanningByMediaScanner()
            request.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE)
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)

            val downloadManager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            downloadManager.enqueue(request)

            Toast.makeText(this, "다운로드를 시작합니다: $fileName", Toast.LENGTH_SHORT).show()
        }

        // Set WebChromeClient for file upload
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                Log.d("MainActivity", "onShowFileChooser called")
                
                if (fileUploadCallback != null) {
                    fileUploadCallback!!.onReceiveValue(null)
                    fileUploadCallback = null
                }

                fileUploadCallback = filePathCallback
                Log.d("MainActivity", "fileUploadCallback set")

                val acceptTypes = fileChooserParams?.acceptTypes
                Log.d("MainActivity", "Accept types: ${acceptTypes?.joinToString(", ")}")
                
                val showCameraOption = true

                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    Log.d("MainActivity", "Requesting camera permission")
                    ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.CAMERA), CAMERA_PERMISSION_REQUEST_CODE)
                    return true
                }

                // 사진/동영상은 시스템 선택기(ACTION_GET_CONTENT)로 받는다 — 저장소·미디어 권한 불필요(Play 정책)
                Log.d("MainActivity", "All permissions granted, starting file chooser")
                startFileChooser(showCameraOption)
                return true
            }
        }

        // Set a custom WebViewClient to handle URL loading and errors
        webView.webViewClient = object : WebViewClient() {

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                val url = request?.url?.toString() ?: ""
                // Don't show offline UI for OAuth callbacks, let the web page handle it.
                if (url.contains("/service/auth/")) {
                    return
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && request?.isForMainFrame == true) {
                    val errorCode = error?.errorCode ?: 0
                    if (errorCode == ERROR_HOST_LOOKUP || errorCode == ERROR_CONNECT || errorCode == ERROR_TIMEOUT || errorCode == ERROR_IO || errorCode == ERROR_UNKNOWN) {
                        showOfflineUI()
                        view?.loadData("<html></html>", "text/html", "UTF-8")
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                super.onReceivedError(view, errorCode, description, failingUrl)
                val url = failingUrl ?: ""
                // Don't show offline UI for OAuth callbacks, let the web page handle it.
                if (url.contains("/service/auth/")) {
                    return
                }

                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                    if (errorCode == ERROR_HOST_LOOKUP || errorCode == ERROR_CONNECT || errorCode == ERROR_TIMEOUT || errorCode == ERROR_IO || errorCode == ERROR_UNKNOWN) {
                        showOfflineUI()
                        view?.loadData("<html></html>", "text/html", "UTF-8")
                    }
                }
            }
            
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false

                if (isGoogleAuthUrl(url) || isKakaoAuthUrl(url) || isNaverAuthUrl(url)) {
                    openWithCustomTabs(url)
                    return true
                }

                if (isImageUrl(url)) {
                    showImageViewer(url)
                    return true
                }

                if (Uri.parse(url).host == "zbd.kr") {
                    return false // Let the WebView handle it
                }

                if (ExtLink.isAppLink(Uri.parse(url))) { ExtLink.open(this@MainActivity, Uri.parse(url)); return true }
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
                return true
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                if (url == null) return false

                if (isGoogleAuthUrl(url) || isKakaoAuthUrl(url) || isNaverAuthUrl(url)) {
                    openWithCustomTabs(url)
                    return true
                }

                if (isImageUrl(url)) {
                    showImageViewer(url)
                    return true
                }

                if (Uri.parse(url).host == "zbd.kr") {
                    return false // Let the WebView handle it
                }

                if (ExtLink.isAppLink(Uri.parse(url))) { ExtLink.open(this@MainActivity, Uri.parse(url)); return true }
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
                return true
            }
            
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                swipeRefreshLayout.isRefreshing = true
                isWebViewReady = false
                showOnlineUI() // Hide offline screen when a new page starts loading
            }
            
            // /life → /life/today 처럼 사이트가 스스로 주소를 바꿔 끼우면(replaceState, 로그인 여부 확인 뒤 이동) onPageFinished 는 오지 않고 이 함수만 온다
            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (homeRecordPending) {
                    if (view?.canGoBack() == true) homeRecordPending = false
                    else homePath = try { android.net.Uri.parse(url ?: "").path?.trimEnd('/') } catch (_: Exception) { null }
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.evaluateJavascript(AppBridge.HIDE_BELL, null)
                // 처음 열린 기본 화면을 홈으로 기억(주소는 위 doUpdateVisitedHistory 가 따라간다) — 로딩이 끝나고 3초 뒤 기억을 멈춘다
                if (homeRecordPending) view?.postDelayed({ homeRecordPending = false }, 3000)
                if (clearHistoryPending) { clearHistoryPending = false; view?.clearHistory() }
                else if (view?.canGoBack() == true) homeShown = false
                android.webkit.CookieManager.getInstance().flush()
                swipeRefreshLayout.isRefreshing = false
                
                // 웹뷰 로딩 완료 후 렌더링 완료까지 500ms 딜레이
                view?.postDelayed({
                    isWebViewReady = true
                }, 500)
                
                // JavaScript를 통해 Pull to Refresh 상태 감지 개선
                view?.evaluateJavascript("""
                    (function() {
                        // 페이지 스크롤 위치 감지
                        let isAtTop = true;
                        let hasModalOpen = false;
                        
                        function updatePullToRefreshState() {
                            const currentIsAtTop = window.pageYOffset === 0 || document.documentElement.scrollTop === 0;
                            
                            // 모달이 열려있는지 확인
                            const modals = document.querySelectorAll('[role="dialog"], .modal, .overlay, .popup, [class*="modal"], [class*="dialog"], [class*="overlay"], [class*="popup"]');
                            const hasVisibleModal = Array.from(modals).some(modal => {
                                const style = window.getComputedStyle(modal);
                                return style.display !== 'none' && style.visibility !== 'hidden' && style.opacity !== '0';
                            });
                            
                            // 고정된 위치의 요소들(모달 등)이 있는지 확인
                            const fixedElements = document.querySelectorAll('[style*="position: fixed"], [style*="position:fixed"]');
                            const hasFixedElements = Array.from(fixedElements).some(el => {
                                const style = window.getComputedStyle(el);
                                return style.position === 'fixed' && style.display !== 'none' && style.zIndex > 1000;
                            });
                            
                            hasModalOpen = hasVisibleModal || hasFixedElements;
                            
                            // 모달이 열려있거나 페이지 최상단이 아니면 Pull to Refresh 비활성화
                            const shouldEnablePullToRefresh = currentIsAtTop && !hasModalOpen;
                            
                            if (shouldEnablePullToRefresh !== isAtTop || hasModalOpen) {
                                isAtTop = shouldEnablePullToRefresh;
                                // 안드로이드에 스크롤 상태 전달
                                if (window.Android && window.Android.setCanPullToRefresh) {
                                    window.Android.setCanPullToRefresh(isAtTop);
                                }
                            }
                        }
                        
                        // 스크롤 이벤트 리스너
                        let scrollTimeout;
                        window.addEventListener('scroll', function() {
                            clearTimeout(scrollTimeout);
                            scrollTimeout = setTimeout(updatePullToRefreshState, 16); // 60fps
                        }, { passive: true });
                        
                        // DOM 변경 감지 (모달 열기/닫기)
                        const observer = new MutationObserver(function(mutations) {
                            let shouldUpdate = false;
                            mutations.forEach(function(mutation) {
                                if (mutation.type === 'childList' || mutation.type === 'attributes') {
                                    shouldUpdate = true;
                                }
                            });
                            if (shouldUpdate) {
                                clearTimeout(scrollTimeout);
                                scrollTimeout = setTimeout(updatePullToRefreshState, 50);
                            }
                        });
                        
                        // DOM 변경 감지 시작
                        observer.observe(document.body, {
                            childList: true,
                            subtree: true,
                            attributes: true,
                            attributeFilter: ['style', 'class']
                        });
                        
                        // 터치 이벤트 감지 (모달 내 스크롤)
                        let touchStartY = 0;
                        document.addEventListener('touchstart', function(e) {
                            touchStartY = e.touches[0].clientY;
                        }, { passive: true });
                        
                        document.addEventListener('touchmove', function(e) {
                            // 터치 이벤트가 모달 내에서 발생하는지 확인
                            const target = e.target;
                            let isInModal = false;
                            let currentElement = target;
                            
                            while (currentElement && currentElement !== document.body) {
                                const style = window.getComputedStyle(currentElement);
                                if (style.position === 'fixed' || 
                                    currentElement.getAttribute('role') === 'dialog' ||
                                    currentElement.className.includes('modal') ||
                                    currentElement.className.includes('dialog') ||
                                    currentElement.className.includes('overlay') ||
                                    currentElement.className.includes('popup')) {
                                    isInModal = true;
                                    break;
                                }
                                currentElement = currentElement.parentElement;
                            }
                            
                            if (isInModal) {
                                // 모달 내에서 스크롤 중일 때 Pull to Refresh 비활성화
                                if (window.Android && window.Android.setCanPullToRefresh) {
                                    window.Android.setCanPullToRefresh(false);
                                }
                            }
                        }, { passive: true });
                        
                        document.addEventListener('touchend', function() {
                            // 터치 종료 후 상태 재확인
                            setTimeout(updatePullToRefreshState, 100);
                        }, { passive: true });
                        
                        // 초기 상태 설정
                        updatePullToRefreshState();
                        
                        // 페이지 로드 완료 후 한 번 더 확인
                        setTimeout(updatePullToRefreshState, 100);
                    })();
                """, null)
                // 웹 표준 API 확장 - 웹페이지 캡처 기능
                view?.evaluateJavascript("""
                    // 웹 표준 API처럼 동작하도록 확장
                    if (!window.webkitRequestFileSystem && !window.showSaveFilePicker) {
                        // Android WebView에서 파일 저장 API 에뮬레이션
                        window.saveWebPageAsImage = function() {
                            if (window.Android && window.Android.captureWebPage) {
                                window.Android.captureWebPage();
                                return Promise.resolve();
                            }
                            return Promise.reject(new Error('WebView capture not supported'));
                        };
                        
                        // HTML Canvas toBlob API 확장
                        if (!HTMLCanvasElement.prototype.toBlobNative) {
                            HTMLCanvasElement.prototype.toBlobNative = HTMLCanvasElement.prototype.toBlob;
                            HTMLCanvasElement.prototype.toBlob = function(callback, type, quality) {
                                // 일반적인 Canvas는 기본 동작
                                if (this.width < window.innerWidth || this.height < window.innerHeight) {
                                    return this.toBlobNative(callback, type, quality);
                                }
                                
                                // 전체 페이지 캡처 시도
                                try {
                                    if (window.Android && window.Android.captureWebPage) {
                                        window.Android.captureWebPage();
                                        if (callback) callback(null); // 안드로이드에서 처리됨을 알림
                                        return;
                                    }
                                } catch (e) {
                                    console.log('Android capture fallback');
                                }
                                
                                // 폴백: 기본 Canvas toBlob
                                return this.toBlobNative(callback, type, quality);
                            };
                        }
                    }
                """, null)
            }
        }

        SettingsFab.sync(this)
        // Handle the intent that started the activity (for deep links)
        handleIntent(intent)
        checkInviteReferrer()

        // Load the initial URL if not from a deep link
        if (intent?.data == null) {
            homeRecordPending = true
            webView.loadUrl("https://zbd.kr/life")
        }
        
        // JavaScript 인터페이스 추가
        webView.addJavascriptInterface(WebAppInterface(), "Android")
        // 앱 푸시(FCM) — 웹 화면의 알림 등록이 웹 푸시 대신 앱 푸시 토큰을 쓰게
        webView.addJavascriptInterface(UserAppBridge(this), "ZbdApp")

        // Predictive Back Gesture 지원을 위한 콜백 설정
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    isImageViewerActive -> {
                        hideImageViewer()
                    }
                    webView.canGoBack() -> {
                        if (isNetworkAvailable()) {
                            webView.goBack()
                        } else {
                            // 오프라인 상태에서는 웹 기록 뒤로가기 대신 오프라인 UI 표시
                            showOfflineUI()
                        }
                    }
                    else -> {
                        // 마지막으로 닫히기 전에는 홈(라이프) 화면을 한 번 보여 준다
                        val curPath = try { android.net.Uri.parse(webView.url ?: "").path?.trimEnd('/') ?: "" } catch (_: Exception) { "" }
                        if (!homeShown && curPath != "/life" && curPath != "" && curPath != homePath) {
                            homeShown = true
                            clearHistoryPending = true
                            webView.loadUrl("https://zbd.kr/life")
                        } else {
                            showExitConfirmDialog()
                        }
                    }
                }
            }
        })
        
        // WebView 디버깅 활성화 (항상)
        WebView.setWebContentsDebuggingEnabled(true)

        // Setup connectivity monitor
        setupConnectivityMonitor()
    }

    override fun onPause() {
        super.onPause()
        android.webkit.CookieManager.getInstance().flush() // 로그인 쿠키를 디스크에 — 앱이 갑자기 종료돼도 유지
    }

    override fun onStop() {
        super.onStop()
        android.webkit.CookieManager.getInstance().flush()
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) SettingsFab.sync(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        // Unregister the network callback to prevent memory leaks
        if (::connectivityManager.isInitialized && ::networkCallback.isInitialized) {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        }
    }

    private fun setupConnectivityMonitor() {
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                if (isOffline) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            Log.d("MainActivity", "Network available, reloading WebView.")
                            showOnlineUI()
                            webView.reload()
                        }
                    }
                }
            }
        }

        val networkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        connectivityManager.registerNetworkCallback(networkRequest, networkCallback)
    }

    private fun isNetworkAvailable(): Boolean {
        if (!::connectivityManager.isInitialized) return false
        val capabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
        return capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private fun showOfflineUI() {
        if (!isOffline) {
            isOffline = true
            binding.swipeRefreshLayout.visibility = View.GONE
            binding.offlineUiContainer.visibility = View.VISIBLE
            Log.d("MainActivity", "Showing offline UI.")
        }
    }

    private fun showOnlineUI() {
        if (isOffline) {
            isOffline = false
            binding.swipeRefreshLayout.visibility = View.VISIBLE
            binding.offlineUiContainer.visibility = View.GONE
            Log.d("MainActivity", "Showing online UI.")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Handle deep links when the activity is already running
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val appLinkData: Uri? = intent?.data
        Log.d("MainActivity", "handleIntent called with data: $appLinkData")
        
        if (appLinkData != null) {
            Log.d("MainActivity", "Processing deep link: $appLinkData")
            var url = appLinkData.toString().replace("kr.zbd.android://", "https://")
            
            if (url.contains("/service/auth/")) {
                url += if (url.contains("?")) "&app=1" else "?app=1"
                Log.d("MainActivity", "Added app=1 parameter to OAuth callback URL")
            }
            
            webView.loadUrl(url)
        } else {
            Log.d("MainActivity", "No deep link data found")
        }
    }
    
    // ... (The rest of the file is the same as before)
    // 구글 인증 URL 확인
    private fun isGoogleAuthUrl(url: String): Boolean {
        return url.contains("accounts.google.com") ||
               url.contains("oauth2/auth") ||
               (url.contains("google") && (url.contains("signin") || url.contains("oauth")))
    }
    
    // 카카오 인증 URL 확인
    private fun isKakaoAuthUrl(url: String): Boolean {
        return url.contains("kauth.kakao.com/oauth/authorize")
    }

    // 네이버 인증 URL 확인
    private fun isNaverAuthUrl(url: String): Boolean {
        return url.contains("nid.naver.com/oauth2.0/authorize") ||
               url.contains("nid.naver.com") && url.contains("oauth")
    }

    // Custom Tabs로 URL 열기
    private fun openWithCustomTabs(url: String) {
        try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setUrlBarHidingEnabled(true)
                .build()
            
            customTabsIntent.launchUrl(this, Uri.parse(url))
        } catch (e: Exception) {
            Log.e("MainActivity", "Failed to open Custom Tab", e)
            // 폴백: 기본 브라우저로 열기
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        }
    }

    private fun startFileChooser(showCameraOption: Boolean) {
        Log.d("MainActivity", "startFileChooser called with camera option: $showCameraOption")
        
        if (showCameraOption) {
            // 커스텀 다이얼로그로 파일 선택 옵션 표시
            showFileChooserDialog()
        } else {
            // 카메라 옵션 없이 파일 선택만
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            fileChooserLauncher.launch(intent)
        }
    }
    
    private fun showFileChooserDialog() {
        val options = arrayOf("파일 선택", "사진 촬영", "동영상 촬영")
        val icons = arrayOf(
            android.R.drawable.ic_menu_gallery,
            android.R.drawable.ic_menu_camera,
            android.R.drawable.ic_media_play  // 동영상 재생 아이콘
        )
        
        // 커스텀 어댑터를 사용하여 아이콘과 텍스트를 함께 표시
        val adapter = object : android.widget.BaseAdapter() {
            override fun getCount() = options.size
            override fun getItem(position: Int) = options[position]
            override fun getItemId(position: Int) = position.toLong()
            
            override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup?): android.view.View {
                val view = convertView ?: layoutInflater.inflate(android.R.layout.simple_list_item_1, parent, false)
                val textView = view.findViewById<android.widget.TextView>(android.R.id.text1)
                textView.text = options[position]
                textView.setCompoundDrawablesWithIntrinsicBounds(icons[position], 0, 0, 0)
                textView.compoundDrawablePadding = 32
                return view
            }
        }
        
        AlertDialog.Builder(this)
            .setTitle("파일 선택")
            .setAdapter(adapter) { _, which ->
                when (which) {
                    0 -> {
                        // 파일 선택
                        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                        fileChooserLauncher.launch(intent)
                    }
                    1 -> {
                        // 사진 촬영
                        val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                        val photoFile = createImageFile()
                        if (photoFile != null) {
                            cameraPhotoPath = photoFile.absolutePath
                            val photoURI = FileProvider.getUriForFile(
                                this,
                                "${packageName}.fileprovider",
                                photoFile
                            )
                            cameraIntent.putExtra(MediaStore.EXTRA_OUTPUT, photoURI)
                            fileChooserLauncher.launch(cameraIntent)
                        }
                    }
                    2 -> {
                        // 동영상 촬영
                        val videoCameraIntent = Intent(MediaStore.ACTION_VIDEO_CAPTURE)
                        fileChooserLauncher.launch(videoCameraIntent)
                    }
                }
            }
            .setNegativeButton("취소") { _, _ ->
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = null
            }
            .setOnCancelListener {
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = null
            }
            .show()
    }

    private fun createImageFile(): File? {
        return try {
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val storageDir = getExternalFilesDir(null)
            File.createTempFile("JPEG_${timeStamp}_", ".jpg", storageDir)
        } catch (ex: IOException) {
            Log.e("MainActivity", "Error creating image file", ex)
            null
        }
    }

    // ── 연락처로 초대: 연락처 선택 창(권한 없이 고른 한 사람 번호만) → 문자 앱에 초대 문구를 채워 연다 ──
    private var inviteText = ""
    private val contactLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val uri = result.data?.data
            if (result.resultCode == Activity.RESULT_OK && uri != null) {
                var number = ""
                contentResolver.query(uri, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
                    if (c.moveToFirst()) number = c.getString(0) ?: ""
                }
                if (number.isNotBlank()) {
                    val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)))
                    sms.putExtra("sms_body", inviteText)
                    startActivity(sms)
                }
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "초대 문자 열기 실패", e)
            android.widget.Toast.makeText(this, "문자 앱을 열지 못했어요", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun startInvite(text: String) {
        inviteText = text.take(500)
        try {
            contactLauncher.launch(Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, "연락처를 열지 못했어요", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** 초대 링크로 처음 설치했으면 플레이스토어 설치 리퍼러(invite=코드)에 초대 코드가 있다 — 한 번만 읽어 저장하고 화면에 알린다 */
    private fun checkInviteReferrer() {
        val pr = getSharedPreferences("zbd_invite", MODE_PRIVATE)
        if (pr.getBoolean("checked", false)) return
        pr.edit().putBoolean("checked", true).apply()
        try {
            val cl = com.android.installreferrer.api.InstallReferrerClient.newBuilder(this).build()
            cl.startConnection(object : com.android.installreferrer.api.InstallReferrerStateListener {
                override fun onInstallReferrerSetupFinished(code: Int) {
                    try {
                        if (code == com.android.installreferrer.api.InstallReferrerClient.InstallReferrerResponse.OK) {
                            val ref = cl.installReferrer.installReferrer ?: ""
                            val inv = Uri.parse("x://r?$ref").getQueryParameter("invite")
                            if (!inv.isNullOrBlank() && inv.length <= 24) {
                                pr.edit().putString("code", inv).apply()
                                runOnUiThread {
                                    // 초대로 설치한 첫 실행은 기본 첫 화면(라이프) 대신 친구 채팅으로 — 딥링크로 연 경우는 그대로 둔다
                                    if (intent?.data == null) {
                                        homePath = "/talk"
                                        homeShown = true
                                        clearHistoryPending = true
                                        webView.loadUrl("https://zbd.kr/talk")
                                    }
                                    webView.evaluateJavascript("window.dispatchEvent(new Event('zbd:invite'))", null)
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                    cl.endConnection()
                }
                override fun onInstallReferrerServiceDisconnected() {}
            })
        } catch (_: Exception) {
        }
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        Log.d("MainActivity", "fileChooserLauncher result: ${result.resultCode}")
        
        val results = mutableListOf<Uri>()
        
        if (result.resultCode == Activity.RESULT_OK || result.data != null) {
            result.data?.let { data ->
                Log.d("MainActivity", "Result data available")
                
                data.data?.let { uri ->
                    results.add(uri)
                    Log.d("MainActivity", "Single file added: $uri")
                }
                
                data.clipData?.let { clipData ->
                    Log.d("MainActivity", "Multiple files selected: ${clipData.itemCount}")
                    for (i in 0 until clipData.itemCount) {
                        val uri = clipData.getItemAt(i).uri
                        results.add(uri)
                        Log.d("MainActivity", "Multiple file added: $uri")
                    }
                }
            }
        }
        
        if (results.isEmpty() && cameraPhotoPath != null) {
            val file = File(cameraPhotoPath!!)
            if (file.exists()) {
                results.add(Uri.fromFile(file))
                Log.d("MainActivity", "Camera photo added: ${cameraPhotoPath}")
            }
        }
        
        cameraPhotoPath = null
        
        Log.d("MainActivity", "Total files selected: ${results.size}")
        
        if (results.isNotEmpty()) {
            fileUploadCallback?.onReceiveValue(results.toTypedArray())
        } else {
            Log.d("MainActivity", "No files selected or operation cancelled")
            fileUploadCallback?.onReceiveValue(null)
        }
        
        fileUploadCallback = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            CAMERA_PERMISSION_REQUEST_CODE -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    startFileChooser(true)
                } else {
                    fileUploadCallback?.onReceiveValue(null)
                    fileUploadCallback = null
                }
            }
        }
    }
    
    inner class WebAppInterface {
        @android.webkit.JavascriptInterface
        fun captureWebPage() {
            runOnUiThread {
                captureWebViewAsImage()
            }
        }
        
        @android.webkit.JavascriptInterface
        fun setCanPullToRefresh(canPull: Boolean) {
            runOnUiThread {
                swipeRefreshLayout.isEnabled = canPull
            }
        }
        
        @android.webkit.JavascriptInterface
        fun showImageViewer(imageUrl: String) {
            runOnUiThread {
                showImageViewer(imageUrl)
            }
        }

        @android.webkit.JavascriptInterface
        fun saveImageFromBase64(base64Data: String, fileName: String) {
            Log.d("WebAppInterface", "saveImageFromBase64 called with fileName: $fileName")
            try {
                val mimeType = "image/webp"
                val pureBase64 = base64Data.substring(base64Data.indexOf(",") + 1)
                val decodedBytes = android.util.Base64.decode(pureBase64, android.util.Base64.DEFAULT)
                val bitmap = android.graphics.BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)

                val resolver = contentResolver
                val contentValues = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    }
                }

                val collection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
                } else {
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                val uri = resolver.insert(collection, contentValues)

                uri?.let {
                    resolver.openOutputStream(it).use { outputStream ->
                        if (!bitmap.compress(android.graphics.Bitmap.CompressFormat.WEBP, 90, outputStream!!)) {
                            throw IOException("Failed to save bitmap.")
                        }
                    }
                    runOnUiThread {
                        Log.d("WebAppInterface", "Image saved successfully to Downloads.")
                        Toast.makeText(this@MainActivity, "이미지가 다운로드 폴더에 저장되었습니다.", Toast.LENGTH_SHORT).show()
                    }
                } ?: throw IOException("Failed to create new MediaStore record.")

            } catch (e: Exception) {
                Log.e("WebAppInterface", "Failed to save image", e)
                e.printStackTrace()
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "이미지 저장에 실패했습니다.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    private fun captureWebViewAsImage() {
        try {
            System.gc()
            
            val maxDimension = 2048
            val webViewWidth = webView.width
            val webViewHeight = webView.height
            
            val scale = if (webViewWidth > maxDimension || webViewHeight > maxDimension) {
                minOf(maxDimension.toFloat() / webViewWidth, maxDimension.toFloat() / webViewHeight)
            } else {
                1.0f
            }
            
            val scaledWidth = (webViewWidth * scale).toInt()
            val scaledHeight = (webViewHeight * scale).toInt()
            
            val bitmap = Bitmap.createBitmap(
                scaledWidth,
                scaledHeight,
                Bitmap.Config.RGB_565
            )
            
            val canvas = android.graphics.Canvas(bitmap)
            if (scale != 1.0f) {
                canvas.scale(scale, scale)
            }
            
            webView.draw(canvas)
            
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "WebCapture_$timeStamp.png"
            
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val file = File(downloadsDir, fileName)
            
            val fos = FileOutputStream(file)
            bitmap.compress(Bitmap.CompressFormat.PNG, 80, fos)
            fos.flush()
            fos.close()
            
            bitmap.recycle()
            System.gc()
            
            val mediaScanIntent = Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE)
            mediaScanIntent.data = Uri.fromFile(file)
            sendBroadcast(mediaScanIntent)
            
            Toast.makeText(this, "웹페이지가 캡처되었습니다: $fileName", Toast.LENGTH_LONG).show()
            
        } catch (e: OutOfMemoryError) {
            Log.e("MainActivity", "메모리 부족으로 웹페이지 캡처 실패", e)
            Toast.makeText(this, "메모리가 부족하여 캡처에 실패했습니다", Toast.LENGTH_SHORT).show()
            System.gc()
        } catch (e: Exception) {
            Log.e("MainActivity", "웹페이지 캡처 실패", e)
            Toast.makeText(this, "웹페이지 캡처에 실패했습니다", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun isImageUrl(url: String): Boolean {
        val imageExtensions = arrayOf(".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp", ".svg")
        val lowerUrl = url.lowercase()
        return imageExtensions.any { lowerUrl.contains(it) } || 
               lowerUrl.contains("picsum.photos") ||
               lowerUrl.contains("images/") ||
               lowerUrl.contains("img/") ||
               url.contains("image") ||
               (lowerUrl.contains("random=") && lowerUrl.contains("picsum"))
    }
    
    private fun showImageViewer(imageUrl: String) {
        if (isImageViewerActive) return
        
        isImageViewerActive = true
        
        imageViewerContainer = ConstraintLayout(this).apply {
            id = View.generateViewId()
            setBackgroundColor(0xDD000000.toInt())
            layoutParams = ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.MATCH_PARENT,
                ConstraintLayout.LayoutParams.MATCH_PARENT
            )
            
            setOnClickListener { hideImageViewer() }
            
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, windowInsets ->
                val systemBarsInsets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
                val displayCutoutInsets = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
                val mandatorySystemGesturesInsets = windowInsets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())
                
                val leftPadding = maxOf(
                    systemBarsInsets.left, 
                    displayCutoutInsets.left,
                    mandatorySystemGesturesInsets.left
                )
                val topPadding = maxOf(systemBarsInsets.top, displayCutoutInsets.top)
                val rightPadding = maxOf(
                    systemBarsInsets.right, 
                    displayCutoutInsets.right,
                    mandatorySystemGesturesInsets.right
                )
                val bottomPadding = maxOf(
                    systemBarsInsets.bottom, 
                    mandatorySystemGesturesInsets.bottom
                )
                
                view.setPadding(leftPadding, topPadding, rightPadding, bottomPadding)
                
                WindowInsetsCompat.CONSUMED
            }
        }
        
        photoView = PhotoView(this).apply {
            id = View.generateViewId()
            layoutParams = ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.MATCH_PARENT,
                ConstraintLayout.LayoutParams.MATCH_PARENT
            )
            
            minimumScale = 0.5f
            maximumScale = 10.0f
            mediumScale = 2.0f
            
            setOnPhotoTapListener { _, _, _ ->
                hideImageViewer()
            }
            
            setOnOutsidePhotoTapListener {
                hideImageViewer()
            }
        }
        
        Glide.with(this)
            .load(imageUrl)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .into(photoView!!)
        
        imageViewerContainer?.addView(photoView)
        (binding.root as ConstraintLayout).addView(imageViewerContainer)
    }
    
    private fun hideImageViewer() {
        if (!isImageViewerActive) return
        
        isImageViewerActive = false
        
        imageViewerContainer?.let { container ->
            (binding.root as ConstraintLayout).removeView(container)
        }
        
        imageViewerContainer = null
        photoView = null
    }
    
    private fun showExitConfirmDialog() {
        AlertDialog.Builder(this)
            .setTitle("앱 종료")
            .setMessage("정말로 앱을 종료하시겠습니까?")
            .setPositiveButton("종료") { _, _ ->
                finishAffinity()
            }
            .setNegativeButton("취소") { dialog, _ ->
                dialog.dismiss()
            }
            .setCancelable(true)
            .show()
    }
}
