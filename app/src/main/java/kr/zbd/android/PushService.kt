package kr.zbd.android

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        Push.saveToken(this, token)
        MessengerActivity.current?.tokenChanged()
    }

    override fun onMessageReceived(m: RemoteMessage) {
        val raw = m.data["p"] ?: return
        Push.handle(this, raw, m.data["o"])
    }
}
