package kr.zbd.android

/** 지금 화면이 앞에 떠 있는지·무슨 주소인지 — 같은 화면을 보는 중이면 알림을 띄우지 않기 위해 */
object Foreground {
    @Volatile var visible = false
    @Volatile var url = ""
}
