package kr.zbd.android

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 웹 화면 안 앱 열기 링크 — WebView 는 intent:… 를 스스로 못 연다.
 * - intent:#Intent;package=kr.zbd.ir;end → 그 앱 첫 화면(action 이 없으면 런처 화면)
 * - 앱주소://… (zbdir://open 등) → 그 주소를 받는 앱
 * 설치 안 돼 있으면 S.browser_fallback_url → 플레이 스토어. 이 앱 자신의 화면(내보내지 않은 것 포함)은 열지 않는다.
 */
object ExtLink {
    fun isAppLink(u: Uri): Boolean {
        val s = u.scheme?.lowercase() ?: return false
        return s !in setOf("http", "https", "blob", "data", "about", "javascript", "file", "content")
    }

    fun open(c: Context, u: Uri): Boolean {
        if (u.scheme.equals("intent", true)) {
            val i = try { Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME) } catch (_: Exception) { return false }
            val pkg = i.`package`
            if (pkg == c.packageName || i.component?.packageName == c.packageName) return false
            i.component = null
            i.selector = null
            val fallback = i.getStringExtra("browser_fallback_url")
            val launch = if (i.action == null && i.data == null && pkg != null) (c.packageManager.getLaunchIntentForPackage(pkg) ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)) else i
            if (launch != null && start(c, launch)) return true
            if (fallback != null && (fallback.startsWith("https://") || fallback.startsWith("http://")) && start(c, Intent(Intent.ACTION_VIEW, Uri.parse(fallback)))) return true
            if (pkg != null) return start(c, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
            return false
        }
        return start(c, Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE))
    }

    private fun start(c: Context, i: Intent): Boolean = try {
        if (c !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        c.startActivity(i); true
    } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
}
