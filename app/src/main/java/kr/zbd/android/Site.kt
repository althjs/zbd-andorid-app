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
    fun save(c: Context, host: String) = c.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putString("host", host).apply()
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
}
