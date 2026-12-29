package kr.zbd.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import android.webkit.JavascriptInterface
import org.json.JSONArray
import org.json.JSONObject

/**
 * 웹 화면이 부르는 앱 기능 — window.ZbdApp.
 * 업체 주소(저장된 chat.…)의 화면에서만 동작한다(다른 주소로 이동하면 모두 거절).
 */
class AppBridge(private val a: MessengerActivity) {
    private var rec: SpeechRecognizer? = null
    private var recId = 0

    private fun trusted(): Boolean = Site.isAppHost(a, a.currentHost())

    // ── 음성 읽기(기기 TTS — 서버·Google 을 쓰지 않아 요금이 없다) ──
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val ttsWait = mutableListOf<() -> Unit>()

    private fun ttsInit(run: () -> Unit) {
        if (ttsReady) { run(); return }
        ttsWait += run
        if (tts != null) return
        tts = TextToSpeech(a.applicationContext) { st ->
            if (st == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(u: String?) {}
                    override fun onDone(u: String?) { a.js("window.__zbdTTS&&window.__zbdTTS(${u ?: 0},'end')") }
                    @Deprecated("old") override fun onError(u: String?) { a.js("window.__zbdTTS&&window.__zbdTTS(${u ?: 0},'end')") }
                })
                val w = ttsWait.toList(); ttsWait.clear(); w.forEach { it() }
            } else { ttsWait.clear(); tts = null }
        }
    }

    @JavascriptInterface fun ttsSpeak(id: Int, text: String, lang: String, rate: Float, pitch: Float) {
        if (!trusted()) return
        a.runOnUiThread {
            ttsInit {
                val t = tts ?: return@ttsInit
                t.language = Locale.forLanguageTag(lang)
                t.setSpeechRate(rate.coerceIn(0.3f, 3f))
                t.setPitch(pitch.coerceIn(0.3f, 2f))
                t.speak(text, TextToSpeech.QUEUE_ADD, null, id.toString())
            }
        }
    }

    @JavascriptInterface fun ttsStop() { a.runOnUiThread { try { tts?.stop() } catch (_: Exception) {} } }

    @JavascriptInterface fun isApp(): Boolean = true
    @JavascriptInterface fun version(): String = BuildConfig.VERSION_NAME
    /** 웹 화면이 만든 파일 저장(스토어 앱의 「그림 저장」 등) */
    @JavascriptInterface fun saveData(dataUrl: String, name: String) = DataSave.save(a, dataUrl, name)

    // ── 푸시 ──
    @JavascriptInterface fun pushToken(): String = if (trusted()) Push.tokenWait(a) else ""
    @JavascriptInterface fun pushConfigured(): Boolean = Push.configured
    @JavascriptInterface fun notifyGranted(): Boolean = a.notifyGranted()
    @JavascriptInterface fun requestNotify() { if (trusted()) a.runOnUiThread { a.askNotify() } }

    // ── 업체 변경·바깥 주소 ──
    @JavascriptInterface fun changeSite() { if (trusted()) a.runOnUiThread { a.changeSite() } }
    @JavascriptInterface fun reload() { a.runOnUiThread { a.reloadPage() } }
    @JavascriptInterface fun openExternal(url: String) {
        if (trusted() && url.startsWith("http")) a.runOnUiThread { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    // ── 음성 입력(안드로이드 WebView 에는 SpeechRecognition 이 없어 앱이 대신) ──
    @JavascriptInterface fun speechAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(a)

    @JavascriptInterface fun speechStart(id: Int, lang: String) {
        if (!trusted()) return
        a.runOnUiThread {
            a.ensureMic { ok -> if (ok) begin(id, lang) else send(id, "error", JSONObject.quote("not-allowed")).also { send(id, "end", "null") } }
        }
    }

    @JavascriptInterface fun speechStop(id: Int) {
        a.runOnUiThread { if (id == recId) rec?.stopListening() }
    }

    private fun send(id: Int, ev: String, data: String) = a.js("window.__zbdSR&&window.__zbdSR($id,'$ev',$data)")

    private fun begin(id: Int, lang: String) {
        end()
        recId = id
        val r = SpeechRecognizer.createSpeechRecognizer(a)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) = send(id, "start", "null")
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: Bundle?) {}
            override fun onPartialResults(p: Bundle?) = results(id, p, false)
            override fun onResults(p: Bundle?) {
                results(id, p, true)
                finish(id)
            }
            override fun onError(e: Int) {
                val name = when (e) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> "aborted"
                    else -> "aborted"
                }
                send(id, "error", JSONObject.quote(name))
                finish(id)
            }
        })
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        )
    }

    private fun results(id: Int, p: Bundle?, final: Boolean) {
        val t = p?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
        send(id, "result", JSONArray().put(JSONObject().put("t", t).put("f", final)).toString())
    }

    private fun finish(id: Int) {
        if (id == recId) end()
        send(id, "end", "null")
    }

    fun end() {
        try { rec?.destroy() } catch (_: Exception) {}
        rec = null
    }

    companion object {
        /** 페이지가 열릴 때마다 넣는 스크립트 — 표준 SpeechRecognition 모양으로 앱 음성 인식을 연결 */
        /** 웹의 알림 켜기·설정 아이콘 숨김 — 알림은 앱 설정 화면에서 다룬다 */
        const val HIDE_BELL = """(function(){if(document.getElementById('zbd-hide-bell'))return;var s=document.createElement('style');s.id='zbd-hide-bell';s.textContent='[aria-label="알림 켜기"],[aria-label="알림 설정"]{display:none !important}';(document.head||document.documentElement).appendChild(s);})();"""
        const val SPEECH_SHIM = """(function(){
if(window.ZbdApp&&ZbdApp.ttsSpeak&&!window.speechSynthesis&&!window.__zbdTTSInit){window.__zbdTTSInit=1;var tl={},tn=0;
function U(t){this.text=t;this.lang='ko-KR';this.rate=1;this.pitch=1;this.volume=1;}
window.SpeechSynthesisUtterance=U;
window.speechSynthesis={speaking:false,getVoices:function(){return[];},addEventListener:function(){},removeEventListener:function(){},
speak:function(u){var i=++tn;tl[i]=u;ZbdApp.ttsSpeak(i,u.text,u.lang||'ko-KR',u.rate||1,u.pitch||1);},
cancel:function(){tl={};ZbdApp.ttsStop();},pause:function(){},resume:function(){}};
window.__zbdTTS=function(i,ev){var u=tl[i];if(!u)return;delete tl[i];u.onend&&u.onend({});};}
if(window.__zbdSRInit||!window.ZbdApp||!ZbdApp.speechAvailable())return;window.__zbdSRInit=1;
var live={},seq=0;
function SR(){this.lang='ko-KR';this.continuous=false;this.interimResults=false;this.maxAlternatives=1;this._id=0;}
SR.prototype.start=function(){if(this._id)return;this._id=++seq;live[this._id]=this;ZbdApp.speechStart(this._id,this.lang||'ko-KR');};
SR.prototype.stop=function(){if(this._id)ZbdApp.speechStop(this._id);};
SR.prototype.abort=SR.prototype.stop;
window.__zbdSR=function(id,ev,data){var r=live[id];if(!r)return;
if(ev==='result'){var res=data.map(function(x){var a=[{transcript:x.t,confidence:1}];a.isFinal=!!x.f;return a;});
if(!r.interimResults&&!res[0].isFinal)return;r.onresult&&r.onresult({results:res,resultIndex:0});}
else if(ev==='error'){r.onerror&&r.onerror({error:data});}
else if(ev==='start'){r.onstart&&r.onstart({});}
else if(ev==='end'){delete live[id];r._id=0;r.onend&&r.onend({});}};
window.SpeechRecognition=window.webkitSpeechRecognition=SR;
})();"""
    }
}

