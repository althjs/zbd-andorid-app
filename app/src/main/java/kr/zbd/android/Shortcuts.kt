package kr.zbd.android

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build

/** 런처 아이콘을 길게 눌렀을 때 뜨는 바로가기 — 연결된 업체가 실제로 쓰는 앱만 */
object Shortcuts {
    private val icons = mapOf("chat" to R.drawable.ic_sc_chat, "mail" to R.drawable.ic_sc_mail, "office" to R.drawable.ic_sc_office, "photo" to R.drawable.ic_sc_photo, "talk" to R.drawable.ic_sc_talk)
    private val labels = mapOf(
        "chat" to ("메신저" to "즈비드 메신저"), "mail" to ("메일" to "즈비드 메일"),
        "office" to ("오피스" to "즈비드 오피스"), "photo" to ("포토샵" to "즈비드 포토샵"), "talk" to ("친구 채팅" to "즈비드 친구 채팅"),
    )

    /** 백그라운드에서 호출 — 처음엔 앱 주소를 확인하고 결과는 저장해 두었다가 다음부터 바로 쓴다 */
    fun refresh(c: Context) {
        if (Build.VERSION.SDK_INT < 25) return
        val ctx = c.applicationContext
        Thread {
            try {
                val sm = ctx.getSystemService(ShortcutManager::class.java) ?: return@Thread
                if (Site.host(ctx) == null) { sm.removeAllDynamicShortcuts(); return@Thread }
                val ok = Site.savedApps(ctx) ?: Site.apps.keys.filter {
                    it == "chat" || Site.appHost(ctx, it)?.let { h -> Site.verifyApp(h, it) } == true
                }.toSet().also { Site.saveApps(ctx, it) }
                val list = listOf("chat","talk","mail","office","photo").filter { it in ok && it in Site.apps }.take(4).mapIndexed { i, app ->
                    val (s, l) = labels[app] ?: (app to app)
                    ShortcutInfo.Builder(ctx, "app_${i + 1}_$app")
                        .setShortLabel(s).setLongLabel(l)
                        .setIcon(Icon.createWithResource(ctx, icons[app] ?: R.drawable.ic_sc_chat))
                        .setRank(i)
                        .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse("zbdapp://$app")).setClassName(ctx, "kr.zbd.android.MessengerActivity"))
                        .build()
                }
                sm.removeAllDynamicShortcuts()
                sm.dynamicShortcuts = list
            } catch (_: Exception) {}
        }.start()
    }
}
