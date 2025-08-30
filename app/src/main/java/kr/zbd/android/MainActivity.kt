package kr.zbd.android

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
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
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var webView: WebView
    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var cameraPhotoPath: String? = null
    
    // 이미지 뷰어 관련 변수들
    private var imageViewerContainer: ConstraintLayout? = null
    private var photoView: PhotoView? = null
    private var isImageViewerActive = false
    
    // 스플래시 화면 관련 변수들
    private var splashScreen: androidx.core.splashscreen.SplashScreen? = null
    private var isWebViewReady = false

    companion object {
        private const val CAMERA_PERMISSION_REQUEST_CODE = 100
        private const val STORAGE_PERMISSION_REQUEST_CODE = 101
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        // Install splash screen and keep it visible until webview is ready
        splashScreen = installSplashScreen()
        splashScreen?.setKeepOnScreenCondition { !isWebViewReady }
        
        super.onCreate(savedInstanceState)

        // Allow drawing behind the system bars
        WindowCompat.setDecorFitsSystemWindows(window, false)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Set status bar icon colors to light
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false

        // Apply insets to adjust layout for system bars
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainLayout) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            // Set the height of the statusBarBackground view to match the status bar height
            val params = binding.statusBarBackground.layoutParams
            params.height = insets.top
            binding.statusBarBackground.layoutParams = params

            // Apply padding to the main content (swipeRefreshLayout) to avoid overlap with navigation bar
            // No need to apply top padding here as statusBarBackground handles it
            binding.swipeRefreshLayout.setPadding(insets.left, 0, insets.right, insets.bottom)

            WindowInsetsCompat.CONSUMED
        }
        setContentView(binding.root)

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
            // 새로고침 전에 User Agent 강제 재설정
            ensureCustomUserAgent()
            webView.reload()
        }
        
        // WebView가 최상단에 있을 때만 Pull to Refresh 활성화
        webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            swipeRefreshLayout.isEnabled = scrollY == 0
        }

        // Enable JavaScript and other settings
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.javaScriptCanOpenWindowsAutomatically = true
        webView.settings.allowFileAccess = true
        webView.settings.allowContentAccess = true
        webView.settings.allowFileAccessFromFileURLs = true
        webView.settings.allowUniversalAccessFromFileURLs = true
        
        // UserAgent 설정 - 가장 마지막에 적용하고 여러 번 확인
        webView.settings.userAgentString = customUserAgent
        
        Log.d("MainActivity", "Final Applied UserAgent: ${webView.settings.userAgentString}")
        Log.d("MainActivity", "=== User Agent 설정 완료 ===")
        
        // 설정 직후 한번 더 확인하고 강제 재설정
        webView.postDelayed({
            val finalUserAgent = webView.settings.userAgentString
            Log.d("MainActivity", "UserAgent 재확인: $finalUserAgent")
            if (!finalUserAgent.contains("ZBD")) {
                webView.settings.userAgentString = customUserAgent
                Log.w("MainActivity", "UserAgent 재적용 - 이전: $finalUserAgent, 신규: $customUserAgent")
            }
        }, 200)
        
        // 추가로 500ms 후에도 한번 더 확인
        webView.postDelayed({
            val currentUserAgent = webView.settings.userAgentString
            if (!currentUserAgent.contains("ZBD")) {
                webView.settings.userAgentString = customUserAgent
                Log.w("MainActivity", "UserAgent 최종 강제 재적용: $customUserAgent")
            } else {
                Log.d("MainActivity", "UserAgent 설정 성공 확인: $currentUserAgent")
            }
        }, 500)
        
        // WebView 줌 기능 완전 비활성화
        webView.settings.builtInZoomControls = false
        webView.settings.displayZoomControls = false
        webView.settings.setSupportZoom(false)
        webView.settings.loadWithOverviewMode = true
        webView.settings.useWideViewPort = true
        
        // 메모리 최적화 설정
        webView.settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
        webView.settings.databaseEnabled = true
        
        // 하드웨어 가속 활성화
        webView.setLayerType(WebView.LAYER_TYPE_HARDWARE, null)
        
        // 다운로드 리스너 추가
        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
            Log.d("DownloadListener", "onDownloadStart triggered for URL: $url")
            if (url.startsWith("blob:")) {
                // blob URL은 DownloadManager가 처리할 수 없으므로 무시합니다.
                // 이 경우는 WebAppInterface를 통해 처리되어야 합니다.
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
                
                // 웹과 동일한 UX를 위해 항상 카메라 옵션 표시
                val showCameraOption = true

                // Check camera permission
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    Log.d("MainActivity", "Requesting camera permission")
                    ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.CAMERA), CAMERA_PERMISSION_REQUEST_CODE)
                    return true
                }

                // Check storage permission for Android 13+
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                        Log.d("MainActivity", "Requesting media permission (Android 13+)")
                        ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO), STORAGE_PERMISSION_REQUEST_CODE)
                        return true
                    }
                } else {
                    if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                        Log.d("MainActivity", "Requesting storage permission")
                        ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), STORAGE_PERMISSION_REQUEST_CODE)
                        return true
                    }
                }

                Log.d("MainActivity", "All permissions granted, starting file chooser")
                startFileChooser(showCameraOption)
                return true
            }
        }

        // Set a custom WebViewClient to handle URL loading
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                request?.let { req ->
                    val userAgent = req.requestHeaders["User-Agent"]
                    Log.d("MainActivity", "Request to ${req.url} with User-Agent: $userAgent")
                    
                    // ZBD가 포함되지 않은 경우 강제로 User-Agent 헤더 추가
                    if (userAgent == null || !userAgent.contains("ZBD")) {
                        val defaultUserAgent = android.webkit.WebSettings.getDefaultUserAgent(this@MainActivity)
                        val customUserAgent = "$defaultUserAgent ZBD"
                        
                        Log.w("MainActivity", "User-Agent missing ZBD! Original: $userAgent, Need to fix: $customUserAgent")
                        
                        // 메인 도메인에 대한 요청만 수정 (zbd.kr 도메인)
                        if (req.url.host?.contains("zbd.kr") == true) {
                            try {
                                // OkHttp나 기본 HttpURLConnection 대신 WebView의 내장 메커니즘 사용
                                val modifiedHeaders = mutableMapOf<String, String>()
                                req.requestHeaders.forEach { (key, value) ->
                                    modifiedHeaders[key] = value
                                }
                                modifiedHeaders["User-Agent"] = customUserAgent
                                
                                Log.d("MainActivity", "Modifying request to ${req.url} with User-Agent: $customUserAgent")
                                
                                // 직접 HTTP 요청 생성
                                val url = URL(req.url.toString())
                                val connection = url.openConnection() as HttpURLConnection
                                
                                // 헤더 설정
                                modifiedHeaders.forEach { (key, value) ->
                                    connection.setRequestProperty(key, value)
                                }
                                
                                connection.requestMethod = req.method ?: "GET"
                                connection.connectTimeout = 10000
                                connection.readTimeout = 10000
                                
                                // 응답 처리
                                val responseCode = connection.responseCode
                                val contentType = connection.contentType ?: "text/html"
                                val encoding = connection.contentEncoding ?: "UTF-8"
                                
                                val inputStream = if (responseCode >= 400) {
                                    connection.errorStream ?: connection.inputStream
                                } else {
                                    connection.inputStream
                                }
                                
                                Log.d("MainActivity", "Modified request completed - Status: $responseCode, ContentType: $contentType")
                                
                                // 응답 헤더 수집
                                val responseHeaders = mutableMapOf<String, String>()
                                connection.headerFields.forEach { (key, values) ->
                                    if (key != null && values.isNotEmpty()) {
                                        responseHeaders[key] = values.joinToString(", ")
                                    }
                                }
                                
                                return android.webkit.WebResourceResponse(
                                    contentType.split(";")[0].trim(),
                                    encoding,
                                    responseCode,
                                    connection.responseMessage ?: "OK",
                                    responseHeaders,
                                    inputStream
                                )
                            } catch (e: Exception) {
                                Log.e("MainActivity", "Error intercepting request to ${req.url}: ${e.message}", e)
                            }
                        }
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }
            
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false

                // 구글 로그인 URL인지 확인하고 Custom Tabs로 열기
                if (isGoogleAuthUrl(url)) {
                    openWithCustomTabs(url)
                    return true
                }

                // 카카오 인증 URL도 Custom Tabs로 열기
                if (isKakaoAuthUrl(url)) {
                    // Log.d("MainActivity", "카카오 인증 URL: $url")
                    openWithCustomTabs(url)
                    return true
                }

                // 네이버 인증 URL도 Custom Tabs로 열기
                if (isNaverAuthUrl(url)) {
                    openWithCustomTabs(url)
                    return true
                }

                // 이미지 파일인지 확인
                if (isImageUrl(url)) {
                    showImageViewer(url)
                    return true
                }

                if (Uri.parse(url).host == "zbd.kr") {
                    return false // Let the WebView handle it
                }

                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    startActivity(this)
                }
                return true
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                if (url == null) return false

                // 구글 로그인 URL인지 확인하고 Custom Tabs로 열기
                if (isGoogleAuthUrl(url)) {
                    openWithCustomTabs(url)
                    return true
                }

                // 카카오 인증 URL도 Custom Tabs로 열기
                if (isKakaoAuthUrl(url)) {
                    Log.d("MainActivity", "카카오 인증 URL: $url")
                    openWithCustomTabs(url)
                    return true
                }

                // 네이버 인증 URL도 Custom Tabs로 열기
                if (isNaverAuthUrl(url)) {
                    Log.d("MainActivity", "네이버 인증 URL: $url")
                    openWithCustomTabs(url)
                    return true
                }

                // 이미지 파일인지 확인
                if (isImageUrl(url)) {
                    showImageViewer(url)
                    return true
                }

                if (Uri.parse(url).host == "zbd.kr") {
                    return false // Let the WebView handle it
                }

                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    startActivity(this)
                }
                return true
            }
            
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                swipeRefreshLayout.isRefreshing = true
                // 웹뷰 로딩 시작 - 아직 준비되지 않음
                isWebViewReady = false
                
                // 페이지 로딩이 시작될 때마다 User Agent 강제 재설정
                val defaultUserAgent = android.webkit.WebSettings.getDefaultUserAgent(this@MainActivity)
                val customUserAgent = "$defaultUserAgent ZBD"
                view?.settings?.userAgentString = customUserAgent
                Log.d("MainActivity", "onPageStarted - User Agent 강제 설정: $customUserAgent")
                
                // WebView 설정도 다시 확인
                view?.settings?.apply {
                    userAgentString = customUserAgent
                    Log.d("MainActivity", "onPageStarted - WebView settings User Agent 재확인: $userAgentString")
                }
            }
            
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefreshLayout.isRefreshing = false
                
                // 페이지 완료 후에도 User Agent 다시 확인 및 강제 설정
                val defaultUserAgent = android.webkit.WebSettings.getDefaultUserAgent(this@MainActivity)
                val customUserAgent = "$defaultUserAgent ZBD"
                view?.settings?.userAgentString = customUserAgent
                Log.d("MainActivity", "onPageFinished - User Agent 재설정: $customUserAgent")
                
                // 웹뷰 로딩 완료 후 렌더링 완료까지 500ms 딜레이
                view?.postDelayed({
                    isWebViewReady = true
                }, 500)
                
                // JavaScript로 User Agent 값 확인
                view?.evaluateJavascript("navigator.userAgent") { result ->
                    Log.d("MainActivity", "JavaScript navigator.userAgent: $result")
                    
                    // 만약 ZBD가 없다면 경고 출력
                    if (result?.contains("ZBD") != true) {
                        Log.w("MainActivity", "WARNING: User Agent does not contain ZBD! Result: $result")
                    }
                }
                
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

        // Handle the intent that started the activity (for deep links)
        handleIntent(intent)

        // Load the initial URL if not from a deep link
        if (intent?.data == null) {
            // 최종 User-Agent 확인 및 강제 설정
            ensureCustomUserAgent()
            webView.loadUrl("https://zbd.kr/")
        }
        
        // JavaScript 인터페이스 추가
        webView.addJavascriptInterface(WebAppInterface(), "Android")

        // onBackPressed() 대체
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    // 1. 이미지 뷰어가 활성화된 경우 - 이미지 뷰어만 닫기
                    isImageViewerActive -> {
                        hideImageViewer()
                    }
                    // 2. WebView에서 뒤로 갈 수 있는 경우 - WebView 뒤로가기
                    webView.canGoBack() -> {
                        webView.goBack()
                    }
                    // 3. 더 이상 뒤로 갈 곳이 없는 경우 - 앱 종료 확인
                    else -> {
                        showExitConfirmDialog()
                    }
                }
            }
        })
        
        // WebView 디버깅 활성화 (항상)
        WebView.setWebContentsDebuggingEnabled(true)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Handle deep links when the activity is already running
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val appLinkData: Uri? = intent?.data
        Log.d("MainActivity", "handleIntent called with data: $appLinkData")
        
        if (appLinkData != null) {
            Log.d("MainActivity", "Processing deep link: $appLinkData")
            // This is a deep link, load the URL in the WebView
            var url = appLinkData.toString().replace("kr.zbd.android://", "https://")
            
            // OAuth 콜백 URL에 app=1 파라미터 추가
            if (url.contains("/service/auth/")) {
                url += if (url.contains("?")) "&app=1" else "?app=1"
                Log.d("MainActivity", "Added app=1 parameter to OAuth callback URL")
            }
            
            Log.d("MainActivity", "Loading URL in WebView: $url")
            ensureCustomUserAgent()
            webView.loadUrl(url)
        } else {
            Log.d("MainActivity", "No deep link data found")
        }
    }
    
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

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        Log.d("MainActivity", "fileChooserLauncher result: ${result.resultCode}")
        
        val results = mutableListOf<Uri>()
        
        // Handle selected files from gallery/file picker first (갤러리나 파일 선택기에서 선택한 파일 우선)
        if (result.resultCode == Activity.RESULT_OK || result.data != null) {
            result.data?.let { data ->
                Log.d("MainActivity", "Result data available")
                
                // Single file selection
                data.data?.let { uri ->
                    results.add(uri)
                    Log.d("MainActivity", "Single file added: $uri")
                }
                
                // Multiple file selection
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
        
        // Handle camera photo only if no other files were selected (다른 파일이 선택되지 않은 경우에만 카메라 사진 추가)
        if (results.isEmpty() && cameraPhotoPath != null) {
            val file = File(cameraPhotoPath!!)
            if (file.exists()) {
                results.add(Uri.fromFile(file))
                Log.d("MainActivity", "Camera photo added: ${cameraPhotoPath}")
            }
        }
        
        // Clean up camera photo path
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
            CAMERA_PERMISSION_REQUEST_CODE, STORAGE_PERMISSION_REQUEST_CODE -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    // 웹과 동일한 UX를 위해 항상 카메라 옵션 표시
                    startFileChooser(true)
                } else {
                    fileUploadCallback?.onReceiveValue(null)
                    fileUploadCallback = null
                }
            }
        }
    }
    
    // JavaScript 인터페이스 클래스 - 웹페이지 캡처 기능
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
            // This function is called on a background thread. Keep file I/O here.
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
                    // Show toast on the UI thread
                    runOnUiThread {
                        Log.d("WebAppInterface", "Image saved successfully to Downloads.")
                        Toast.makeText(this@MainActivity, "이미지가 다운로드 폴더에 저장되었습니다.", Toast.LENGTH_SHORT).show()
                    }
                } ?: throw IOException("Failed to create new MediaStore record.")

            } catch (e: Exception) {
                Log.e("WebAppInterface", "Failed to save image", e)
                e.printStackTrace()
                // Show toast on the UI thread
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "이미지 저장에 실패했습니다.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    private fun captureWebViewAsImage() {
        try {
            // 메모리 부족 방지를 위한 가비지 컬렉션
            System.gc()
            
            // WebView 크기 확인 및 최적화
            val maxDimension = 2048 // 최대 해상도 제한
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
                Bitmap.Config.RGB_565 // 메모리 사용량 절반으로 줄임
            )
            
            val canvas = android.graphics.Canvas(bitmap)
            if (scale != 1.0f) {
                canvas.scale(scale, scale)
            }
            
            webView.draw(canvas)
            
            // 파일로 저장
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "WebCapture_$timeStamp.png"
            
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val file = File(downloadsDir, fileName)
            
            val fos = FileOutputStream(file)
            bitmap.compress(Bitmap.CompressFormat.PNG, 80, fos) // 압축률 80%
            fos.flush()
            fos.close()
            
            // 메모리 정리
            bitmap.recycle()
            System.gc()
            
            // 미디어 스캐너에 알림
            val mediaScanIntent = Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE)
            mediaScanIntent.data = Uri.fromFile(file)
            sendBroadcast(mediaScanIntent)
            
            Toast.makeText(this, "웹페이지가 캡처되었습니다: $fileName", Toast.LENGTH_LONG).show()
            
        } catch (e: OutOfMemoryError) {
            Log.e("MainActivity", "메모리 부족으로 웹페이지 캡처 실패", e)
            Toast.makeText(this, "메모리가 부족하여 캡처에 실패했습니다", Toast.LENGTH_SHORT).show()
            System.gc() // 가비지 컬렉션 강제 실행
        } catch (e: Exception) {
            Log.e("MainActivity", "웹페이지 캡처 실패", e)
            Toast.makeText(this, "웹페이지 캡처에 실패했습니다", Toast.LENGTH_SHORT).show()
        }
    }
    
    // 이미지 뷰어 관련 메서드들
    private fun isImageUrl(url: String): Boolean {
        val imageExtensions = arrayOf(".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp", ".svg")
        val lowerUrl = url.lowercase()
        // 이미지 확장자 확인 또는 이미지 호스팅 서비스 패턴 확인
        return imageExtensions.any { lowerUrl.contains(it) } || 
               lowerUrl.contains("picsum.photos") ||
               lowerUrl.contains("images/") ||
               lowerUrl.contains("img/") ||
               url.contains("image") ||
               // Content-Type을 확인할 수 없으므로 일반적인 패턴으로 감지
               (lowerUrl.contains("random=") && lowerUrl.contains("picsum"))
    }
    
    private fun showImageViewer(imageUrl: String) {
        if (isImageViewerActive) return
        
        isImageViewerActive = true
        
        // 이미지 뷰어 컨테이너 생성
        imageViewerContainer = ConstraintLayout(this).apply {
            id = View.generateViewId()
            setBackgroundColor(0xDD000000.toInt()) // 반투명 검은색 배경
            layoutParams = ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.MATCH_PARENT,
                ConstraintLayout.LayoutParams.MATCH_PARENT
            )
            
            // 배경 클릭 시 뷰어 닫기
            setOnClickListener { hideImageViewer() }
        }
        
        // PhotoView 생성 (고성능 이미지 뷰어)
        photoView = PhotoView(this).apply {
            id = View.generateViewId()
            layoutParams = ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.MATCH_PARENT,
                ConstraintLayout.LayoutParams.MATCH_PARENT
            )
            
            // PhotoView 자체 설정
            minimumScale = 0.5f
            maximumScale = 10.0f
            mediumScale = 2.0f
            
            // 싱글탭으로 이미지 뷰어 닫기
            setOnPhotoTapListener { _, _, _ ->
                hideImageViewer()
            }
            
            // 뷰 영역 외부 탭으로도 닫기
            setOnOutsidePhotoTapListener {
                hideImageViewer()
            }
        }
        
        // 이미지 로드
        Glide.with(this)
            .load(imageUrl)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .into(photoView!!)
        
        // 뷰 계층에 추가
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
    
    // 앱 종료 확인 다이얼로그
    private fun showExitConfirmDialog() {
        AlertDialog.Builder(this)
            .setTitle("앱 종료")
            .setMessage("정말로 앱을 종료하시겠습니까?")
            .setPositiveButton("종료") { _, _ ->
                // 앱 종료
                finishAffinity()
            }
            .setNegativeButton("취소") { dialog, _ ->
                // 다이얼로그만 닫기
                dialog.dismiss()
            }
            .setCancelable(true) // 바깥 영역 터치로도 취소 가능
            .show()
    }
    
    // User-Agent 강제 설정 메서드
    private fun ensureCustomUserAgent() {
        val defaultUserAgent = android.webkit.WebSettings.getDefaultUserAgent(this)
        val customUserAgent = "$defaultUserAgent ZBD"
        
        Log.d("MainActivity", "=== ensureCustomUserAgent 시작 ===")
        Log.d("MainActivity", "Default UserAgent: $defaultUserAgent")
        Log.d("MainActivity", "Target UserAgent: $customUserAgent")
        
        // WebView settings에 강제 설정
        webView.settings.userAgentString = customUserAgent
        
        // 설정 후 즉시 확인
        val appliedUserAgent = webView.settings.userAgentString
        Log.d("MainActivity", "Applied UserAgent: $appliedUserAgent")
        
        if (!appliedUserAgent.contains("ZBD")) {
            Log.w("MainActivity", "User-Agent 설정 실패! 재시도...")
            // 100ms 후 재시도
            webView.postDelayed({
                webView.settings.userAgentString = customUserAgent
                val retryUserAgent = webView.settings.userAgentString
                Log.d("MainActivity", "Retry UserAgent: $retryUserAgent")
                
                if (!retryUserAgent.contains("ZBD")) {
                    Log.e("MainActivity", "User-Agent 설정 최종 실패!")
                } else {
                    Log.d("MainActivity", "User-Agent 설정 성공 (재시도)")
                }
            }, 100)
        } else {
            Log.d("MainActivity", "User-Agent 설정 성공")
        }
        
        Log.d("MainActivity", "=== ensureCustomUserAgent 완료 ===")
    }
}