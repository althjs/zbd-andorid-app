package kr.zbd.android

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** 각 앱 화면 오른쪽 아래의 작은 설정 아이콘 — 설정에서 켠 경우에만 */
object SettingsFab {
    private const val TAG = "zbd_settings_fab"

    fun sync(a: Activity) {
        val host = a.findViewById<ViewGroup>(android.R.id.content) as? FrameLayout ?: return
        val old = host.findViewWithTag<View>(TAG)
        if (!Site.floatingOn(a)) { old?.let { host.removeView(it) }; return }
        if (old != null) { old.bringToFront(); return }
        val d = a.resources.displayMetrics.density
        val fab = ImageView(a).apply {
            tag = TAG
            setImageResource(R.drawable.ic_gear)
            val p = (10 * d).toInt()
            setPadding(p, p, p, p)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCC173B37.toInt()) }
            elevation = 6 * d
            contentDescription = "설정"
            setOnClickListener { a.startActivity(Intent(a, SettingsActivity::class.java)) }
        }
        val lp = FrameLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt(), Gravity.BOTTOM or Gravity.END)
        val m = (14 * d).toInt()
        lp.setMargins(m, m, m, m + (56 * d).toInt()) // 입력창·하단 버튼을 덜 가리게 조금 위로
        ViewCompat.setOnApplyWindowInsetsListener(fab) { v, w ->
            val i = w.getInsets(WindowInsetsCompat.Type.systemBars())
            (v.layoutParams as FrameLayout.LayoutParams).apply { rightMargin = m + i.right; bottomMargin = m + (56 * d).toInt() + i.bottom }
            v.requestLayout()
            w
        }
        host.addView(fab, lp)
    }
}
