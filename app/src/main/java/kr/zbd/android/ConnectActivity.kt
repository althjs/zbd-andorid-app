package kr.zbd.android

import androidx.activity.enableEdgeToEdge
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener

/**
 * 업체 연결 — 설치 뒤 업체 정보를 받는 방법 세 가지:
 *  ① 딥링크 zbdchat://connect?host=업체주소[&app=chat] · https://zbd.kr/app/c?host=업체주소
 *  ② 플레이스토어 설치 레퍼러(…&referrer=host%3D업체주소)
 *  ③ 직접 입력
 * 이미 연결돼 있으면 바로 메신저로 간다(딥링크가 오면 그 업체로 바꾼다).
 */
class ConnectActivity : AppCompatActivity() {
    private lateinit var input: EditText
    private lateinit var msg: TextView
    private lateinit var btn: Button

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        buildUi()
        route(intent)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        route(i)
    }

    private fun route(i: Intent) {
        val given = i.data?.getQueryParameter("host")
        if (given != null) {
            connect(given, i.data?.getQueryParameter("app"))
            return
        }
        if (Site.host(this) != null) {
            openMain()
            return
        }
        // 첫 실행 — 플레이스토어 설치 레퍼러에 업체가 있으면 자동 연결
        try {
            val cl = InstallReferrerClient.newBuilder(this).build()
            cl.startConnection(object : InstallReferrerStateListener {
                override fun onInstallReferrerSetupFinished(code: Int) {
                    try {
                        if (code == InstallReferrerClient.InstallReferrerResponse.OK) {
                            val ref = cl.installReferrer.installReferrer ?: ""
                            val host = android.net.Uri.parse("x://r?$ref").getQueryParameter("host")
                            val app = android.net.Uri.parse("x://r?$ref").getQueryParameter("app")
                            if (!host.isNullOrBlank()) runOnUiThread { connect(host, app) }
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

    /** app = 아이콘을 눌렀을 때 먼저 열 앱(chat·mail·office·photo·talk). 링크가 안 주면 chat(관리자 메신저) */
    private fun connect(raw: String, app: String? = null) {
        val host = Site.normalize(raw)
        if (host == null) {
            msg.text = "업체 주소 모양이 맞지 않아요"
            return
        }
        input.setText(host.removePrefix("chat."))
        btn.isEnabled = false
        msg.setTextColor(Color.parseColor("#B7D3CF"))
        msg.text = "$host 확인 중…"
        Thread {
            val ok = Site.verify(host)
            runOnUiThread {
                btn.isEnabled = true
                if (ok) {
                    Site.save(this, host)
                    Site.setDefaultApp(this, app?.takeIf { it in Site.apps } ?: "chat")
                    openMain()
                } else {
                    msg.setTextColor(Color.parseColor("#FFB4AB"))
                    msg.text = "즈비드 메신저를 찾을 수 없어요 — 업체 주소를 다시 확인해 주세요 ($host)"
                }
            }
        }.start()
    }

    private fun openMain() {
        startActivity(Intent(this, MessengerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    private fun buildUi() {
        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#173B37"))
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "즈비드 메신저"
            textSize = 26f
            setTextColor(Color.WHITE)
        })
        root.addView(TextView(this).apply {
            text = "업체 관리자 메신저 주소(도메인)를 입력하세요.\n예: zbd.kr · 72.zbd.co.kr · mycompany.com"
            textSize = 14f
            setTextColor(Color.parseColor("#B7D3CF"))
            setPadding(0, pad / 2, 0, pad / 2)
        })
        input = EditText(this).apply {
            hint = "업체 주소"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7FA8A2"))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSingleLine()
            setOnEditorActionListener { _, _, _ -> connect(text.toString()); true }
        }
        root.addView(input)
        btn = Button(this).apply {
            text = "연결"
            setOnClickListener { connect(input.text.toString()) }
        }
        root.addView(btn)
        msg = TextView(this).apply {
            textSize = 13f
            setPadding(0, pad / 2, 0, 0)
        }
        root.addView(msg)
        setContentView(root)
        // 상태 표시줄·내비게이션 막대·키보드와 겹치지 않게 처음 여백에 인셋을 더한다
        val l0 = root.paddingLeft; val t0 = root.paddingTop; val r0 = root.paddingRight; val b0 = root.paddingBottom
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, w ->
            val i = w.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout() or
                    androidx.core.view.WindowInsetsCompat.Type.ime()
            )
            v.setPadding(l0 + i.left, t0 + i.top, r0 + i.right, b0 + i.bottom)
            androidx.core.view.WindowInsetsCompat.CONSUMED
        }
    }
}
