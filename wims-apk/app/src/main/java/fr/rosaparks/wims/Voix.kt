package fr.rosaparks.wims

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.util.Locale

/**
 * La WebView d'Android n'a pas de synthèse vocale (window.speechSynthesis n'existe pas),
 * contrairement à Firefox ou Chrome : les boutons « Écouter » des exercices restaient
 * absents ou muets. Cette classe fournit la même fonction avec la voix du téléphone.
 */
class Voix(context: Context, private val origine: String) {

    private var web: WebView? = null
    private var prete = false
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { etat ->
            prete = etat == TextToSpeech.SUCCESS
            tts?.setLanguage(Locale.FRANCE)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) = finie(id, false)

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = finie(id, true)
            })
        }
    }

    /** À appeler avant le premier chargement de page. */
    fun brancher(wv: WebView) {
        web = wv
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        wv.addJavascriptInterface(this, "AndroidVoix")
        WebViewCompat.addDocumentStartJavaScript(wv, SCRIPT, setOf(origine))
    }

    @JavascriptInterface
    fun dire(id: String, texte: String, vitesse: Double) {
        if (!prete) {
            finie(id, true)
            return
        }
        tts?.setSpeechRate(vitesse.toFloat())
        if (tts?.speak(texte, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) finie(id, true)
    }

    @JavascriptInterface
    fun stop() {
        tts?.stop()
    }

    fun fermer() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        web = null
    }

    private fun finie(id: String?, erreur: Boolean) {
        val cle = JSONObject.quote(id ?: return)
        val wv = web ?: return
        wv.post { wv.evaluateJavascript("window.__voixFinie&&window.__voixFinie($cle,$erreur)", null) }
    }

    private companion object {
        // Imite la partie de l'API du navigateur utilisée par les exercices.
        const val SCRIPT = """
(function(){
  if(window.speechSynthesis||!window.AndroidVoix){return;}
  var pont=window.AndroidVoix,attente={},n=0;
  window.SpeechSynthesisUtterance=function(t){this.text=t||'';this.lang='fr-FR';this.rate=1;this.voice=null;this.onend=null;this.onerror=null;};
  window.__voixFinie=function(id,erreur){
    var u=attente[id];delete attente[id];if(!u){return;}
    var f=erreur?u.onerror:u.onend;if(f){f.call(u,{utterance:u});}
  };
  window.speechSynthesis={
    speak:function(u){n++;var id='u'+n;attente[id]=u;pont.dire(id,String(u.text),Number(u.rate)||1);},
    cancel:function(){attente={};pont.stop();},
    getVoices:function(){return [];},
    pause:function(){},
    resume:function(){}
  };
})();
"""
    }
}
