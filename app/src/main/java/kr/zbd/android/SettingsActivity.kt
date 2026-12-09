package kr.zbd.android

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** 네이티브 설정 — 사용 중인 앱 목록·기본 실행 앱·앱 실행/홈 화면 추가·설정 아이콘 플로팅 */
class SettingsActivity : AppCompatActivity() {
    private lateinit var list: LinearLayout
    private val radios = LinkedHashMap<String, RadioButton>()
    private var busy = false
    private var usable: Set<String>? = null // null = 아직 확인 중

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        window.decorView.setBackgroundColor(0xFFF6F8F8.toInt())
        if (Site.host(this) == null) { startActivity(Intent(this, ConnectActivity::class.java)); finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(root) }
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, w ->
            val i = w.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(i.left, i.top, i.right, i.bottom); WindowInsetsCompat.CONSUMED
        }

        root.addView(title("설정"))
        root.addView(note("연결된 업체: ${Site.host(this)?.substringAfter('.') ?: ""}"))

        root.addView(section("전체 앱 · 기본 앱"))
        root.addView(note("전체 앱이 나와요. 이 업체가 쓰지 않는 앱은 「사용 안 함」으로 표시되고 열 수 없어요. 라디오를 고르면 즈비드 아이콘을 눌렀을 때 그 앱이 먼저 열려요."))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)
        usable = Site.savedApps(this)
        renderRows()
        Thread {
            val ok = Site.usableApps(this).toSet()
            runOnUiThread { usable = ok; renderRows() }
        }.start()
        root.addView(Button(this).apply {
            text = "앱 목록 새로 확인"
            setOnClickListener {
                if (busy) return@setOnClickListener
                busy = true
                Toast.makeText(context, "확인 중…", Toast.LENGTH_SHORT).show()
                Thread {
                    val ok = Site.usableApps(this@SettingsActivity, true).toSet()
                    runOnUiThread { busy = false; usable = ok; renderRows() }
                }.start()
            }
        }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(16), dp(4), 0, 0) })

        root.addView(section("알림"))
        root.addView(note("앱별 알림은 아래 앱 목록의 스위치로 켜고 꺼요. 여기서는 전체 알림과 통화 알림의 기기 설정(소리·진동·잠금화면)을 열어요."))
        notiBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(notiBox)
        renderNoti()

        root.addView(section("화면"))
        root.addView(Switch(this).apply {
            text = "각 앱 오른쪽 아래에 설정 아이콘 표시"
            textSize = 15f
            isChecked = Site.floatingOn(this@SettingsActivity)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnCheckedChangeListener { _, v -> Site.setFloating(this@SettingsActivity, v); SettingsFab.sync(this@SettingsActivity) }
        })

        root.addView(section("업체"))
        root.addView(Button(this).apply {
            text = "업체 변경"
            setOnClickListener {
                Site.clear(this@SettingsActivity)
                startActivity(Intent(this@SettingsActivity, ConnectActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            }
        }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(16), 0, 0, dp(24)) })
        Shortcuts.refresh(this)
    }

    private fun renderRows() {
        list.removeAllViews()
        radios.clear()
        val def = Site.defaultApp(this)
        val ok = usable
        val eff = if (def != "zbd" && ok != null && def !in ok) "zbd" else def
        for (k in listOf("zbd", "chat", "talk", "mail", "office", "photo")) {
            val name = Shortcuts.labels[k]?.first ?: k
            val off = k != "zbd" && ok != null && k !in ok
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(0xFFFFFFFF.toInt())
                setPadding(dp(12), dp(4), dp(8), dp(4))
            }
            val rb = RadioButton(this).apply {
                text = name + when { k == "zbd" -> ""; ok == null -> "  (확인 중)"; off -> "  (사용 안 함)"; else -> "" }
                textSize = 16f
                if (off) setTextColor(0xFF9AA8A6.toInt())
                isChecked = k == eff
                setOnClickListener { if (guard(k)) pick(k) else radios.forEach { (key, r) -> r.isChecked = key == eff } }
            }
            radios[k] = rb
            row.addView(rb, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Switch(this).apply {
                isChecked = Push.appOn(this@SettingsActivity, k)
                setOnCheckedChangeListener { _, v -> Push.setAppOn(this@SettingsActivity, k, v) }
            }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(4) })
            row.addView(small("열기") { if (guard(k)) openApp(k) })
            row.addView(small("홈에 추가") { if (guard(k)) pin(k) })
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(1) })
        }
    }

    /** 이 업체가 쓰는 앱이 아니면 알려 준다 */
    private fun guard(k: String): Boolean {
        if (k == "zbd") return true
        val ok = usable
        if (ok == null) { Toast.makeText(this, "앱 사용 여부를 확인하는 중이에요. 잠시 뒤 다시 눌러 주세요", Toast.LENGTH_SHORT).show(); return false }
        if (k in ok) return true
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("사용 중이 아닌 앱")
            .setMessage("연결된 업체(${Site.host(this)?.substringAfter('.') ?: ""})는 「${Shortcuts.labels[k]?.first ?: k}」 앱을 사용하고 있지 않아요.")
            .setPositiveButton("확인", null)
            .show()
        return false
    }

    private fun pick(k: String) {
        Site.setDefaultApp(this, k)
        radios.forEach { (key, r) -> r.isChecked = key == k }
        Toast.makeText(this, (Shortcuts.labels[k]?.first ?: k) + " 을(를) 기본 앱으로", Toast.LENGTH_SHORT).show()
    }

    private fun openApp(k: String) {
        if (k == "zbd") startActivity(Intent(this, MainActivity::class.java).putExtra("stay", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        else MessengerActivity.openApp(this, k, null)
    }

    /** 앱 하나를 홈 화면 아이콘으로 */
    private fun pin(k: String) {
        val sm = getSystemService(ShortcutManager::class.java)
        if (sm == null || !sm.isRequestPinShortcutSupported) { Toast.makeText(this, "이 런처는 홈 화면 추가를 지원하지 않아요", Toast.LENGTH_SHORT).show(); return }
        val (s, l) = Shortcuts.labels[k] ?: (k to k)
        val intent = if (k == "zbd") Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("stay", true)
        else Intent(Intent.ACTION_VIEW, Uri.parse("zbdapp://$k")).setClassName(this, "kr.zbd.android.MessengerActivity")
        val icon = Shortcuts.icons[k]?.let { android.graphics.drawable.Icon.createWithResource(this, it) }
            ?: android.graphics.drawable.Icon.createWithResource(this, applicationInfo.icon)
        val info = ShortcutInfo.Builder(this, "pin_${k}_${System.currentTimeMillis()}").setShortLabel(s).setLongLabel(l).setIcon(icon).setIntent(intent).build()
        // 런처가 실제로 추가했을 때만 오는 신호 — 안 오면 런처가 요청을 삼킨 것
        val action = "kr.zbd.android.PIN_DONE"
        var done = false
        val rcv = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, i: Intent?) {
                done = true
                Toast.makeText(this@SettingsActivity, "홈 화면에 추가했어요", Toast.LENGTH_SHORT).show()
                try { unregisterReceiver(this) } catch (_: Exception) {}
            }
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(rcv, android.content.IntentFilter(action), RECEIVER_NOT_EXPORTED)
            else registerReceiver(rcv, android.content.IntentFilter(action))
        } catch (_: Exception) {}
        val cb = android.app.PendingIntent.getBroadcast(this, 0, Intent(action).setPackage(packageName), android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE)
        val ok = try { sm.requestPinShortcut(info, cb.intentSender) } catch (e: Exception) { false }
        if (!ok) { Toast.makeText(this, "홈 화면 추가를 시작하지 못했어요. 다시 눌러 주세요", Toast.LENGTH_SHORT).show(); try { unregisterReceiver(rcv) } catch (_: Exception) {}; return }
        // 추가 창이 안 떴거나 허용하지 않았으면 안내(허용 중이면 신호가 와서 안 뜸)
        list.postDelayed({
            if (!done && !isFinishing) Toast.makeText(this, "추가 창이 안 보이면 런처가 막은 거예요. 앱 아이콘을 길게 눌러 위젯/바로가기에서 추가하거나 설정 > 앱 > 홈 화면 바로가기 권한을 확인해 주세요", Toast.LENGTH_LONG).show()
        }, 6000)
    }

    private fun title(t: String) = TextView(this).apply { text = t; textSize = 24f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFF173B37.toInt()); setPadding(dp(16), dp(20), dp(16), dp(4)) }
    private var notiBox: LinearLayout? = null
    override fun onResume() { super.onResume(); renderNoti() }

    private fun renderNoti() {
        val box = notiBox ?: return
        box.removeAllViews()
        val nm = getSystemService(android.app.NotificationManager::class.java)
        val master = nm.areNotificationsEnabled()
        fun row(name: String, desc: String, on: Boolean, open: () -> Unit) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(10)); isClickable = true; setOnClickListener { open() } }
            r.addView(TextView(this).apply { text = name + "  ·  " + (if (on) "켜짐" else "꺼짐"); textSize = 16f; setTextColor(if (on) 0xFF111111.toInt() else 0xFF9AA5A3.toInt()) })
            r.addView(TextView(this).apply { text = desc; textSize = 12f; setTextColor(0xFF6B7775.toInt()) })
            box.addView(r)
        }
        row("전체 알림", if (master) "이 앱의 알림 허용 상태 — 누르면 기기 알림 설정" else "꺼져 있어요 — 눌러서 허용해 주세요", master) {
            startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
        }
        val chans = listOf(
            Triple(Push.CH_CALL, "통화", "음성·영상 통화 알림")
        )
        for ((id, name, desc) in chans) {
            val on = master && (android.os.Build.VERSION.SDK_INT < 26 || (nm.getNotificationChannel(id)?.importance ?: 0) != android.app.NotificationManager.IMPORTANCE_NONE)
            row(name, desc, on) {
                startActivity(Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, id))
            }
        }
    }

    private fun section(t: String) = TextView(this).apply { text = t; textSize = 14f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFF4F6F6B.toInt()); setPadding(dp(16), dp(20), dp(16), dp(6)) }
    private fun note(t: String) = TextView(this).apply { text = t; textSize = 13f; setTextColor(0xFF7A8F8C.toInt()); setPadding(dp(16), dp(2), dp(16), dp(6)) }
    private fun small(t: String, f: () -> Unit) = Button(this, null, android.R.attr.borderlessButtonStyle).apply { text = t; textSize = 13f; setOnClickListener { f() } }
}
