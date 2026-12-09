package kr.zbd.android

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 연결된 업체(= 그 업체의 메신저 앱 주소 chat.{도메인}) 저장·정규화·확인 */
object Site {
    private const val P = "site"
    private val hostRe = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")
    private val appLabels = setOf("admin", "backyard", "mail", "office", "photo", "talk", "www")

    fun host(c: Context): String? = c.getSharedPreferences(P, Context.MODE_PRIVATE).getString("host", null)
    fun save(c: Context, host: String) = c.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putString("host", host).remove("apps").remove("apps2").remove("apps3").apply()
    fun clear(c: Context) = c.getSharedPreferences(P, Context.MODE_PRIVATE).edit().clear().apply()
    fun base(c: Context): String? = host(c)?.let { "https://$it" }

    /** 업체 주소(도메인·관리자 주소·메신저 주소·URL 어느 것이든) → 메신저 앱 주소(chat.…). 모양이 틀리면 null */
    fun normalize(input: String?): String? {
        var s = (input ?: "").trim().lowercase()
        if (s.isEmpty()) return null
        if (s.contains("://")) s = Uri.parse(s).host ?: return null
        s = s.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        if (!hostRe.matches(s) || s.length > 120) return null
        val first = s.substringBefore('.')
        return when {
            first == "chat" -> s
            first in appLabels -> "chat." + s.substringAfter('.')
            else -> "chat.$s"
        }
    }

    /** 업체 안 앱 — 키 → (주소 앞머리, 설치 정보 id, 이름) */
    val apps = linkedMapOf(
        "chat" to Triple("chat", "/messenger-app", "메신저"),
        "mail" to Triple("mail", "/mail-app", "메일"),
        "office" to Triple("office", "/office-app", "오피스"),
        "photo" to Triple("photo", "/photo-app", "포토샵"),
        "talk" to Triple("talk", "/talk-app", "친구 채팅"),
    )

    /** 연결된 업체의 앱 주소(chat.X → mail.X …) */
    fun appHost(c: Context, app: String): String? {
        val h = host(c) ?: return null
        val label = apps[app]?.first ?: return null
        return label + "." + h.substringAfter('.')
    }

    /** 이 주소가 연결된 업체의 앱 주소(메신저·메일·오피스·포토샵) 중 하나인지 */
    fun isAppHost(c: Context, h: String?): Boolean = h != null && apps.keys.any { appHost(c, it) == h }

    /** 주소 → 앱 키(없으면 null) */
    fun appOf(c: Context, h: String?): String? = apps.keys.firstOrNull { appHost(c, it) == h }

    /** 이 업체가 그 앱을 쓰는지(설치 정보 id 가 맞아야 — 없는 주소는 사이트 기본 정보가 와서 id 로 가린다) */
    fun verifyApp(host: String, app: String): Boolean = try {
        val u = URL("https://$host/service/pwa/manifest?app=" + (if (app == "chat") "messenger" else app))
        val cn = u.openConnection() as HttpURLConnection
        cn.connectTimeout = 5000
        cn.readTimeout = 5000
        cn.setRequestProperty("Accept", "application/json")
        cn.responseCode == 200 && JSONObject(cn.inputStream.bufferedReader().readText()).optString("id") == apps[app]?.second
    } catch (e: Exception) {
        false
    }

    /** 쓸 수 있는 앱 키 목록 기억(처음 확인한 뒤) */
    fun savedApps(c: Context): Set<String>? {
        val sp = c.getSharedPreferences(P, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - sp.getLong("apps3At", 0L) > 6 * 3600_000L) return null
        return sp.getStringSet("apps3", null)
    }
    fun saveApps(c: Context, s: Set<String>) = c.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putStringSet("apps3", s).putLong("apps3At", System.currentTimeMillis()).apply()

    /** 즈비드 메신저 주소인지 서버에 물어 본다(설치 정보 manifest) — 네트워크라 백그라운드에서 */
    fun verify(host: String): Boolean = try {
        val u = URL("https://$host/service/pwa/manifest?app=messenger")
        val cn = u.openConnection() as HttpURLConnection
        cn.connectTimeout = 6000
        cn.readTimeout = 6000
        cn.setRequestProperty("Accept", "application/json")
        cn.responseCode == 200 && JSONObject(cn.inputStream.bufferedReader().readText()).has("start_url")
    } catch (e: Exception) {
        false
    }

    /** 이 업체가 쓰는 앱 키 목록 — 저장된 게 있으면 그대로, 없으면 확인해서(네트워크 — 백그라운드에서) */
    fun usableApps(c: Context, force: Boolean = false): List<String> {
        var ok = if (force) null else savedApps(c)
        if (ok == null) {
            ok = apps.keys.filter { it == "chat" || appHost(c, it)?.let { h -> verifyApp(h, it) } == true }.toSet()
            saveApps(c, ok)
        }
        return listOf("chat", "talk", "mail", "office", "photo").filter { it in ok && it in apps }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    /** 아이콘을 눌렀을 때 먼저 열 앱(zbd = 즈비드 홈) */
    fun defaultApp(c: Context): String = prefs(c).getString("defApp", "zbd") ?: "zbd"
    fun setDefaultApp(c: Context, k: String) = prefs(c).edit().putString("defApp", k).apply()
    /** 각 앱 화면 오른쪽 아래에 설정 아이콘을 띄울지 */
    fun floatingOn(c: Context): Boolean = prefs(c).getBoolean("floating", false)
    fun setFloating(c: Context, v: Boolean) = prefs(c).edit().putBoolean("floating", v).apply()
}
