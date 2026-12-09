package kr.zbd.android

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat

/** 런처 아이콘을 길게 눌렀을 때 — 「설정」 하나만(앱 선택·기본 앱·플로팅은 설정 화면에서) */
object Shortcuts {
    val icons = mapOf("chat" to R.drawable.ic_sc_chat, "mail" to R.drawable.ic_sc_mail, "office" to R.drawable.ic_sc_office, "photo" to R.drawable.ic_sc_photo, "talk" to R.drawable.ic_sc_talk)
    val labels = mapOf(
        "zbd" to ("즈비드" to "즈비드"),
        "chat" to ("메신저" to "즈비드 메신저"), "mail" to ("메일" to "즈비드 메일"),
        "office" to ("오피스" to "즈비드 오피스"), "photo" to ("포토샵" to "즈비드 포토샵"), "talk" to ("친구 채팅" to "즈비드 친구 채팅"),
    )

    /** 청록 원 위에 흰 톱니 — 바로가기 아이콘(벡터는 런처마다 못 그려서 비트맵으로) */
    fun gearIcon(ctx: Context): Icon {
        val n = 192
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawCircle(n / 2f, n / 2f, n / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF173B37.toInt() })
        ContextCompat.getDrawable(ctx, R.drawable.ic_gear)?.mutate()?.let {
            it.setTint(0xFFFFFFFF.toInt())
            val p = n / 4
            it.setBounds(p, p, n - p, n - p)
            it.draw(cv)
        }
        return Icon.createWithBitmap(bmp)
    }

    fun refresh(c: Context) {
        if (Build.VERSION.SDK_INT < 25) return
        val ctx = c.applicationContext
        try {
            val sm = ctx.getSystemService(ShortcutManager::class.java) ?: return
            val s = ShortcutInfo.Builder(ctx, "settings")
                .setShortLabel("설정").setLongLabel("즈비드 설정")
                .setIcon(gearIcon(ctx))
                .setRank(0)
                .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse("zbdapp://settings")).setClassName(ctx, "kr.zbd.android.SettingsActivity"))
                .build()
            sm.removeAllDynamicShortcuts()
            sm.dynamicShortcuts = listOf(s)
        } catch (_: Exception) {}
    }
}
