package kr.zbd.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import androidx.core.app.NotificationCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 앱 푸시(FCM) — 서버가 웹 푸시와 같은 알림 JSON 을 data "p" 로 보낸다(title·body·url·tag·icon·call·close·check·quietPath·appBadge) */
object Push {
    const val CH_MSG = "messages"
    const val CH_CALL = "calls"
    const val CH_MAIL = "mail"
    const val CH_OFFICE = "office"
    const val CH_PHOTO = "photo"
    private const val P = "push"

    val configured get() = BuildConfig.FIREBASE_APP_ID.isNotBlank() && BuildConfig.FIREBASE_API_KEY.isNotBlank()

    fun init(c: Context) {
        channels(c)
        if (!configured) return
        try {
            if (FirebaseApp.getApps(c).isEmpty()) {
                FirebaseApp.initializeApp(
                    c,
                    FirebaseOptions.Builder()
                        .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                        .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                        .setApiKey(BuildConfig.FIREBASE_API_KEY)
                        .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                        .build()
                )
            }
            fetchToken(c, 0)
        } catch (_: Exception) {
        }
    }

    @Volatile var failed = false

    /** 토큰 받기 — 구글 서비스가 잠깐 안 될 수 있어(SERVICE_NOT_AVAILABLE 등) 실패하면 15초·1분·5분·30분 뒤 다시 시도한다. 마지막까지 안 되면 그때만 원인을 알린다 */
    private fun fetchToken(c: Context, n: Int) {
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { failed = false; saveToken(c, it); MessengerActivity.current?.tokenChanged() }
            .addOnFailureListener { e ->
                failed = true
                val delays = longArrayOf(15_000, 60_000, 300_000, 1_800_000)
                if (n < delays.size) {
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ try { fetchToken(c, n + 1) } catch (_: Exception) {} }, delays[n])
                } else {
                    val r = generateSequence<Throwable>(e) { it.cause }.last()
                    android.widget.Toast.makeText(c, "푸시 토큰 발급 실패: " + (r.message ?: r.javaClass.simpleName).take(80), android.widget.Toast.LENGTH_LONG).show()
                }
            }
    }

    /** 웹 화면이 부르는 곳 — JS 호출은 화면 스레드를 멈춰 세우므로 오래 기다리지 않는다(발급이 실패했으면 바로 빈 값, 아니면 최대 1.5초) */
    fun tokenWait(c: Context): String {
        var t = token(c)
        var n = 0
        while (t.isEmpty() && configured && !failed && n < 8) { Thread.sleep(200); t = token(c); n++ }
        return t
    }
    fun token(c: Context): String = c.getSharedPreferences(P, Context.MODE_PRIVATE).getString("token", "") ?: ""
    fun saveToken(c: Context, t: String) = c.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putString("token", t).apply()

    /** 설정 화면 스위치 — 앱별 알림 켜기/끄기(기본 켜짐). 키: zbd·chat·talk·mail·office·photo */
    fun appOn(c: Context, k: String): Boolean = c.getSharedPreferences(P, Context.MODE_PRIVATE).getBoolean("noti_$k", true)
    fun setAppOn(c: Context, k: String, on: Boolean) = c.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putBoolean("noti_$k", on).apply()

    /** 앱마다 알림 채널을 나눈다 — 설정에서 메신저 알림만 끄고 메일은 켜 둘 수 있게 */
    private fun chanOf(app: String?) = when (app) { "mail" -> CH_MAIL; "office" -> CH_OFFICE; "photo" -> CH_PHOTO; else -> CH_MSG }

    private fun channels(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_MSG, "메시지", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "새 메시지·알림"
            enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(CH_MAIL, "메일", NotificationManager.IMPORTANCE_HIGH).apply { description = "새 메일 알림" })
        nm.createNotificationChannel(NotificationChannel(CH_OFFICE, "오피스", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "문서 공유·편집 알림" })
        nm.createNotificationChannel(NotificationChannel(CH_PHOTO, "포토샵", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "포토샵 알림" })
        nm.createNotificationChannel(NotificationChannel(CH_CALL, "통화", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "음성·영상 통화 알림"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 400)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN).build()
            )
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        })
    }

    /** 알림 주소(경로) → 앱 키. 모르면 null */
    private fun pathApp(u: String): String? {
        val p = try { URL(URL("https://x/"), u).path } catch (_: Exception) { return null }
        return when {
            p.startsWith("/admin/mail") -> "mail"
            p.startsWith("/admin/office") -> "office"
            p.startsWith("/admin/photoshop") -> "photo"
            p.startsWith("/admin/messenger") -> "chat"
            p == "/talk" || p.startsWith("/talk/") -> "talk"
            else -> null
        }
    }

    private fun abs(origin: String, u: String?): String? {
        val b = "https://$origin"
        if (u.isNullOrBlank()) return "$b/"
        return try { URL(URL("$b/"), u).toString() } catch (_: Exception) { null }
    }

    /** 서버가 보낸 한 건 처리 — 웹 푸시 서비스 워커(service-worker.js push)와 같은 규칙 */
    fun handle(c: Context, raw: String, origin0: String?) {
        // 서버가 구독의 등록 주소(origin)를 같이 보낸다 — 메신저 앱 주소면 메신저, 그 밖(zbd.kr)은 즈비드 사이트
        val origin = origin0?.takeIf { it.isNotBlank() } ?: Site.host(c) ?: "zbd.kr"
        val d0 = try { JSONObject(raw) } catch (_: Exception) { null }
        var appKey = Site.appOf(c, origin) // chat·mail·office·photo — 업체 앱 주소면 그 앱, 아니면 즈비드 사이트
        if (appKey == null && Site.host(c) != null && origin != "zbd.kr" && origin != "talk.zbd.kr") {
            // 같은 업체 도메인(관리자 주소 backyard.X 등)에서 등록된 알림 · 메신저 주소면 메신저로
            val base = Site.host(c)!!.substringAfter('.')
            val u = d0?.optString("url").orEmpty()
            if (origin == Site.host(c) || origin.substringAfter('.') == base || u.contains("/messenger") || u.contains("room=")) appKey = "chat"
        }
        // 푸시 구독은 기기 하나에 한 번(등록한 앱 주소 하나)이라 origin 만으론 어느 앱 알림인지 모른다 — 알림의 주소(경로)가 알려 준다
        val byPath = pathApp(d0?.optString("url").orEmpty())
        if (byPath != null && Site.appHost(c, byPath) != null) appKey = byPath
        val messenger = appKey != null
        val d = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("title", "즈비드").put("body", raw) }
        val nm = c.getSystemService(NotificationManager::class.java)
        // 읽었으니 지우라는 알림
        d.optString("close").takeIf { it.isNotEmpty() }?.let { nm.cancel(it, 1); return }
        // 그 사이 읽었으면 띄우지 않는다(묻지 못하면 띄운다)
        d.optString("check").takeIf { it.isNotEmpty() }?.let { if (appKey == "chat" && !stillUnread(c, it)) return }
        val isCall = d.optBoolean("call", false)
        if (!isCall && !appOn(c, appKey ?: "zbd")) return
        val url = abs(if (appKey != null) (Site.appHost(c, appKey) ?: origin) else origin, d.optString("url"))
        // 통화는 앱이 앞에 있으면 소켓으로 받기 배너가 뜬다 / 같은 화면을 보는 중이면 알리지 않는다
        if (isCall && Foreground.visible) return
        val quiet = abs(origin, d.optString("quietPath").ifEmpty { d.optString("url") })
        if (!isCall && Foreground.visible && quiet != null && Foreground.url.trimEnd('/') == quiet.trimEnd('/')) return

        val tag = d.optString("tag").ifEmpty { null }
        val open = (if (appKey != null) Intent(c, MessengerActivity::class.java).setData(Uri.parse("zbdapp://$appKey")).putExtra("url", url) else Intent(c, MainActivity::class.java).setData(Uri.parse(url)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val req = (tag ?: System.nanoTime().toString()).hashCode()
        val pi = PendingIntent.getActivity(c, req, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(c, if (isCall) CH_CALL else chanOf(appKey))
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(0xFF31726C.toInt())
            .setContentTitle(d.optString("title").ifEmpty { "즈비드" })
            .setContentText(d.optString("body"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(d.optString("body")))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(false)
        if (isCall) {
            b.setCategory(NotificationCompat.CATEGORY_CALL).setFullScreenIntent(pi, true).setTimeoutAfter(45000)
        } else {
            b.setCategory(NotificationCompat.CATEGORY_MESSAGE)
        }
        // 홈 화면에 올려 둔 그 앱의 바로가기 아이콘에도 알림 점(배지)이 뜨게 — 알림에 바로가기 ID 를 단다
        pinnedShortcut(c, appKey ?: "zbd")?.let { b.setShortcutId(it) }
        d.optJSONObject("appBadge")?.let { if (it.optInt("count") > 0) b.setNumber(it.optInt("count")) }
        iconOf(origin, d.optString("icon"))?.let { b.setLargeIcon(it) }
        try {
            nm.notify(tag, 1, b.build())
        } catch (_: SecurityException) { // 알림 권한 없음
        }
    }

    /** 홈 화면에 고정된 그 앱의 바로가기 ID("pin_{앱}_…") — 없으면 null */
    private fun pinnedShortcut(c: Context, app: String): String? {
        if (Build.VERSION.SDK_INT < 26) return null
        return try {
            c.getSystemService(android.content.pm.ShortcutManager::class.java)?.pinnedShortcuts
                ?.firstOrNull { it.id == "pin_$app" || it.id.startsWith("pin_${app}_") }?.id
        } catch (_: Exception) { null }
    }

    private fun iconOf(origin: String, icon: String): Bitmap? {
        val u = abs(origin, icon.ifEmpty { return null }) ?: return null
        if (URL(u).host != origin) return null // 등록한 주소의 그림만
        return try {
            val cn = URL(u).openConnection() as HttpURLConnection
            cn.connectTimeout = 2500
            cn.readTimeout = 2500
            if (cn.responseCode != 200) null else BitmapFactory.decodeStream(cn.inputStream)
        } catch (_: Exception) { null }
    }

    private fun stillUnread(c: Context, check: String): Boolean = try {
        val base = Site.base(c) ?: ""
        if (base.isEmpty()) throw IllegalStateException()
        val cn = URL("$base/service/admin/messenger?a=pushCheck&check=" + Uri.encode(check)).openConnection() as HttpURLConnection
        cn.connectTimeout = 4000
        cn.readTimeout = 4000
        CookieManager.getInstance().getCookie(base)?.let { cn.setRequestProperty("Cookie", it) }
        val j = JSONObject(cn.inputStream.bufferedReader().readText())
        !(j.optString("code") == "0000" && j.optJSONObject("data")?.let { it.has("show") && !it.optBoolean("show") } == true)
    } catch (_: Exception) { true }
}
