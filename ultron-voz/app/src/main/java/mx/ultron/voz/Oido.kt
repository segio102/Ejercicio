package mx.ultron.voz

import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * Para que tu voz tampoco salga del cel: le pide al reconocedor de Android que escuche SIN internet.
 * Si a tu cel le falta el español sin internet, usa el normal (si no, ULTRON se quedaría sordo).
 */
object Oido {
    /** El reconocedor sin internet no jaló en este cel. Se vuelve a probar cada que abres ULTRON. */
    var faltaPaquete = false
        private set
    private var fallas = 0

    private fun enElCel() = !faltaPaquete || !hayInternet()

    fun preparar(i: Intent): Intent = i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, enElCel())

    fun bien() { fallas = 0 }

    /** true = falló por escuchar sin internet: hay que intentar otra vez, ya con el normal */
    fun fallo(e: Int): Boolean {
        if (faltaPaquete || !hayInternet()) return false
        val sinPaquete = Build.VERSION.SDK_INT >= 31 && (e == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || e == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        val raro = e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT || e == SpeechRecognizer.ERROR_SERVER || e == SpeechRecognizer.ERROR_CLIENT
        if (raro) fallas++
        if (!sinPaquete && fallas < 2) return false
        Log.w("ULTRON", "Sin español sin internet en este celular (error $e)")
        faltaPaquete = true
        return true
    }
}
