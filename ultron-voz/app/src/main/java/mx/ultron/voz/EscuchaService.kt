package mx.ultron.voz

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Modo segundo plano: escucha permanente con la notificación chiquita "ULTRON activo".
 * Sigue con la pantalla apagada o la app cerrada.
 * Solo reacciona a "Ultron". Lo demás se ignora: no se guarda ni se manda a ninguna API.
 */
class EscuchaService : Service() {

    companion object {
        var instancia: EscuchaService? = null
            private set
        private const val CANAL = "activo"
        private const val NOTI_ID = 7
        private const val ACCION_APAGAR = "mx.ultron.voz.APAGAR"
        private val DESPERTAR = Regex("\\b(ultron|ultra|ultro|altron|hultron)\\b[\\s,.:]*(.*)")
        private val DESPERTAR_ORIGINAL = Regex("(?i)^.*?\\b(ultr[oó]n|ultra|ultro|altr[oó]n|hultr[oó]n)\\b[\\s,.:]*")

        /**
         * Desde la app visible siempre funciona. Desde atrás (al prender el cel) Android 14+ no deja
         * prender el micrófono: entonces deja una notificación para tocarla y activarlo.
         */
        fun iniciar(ctx: Context, desdeAtras: Boolean = false) {
            if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
            try { ctx.startForegroundService(Intent(ctx, EscuchaService::class.java)) }
            catch (_: Exception) { if (desdeAtras) pedirToque(ctx) }
        }

        fun pedirToque(ctx: Context) {
            val pi = PendingIntent.getForegroundService(ctx, 3, Intent(ctx, EscuchaService::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            Sistema.notificar(ctx, "ULTRON listo", "Toca aquí para activar la escucha.", pi, id = 8)
        }

        fun detener(ctx: Context) { ctx.stopService(Intent(ctx, EscuchaService::class.java)) }
    }

    private val h = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    private var vivo = false
    private var pausado = false
    private var usuarioHablando = false
    private val escucharR = Runnable { escuchar() }
    private val oyenteVoz: (Boolean) -> Unit = { habla -> if (habla) detenerMic() else reiniciar(300) }

    // ================= Ciclo de vida =================
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Ajustes.init(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "ULTRON activo", NotificationManager.IMPORTANCE_MIN))
        nm.deleteNotificationChannel("escucha")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACCION_APAGAR) {
            Ajustes.segundoPlano = false
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(NOTI_ID, notificacion(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(NOTI_ID, notificacion())
        } catch (e: Exception) {
            // Android 14+: iniciado desde atrás sin tocar nada. Pide un toque en la notificación.
            pedirToque(this)
            stopSelf(); return START_NOT_STICKY
        }
        getSystemService(NotificationManager::class.java).cancel(8)
        if (!vivo) {
            vivo = true
            instancia = this
            Voz.oyente(oyenteVoz)
            if (Ajustes.escuchaActiva) h.postDelayed({ Voz.decir("Ultron en línea.") }, 800)
            reiniciar(1200)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        vivo = false
        Voz.quitarOyente(oyenteVoz)
        h.removeCallbacksAndMessages(null)
        sr?.destroy(); sr = null
        if (instancia === this) instancia = null
        super.onDestroy()
    }

    private fun notificacion(): Notification {
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val apagar = PendingIntent.getService(this, 1, Intent(this, EscuchaService::class.java).setAction(ACCION_APAGAR),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val despierto = Ajustes.escuchaActiva
        @Suppress("DEPRECATION")
        return Notification.Builder(this, CANAL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(if (despierto) "ULTRON activo" else "ULTRON dormido")
            .setContentText(if (despierto) "Di \"Ultron\" y tu comando" else "Di \"Ultron, despierta\"")
            .setOngoing(true)
            .setContentIntent(abrir)
            .addAction(Notification.Action.Builder(null, "APAGAR", apagar).build())
            .build()
    }

    /** "duérmete" / "despierta": cambia el texto de la notificación */
    fun actualizarEscucha() {
        getSystemService(NotificationManager::class.java).notify(NOTI_ID, notificacion())
        reiniciar(500)
    }

    /** El micrófono del chat o la grabación de voz lo piden prestado */
    fun pausar() { pausado = true; detenerMic() }
    fun reanudar() { pausado = false; reiniciar(500) }

    /** ¿Empezaste a hablar y todavía no llega el resultado? (para no cortar la confirmación) */
    fun oyendoAlgo() = usuarioHablando

    // ================= Escuchar =================
    private fun puedeEscuchar() = vivo && !pausado && !Voz.hablando

    private fun detenerMic() {
        h.removeCallbacks(escucharR)
        usuarioHablando = false
        sr?.cancel()
    }

    private fun reiniciar(ms: Long) {
        h.removeCallbacks(escucharR)
        if (puedeEscuchar()) h.postDelayed(escucharR, ms)
    }

    private fun escuchar() {
        if (!puedeEscuchar()) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { reiniciar(5000); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { reiniciar(10000); return }
        val rec = sr ?: SpeechRecognizer.createSpeechRecognizer(this).also { nuevo ->
            nuevo.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() { usuarioHablando = true }
                override fun onRmsChanged(r: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(r: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
                override fun onError(e: Int) {
                    usuarioHablando = false
                    val espera = when (e) {
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> { sr?.destroy(); sr = null; 1000L }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 5000L
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 3000L
                        else -> 250L
                    }
                    reiniciar(espera)
                }
                override fun onResults(r: Bundle?) {
                    usuarioHablando = false
                    val lista = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!lista.isNullOrEmpty()) procesar(lista)
                    reiniciar(200)
                }
            })
            sr = nuevo
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        try { rec.startListening(i) } catch (e: Exception) { reiniciar(1000) }
    }

    private fun procesar(alternativas: List<String>) {
        // 1) ¿Esperaba un "sí" o "no", o el comando después de "A sus órdenes"? Va sin la palabra Ultron.
        if (Comandos.esperandoRespuesta()) {
            val alt = alternativas.firstOrNull { DESPERTAR.find(normalizar(it)) == null } ?: alternativas[0]
            Comandos.procesar(this, alt.replaceFirst(DESPERTAR_ORIGINAL, "").trim().ifEmpty { alt }, porVoz = true)
            return
        }
        // 2) Solo reacciona a "Ultron"
        for (alt in alternativas) {
            val m = DESPERTAR.find(normalizar(alt)) ?: continue
            val comando = m.groupValues[2].trim()
            if (!Ajustes.escuchaActiva) {
                // Dormido: solo "Ultron, despierta"
                if (Regex("^(despierta|despiertate|enciendete|prendete|activate)\\b.*").matches(comando))
                    Comandos.procesar(this, comando, porVoz = true)
                return
            }
            if (comando.isEmpty()) Comandos.esperarComando()
            else Comandos.procesar(this, alt.replaceFirst(DESPERTAR_ORIGINAL, "").trim(), porVoz = true)
            return
        }
        // 3) Lo demás se ignora
    }
}