/** 즈비드 사이트(zbd.kr) 화면용 — 앱 푸시 등록만(사이트 주소의 화면에서만 값이 나온다) */
class UserAppBridge(private val a: MainActivity) {
    // ⚠ webView.url 은 UI 스레드에서만 읽힌다 — 여기(JavaBridge 스레드)서 읽으면 예외 → 늘 거절이라 연락처 초대·앱 푸시가 조용히 안 됐다(1.3.25 까지)
    private fun trusted(): Boolean {
        val h = a.pageHost
        return h == "zbd.kr" || h?.endsWith(".zbd.kr") == true
    }

    @JavascriptInterface fun isApp(): Boolean = true
    @JavascriptInterface fun version(): String = BuildConfig.VERSION_NAME
    /** 웹 화면이 만든 파일 저장(스토어 앱의 「그림 저장」 등) */
    @JavascriptInterface fun saveData(dataUrl: String, name: String) = DataSave.save(a, dataUrl, name)
    // ── 연락처로 초대(친구 초대 문자) ──
    @JavascriptInterface fun inviteContact(text: String) { if (trusted()) a.runOnUiThread { a.startInvite(text) } }
    /** 초대 링크로 설치했을 때 받은 코드(없으면 빈 값) */
    @JavascriptInterface fun inviteCode(): String = if (trusted()) (a.getSharedPreferences("zbd_invite", 0).getString("code", "") ?: "") else ""
    @JavascriptInterface fun inviteClear() { if (trusted()) a.getSharedPreferences("zbd_invite", 0).edit().remove("code").apply() }
    @JavascriptInterface fun pushToken(): String = if (trusted()) Push.tokenWait(a) else ""
    @JavascriptInterface fun pushConfigured(): Boolean = Push.configured
    @JavascriptInterface fun notifyGranted(): Boolean =
        android.os.Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(a, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    @JavascriptInterface fun requestNotify() {
        if (trusted() && !notifyGranted()) a.runOnUiThread { androidx.core.app.ActivityCompat.requestPermissions(a, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 9001) }
    }
}
