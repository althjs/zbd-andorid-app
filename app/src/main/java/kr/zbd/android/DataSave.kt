package kr.zbd.android

import android.app.Activity
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.File
import java.io.IOException
import java.net.URLDecoder

/**
 * 웹 화면의 내려받기 전부 — 두 화면(MainActivity·MessengerActivity)이 같이 쓴다.
 * - http(s) = DownloadManager(로그인 쿠키·한글 파일 이름 포함)
 * - data:·blob: = DownloadManager 가 못 받는다(그대로 넘기면 앱이 꺼진다) → 화면에 넣은 스크립트가 내용을 읽어 saveData 로 건넨다
 */
object DataSave {
    private const val MAX = 80 * 1024 * 1024

    /** 모든 화면·앱 창(iframe)에 먼저 넣는다. window.__zbdSave = 앱이 맡았다는 표시(사이트의 같은 처리가 두 번 저장하지 않게) */
    private const val HOOK = """(function(){
if(window.__zbdSave||!window.ZbdApp||!window.ZbdApp.saveData)return;window.__zbdSave=1;
function take(a){var u=String(a.href||'');var d=u.indexOf('data:')===0;
if(!a.hasAttribute('download')||(!d&&u.indexOf('blob:')!==0))return false;
var n=a.getAttribute('download')||'';if(d){ZbdApp.saveData(u,n);return true}
var x=new XMLHttpRequest();x.open('GET',u);x.responseType='blob';
x.onload=function(){var r=new FileReader();r.onload=function(){ZbdApp.saveData(String(r.result),n)};r.onerror=function(){ZbdApp.saveData('',n)};r.readAsDataURL(x.response)};
x.onerror=function(){ZbdApp.saveData('',n)};x.send();return true}
window.addEventListener('click',function(e){var a=e.target&&e.target.closest?e.target.closest('a[download]'):null;
if(a&&take(a))e.preventDefault()},true);
var c=HTMLAnchorElement.prototype.click;
HTMLAnchorElement.prototype.click=function(){if(!this.isConnected&&take(this))return;return c.call(this)};
})()"""

    fun attach(a: Activity, web: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try { WebViewCompat.addDocumentStartJavaScript(web, HOOK, setOf("*")) } catch (e: Exception) { Log.e("DataSave", "스크립트 넣기 실패", e) }
        }
        web.setDownloadListener { url, ua, cd, mime, _ ->
            when {
                url.startsWith("data:") -> save(a, url, null)
                url.startsWith("http://") || url.startsWith("https://") -> http(a, url, ua, cd, mime)
                else -> toast(a, "이 파일은 저장하지 못했습니다.")
            }
        }
    }

    private fun toast(a: Activity, s: String) = Toast.makeText(a, s, Toast.LENGTH_SHORT).show()

    private fun http(a: Activity, url: String, ua: String?, cd: String?, mime: String?) {
        try {
            val name = clean(cdName(cd) ?: URLUtil.guessFileName(url, cd, mime))
            val rq = DownloadManager.Request(Uri.parse(url))
                .setMimeType(mime)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            CookieManager.getInstance().getCookie(url)?.let { rq.addRequestHeader("Cookie", it) }
            ua?.let { rq.addRequestHeader("User-Agent", it) }
            (a.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(rq)
            toast(a, "다운로드를 시작합니다: $name")
        } catch (e: Exception) {
            Log.e("DataSave", "내려받기 실패", e)
            try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) { toast(a, "내려받지 못했습니다.") }
        }
    }

    /** Content-Disposition 의 filename*=UTF-8''… — 안드로이드 기본 함수는 한글 이름을 못 읽는 판이 있다 */
    private fun cdName(cd: String?): String? {
        val m = Regex("filename\\*\\s*=\\s*UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(cd ?: "") ?: return null
        return try { URLDecoder.decode(m.groupValues[1].trim().trim('"').replace("+", "%2B"), "UTF-8") } catch (_: Exception) { null }
    }

    private fun clean(name: String) = name.map { if (it in "\\/:*?\"<>|" || it < ' ') '_' else it }.joinToString("").trim().trimStart('.').take(120)

    fun save(a: Activity, dataUrl: String, name: String?) {
        Thread {
            val msg = try {
                write(a, dataUrl, name)
                "다운로드 폴더에 저장했습니다."
            } catch (e: Throwable) {
                Log.e("DataSave", "저장 실패", e)
                "저장하지 못했습니다."
            }
            a.runOnUiThread { Toast.makeText(a, msg, Toast.LENGTH_SHORT).show() }
        }.start()
    }

    private fun write(a: Activity, dataUrl: String, name: String?) {
        val comma = dataUrl.indexOf(',')
        if (!dataUrl.startsWith("data:") || comma < 0 || dataUrl.length > MAX) throw IOException("data 주소가 아니거나 너무 큼")
        val head = dataUrl.substring(5, comma)
        val mime = head.substringBefore(';').ifEmpty { "application/octet-stream" }
        val body = dataUrl.substring(comma + 1)
        val bytes = if (head.endsWith(";base64")) Base64.decode(body, Base64.DEFAULT) else URLDecoder.decode(body.replace("+", "%2B"), "UTF-8").toByteArray()
        val file = fileName(name, mime)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = a.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: throw IOException("저장 자리를 못 만듦")
            a.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IOException("파일을 못 엶")
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            dir.mkdirs()
            var f = File(dir, file)
            if (f.exists()) f = File(dir, "${System.currentTimeMillis()}_$file")
            f.writeBytes(bytes)
        }
    }

    private fun fileName(name: String?, mime: String): String {
        val n = clean(name ?: "")
        if (n.contains('.')) return n
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
        return (n.ifEmpty { "zbd_${System.currentTimeMillis()}" }) + ".$ext"
    }
}
