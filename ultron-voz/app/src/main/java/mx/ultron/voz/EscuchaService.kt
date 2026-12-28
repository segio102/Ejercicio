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
import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.util.Log

/**
 * Modo segundo plano: escucha permanente con la notificación chiquita "ULTRON activo".
 * Sigue con la pantalla apagada o la app cerrada.
 * Solo reacciona a la palabra clave ("Oye ULTRON"). Lo demás se ignora: no se guarda ni se manda a ninguna API.
 *
 * "Solo responderme a mí" (Android 13+): ULTRON graba el micrófono él mismo, en memoria, y se lo pasa al
 * reconocedor. Con ese mismo audio compara tu huella de voz (MiVoz), todo en el cel. El audio se tira al terminar.
 */
class EscuchaService : Service() {

    companion object {
        var instancia: EscuchaService? = null
            private set
        private const val CANAL = "activo"
        private const val NOTI_ID = 7
        /** Red, su servidor, o falta el español en el cel (12 y 13, de Android 12) */
        private val SIN_OIDO = listOf(SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER, 11, 12, 13)
        private const val ACCION_APAGAR = "mx.ultron.voz.APAGAR"
        /** Picaste el widget del reactor cuando estaba muerto */
        const val ACCION_DESPERTAR = "mx.ultron.voz.DESPERTAR"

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
            Sistema.notificar(ctx, "ULTRON listo", "Toca aquí para activar la escucha.", pi, id = 8, siempre = true)
        }

        /** Doble toque en el widget: a dormir a la fuerza, aunque esté hablando */
        fun dormir() {
            Ajustes.escuchaActiva = false
            instancia?.let { it.h.removeCallbacks(it.saludoR); it.actualizarEscucha() }
            Voz.parar()
            Reactor.dormir()
        }

        fun detener(ctx: Context) { ctx.stopService(Intent(ctx, EscuchaService::class.java)) }
    }

    private val h = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    private var vivo = false
    private var pausado = false
    private var usuarioHablando = false
    /** Fallas seguidas por no tener internet ni español en el cel. A la 3a se dice en la notificación, una vez. */
    private var sinOir = 0
    private val sorda get() = sinOir >= 3
    private fun oye(si: Boolean) {
        val era = sorda
        sinOir = if (si) 0 else sinOir + 1
        if (era != sorda) getSystemService(NotificationManager::class.java).notify(NOTI_ID, notificacion())
    }
    private val escucharR = Runnable { escuchar() }
    private val saludoR = Runnable { Voz.decir("Sistemas en línea, ${Ajustes.yo}") }
    private val oyenteVoz: (Boolean) -> Unit = { habla -> if (habla) detenerMic() else reiniciar(300) }

    // ===== Audio propio para verificar la voz (solo en memoria) =====
    @Volatile private var grabando = false
    private var grabador: Thread? = null
    private val audio = ShortArray(MiVoz.RATE * 12)
    @Volatile private var nAudio = 0
    @Volatile private var hablaDetectada = false
    @Volatile private var ultimoAudio: Pair<ShortArray, Int>? = null
    private var conAudioPropio = false
    private var fallasAudioPropio = 0

    /** ¿Verificar la voz en esta sesión? */
    private fun verificarVoz() = Ajustes.soloYo && MiVoz.entrenada() && Build.VERSION.SDK_INT >= 33 && !Ajustes.audioPropioNoJala

    // ================= Ciclo de vida =================
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Ajustes.init(this)
        Hogar.servicio(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "ULTRON activo", NotificationManager.IMPORTANCE_MIN))
        nm.deleteNotificationChannel("escucha")
        Reactor.iniciar(this)
        registerReceiver(bateria, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    // ===== Ahorro de batería: pregunta en 15%, 10% y 5%. Nunca apaga sin tu "sí". =====
    private var ultimoAviso = 101
    private val bateria = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val nivel = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val escala = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            val cargando = i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
            if (nivel < 0 || escala <= 0) return
            val pct = nivel * 100 / escala
            if (cargando || pct > 20) { ultimoAviso = 101; return }
            val umbral = listOf(15, 10, 5).firstOrNull { pct <= it && it < ultimoAviso } ?: return
            if (pct > umbral) return
            ultimoAviso = listOf(15, 10, 5).filter { pct <= it }.minOrNull() ?: umbral
            Sistema.notificar(c, "🔋 Te queda $pct% de batería", "Dile a ULTRON \"sí\" para desactivar la escucha y ahorrar energía (alarmas y Anti-Robo siguen).")
            Comandos.preguntarBateria(c, pct)
        }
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
        val despertar = intent?.action == ACCION_DESPERTAR && !Ajustes.bloqueado
        // Segundo toque antes de que el widget cambiara: es un doble clic
        if (despertar && Reactor.recienPicado()) dormir()
        else if (despertar) {
            Ajustes.segundoPlano = true
            Ajustes.escuchaActiva = true
            getSystemService(NotificationManager::class.java).notify(NOTI_ID, notificacion())
            Reactor.despertar()
            h.removeCallbacks(saludoR); h.postDelayed(saludoR, Reactor.PRENDER_MS + 200)
        }
        if (!vivo) {
            vivo = true
            instancia = this
            Voz.oyente(oyenteVoz)
            // Si ya está diciendo otra cosa, no se encima
            if (Ajustes.escuchaActiva && !despertar) h.postDelayed({
                if (!Voz.hablando && !Platica.activa) Voz.decir("Ultron en línea.")
            }, 800)
            reiniciar(1200)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try { unregisterReceiver(bateria) } catch (_: Exception) { }
        vivo = false
        Voz.quitarOyente(oyenteVoz)
        h.removeCallbacksAndMessages(null)
        sr?.destroy(); sr = null
        if (instancia === this) instancia = null
        Reactor.apagar()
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
            .setContentTitle(if (sorda) "Sin internet no te oigo. Escríbeme." else if (despierto) "🟢 ULTRON escuchando \"${Ajustes.palabraClave}\"" else "ULTRON en reposo")
            .setContentText(if (sorda) "Cuando regrese te vuelvo a oír" else if (despierto) (if (verificarVoz()) "Solo responde a tu voz" else "Di \"${Ajustes.palabraClave}\" y tu comando")
                else "Di \"${Ajustes.palabraClave}, despierta\"")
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
    private fun puedeEscuchar() = vivo && !pausado && !Voz.hablando && !Platica.activa      // en "Hablar con Ultron" el micrófono es de la plática

    private fun detenerMic() {
        h.removeCallbacks(escucharR)
        usuarioHablando = false
        grabando = false
        Reactor.silencio()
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
                override fun onBeginningOfSpeech() { usuarioHablando = true; Reactor.voz() }
                override fun onRmsChanged(r: Float) { if (!conAudioPropio) Reactor.volumen((r + 2f) / 12f) }   // Android da de -2 a 10 dB
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { Reactor.silencio() }
                override fun onPartialResults(r: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
                override fun onError(e: Int) {
                    usuarioHablando = false
                    Reactor.silencio()
                    grabando = false
                    val sordo = Oido.fallo(e)
                    if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) oye(true)
                    else if (e in SIN_OIDO) oye(hayInternet())
                    if (conAudioPropio && !sordo) revisarAudioPropio(e)
                    if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) { sr?.destroy(); sr = null }      // también sorda: si no, se queda ocupado
                    val espera = if (sorda) 10_000L else when (e) {      // sin internet no gasta pila insistiendo
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1000L
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 5000L
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 3000L
                        else -> 250L
                    }
                    reiniciar(espera)
                }
                override fun onResults(r: Bundle?) {
                    usuarioHablando = false
                    Reactor.silencio()
                    grabando = false
                    if (conAudioPropio) { fallasAudioPropio = 0; try { grabador?.join(500) } catch (_: Exception) { } }
                    val lista = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    Oido.bien(); oye(true); Comandos.oyo(r)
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
        Oido.preparar(i)
        conAudioPropio = verificarVoz()
        ultimoAudio = null
        if (conAudioPropio && Build.VERSION.SDK_INT >= 33) {
            // ULTRON graba y le pasa el audio al reconocedor por un tubo; así también puede medir tu voz
            val tubo = try { ParcelFileDescriptor.createPipe() } catch (_: Exception) { null }
            if (tubo != null) {
                i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, tubo[0])
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, MiVoz.RATE)
                try { rec.startListening(i) } catch (e: Exception) { tubo[1].close(); tubo[0].close(); reiniciar(1000); return }
                try { tubo[0].close() } catch (_: Exception) { }
                grabar(tubo[1])
                return
            }
            conAudioPropio = false
        }
        try { rec.startListening(i) } catch (e: Exception) { reiniciar(1000) }
    }

    /**
     * Graba del micrófono y lo manda al reconocedor. Termina solo: 1.2 s de silencio después de hablar,
     * 8 s sin que nadie hable, o 12 s en total. El audio queda en memoria para medir la voz y luego se tira.
     */
    @SuppressLint("MissingPermission")
    private fun grabar(salida: ParcelFileDescriptor) {
        grabando = true
        nAudio = 0
        hablaDetectada = false
        grabador = Thread {
            val min = AudioRecord.getMinBufferSize(MiVoz.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            var ar: AudioRecord? = null
            val out = ParcelFileDescriptor.AutoCloseOutputStream(salida)
            try {
                ar = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, MiVoz.RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192))
                ar.startRecording()
                val buf = ShortArray(512)
                val bytes = ByteArray(1024)
                var piso = 300.0
                var silencio = 0
                var sinVoz = 0
                var total = 0
                val trozoMs = 512 * 1000 / MiVoz.RATE
                while (grabando) {
                    val r = ar.read(buf, 0, buf.size)
                    if (r <= 0) break
                    for (k in 0 until r) { bytes[2 * k] = (buf[k].toInt() and 0xff).toByte(); bytes[2 * k + 1] = (buf[k].toInt() shr 8).toByte() }
                    out.write(bytes, 0, 2 * r)
                    val cabe = minOf(r, audio.size - nAudio)
                    if (cabe > 0) { System.arraycopy(buf, 0, audio, nAudio, cabe); nAudio += cabe }
                    // Detector de voz por volumen
                    var s = 0.0
                    for (k in 0 until r) { val v = buf[k].toDouble(); s += v * v }
                    val rms = Math.sqrt(s / r)
                    val voz = rms > maxOf(piso * 3, 400.0)
                    if (!voz) piso = piso * 0.95 + rms * 0.05
                    total += trozoMs
                    // El widget del reactor brilla con tu volumen (de 45 a 80 dB)
                    val fuerza = ((20 * Math.log10(rms + 1) - 45) / 35).toFloat()
                    if (voz && silencio == 0 && !hablaDetectada) h.post { if (grabando) Reactor.voz() }
                    h.post { if (grabando) Reactor.volumen(fuerza) }
                    if (voz) { hablaDetectada = true; silencio = 0; sinVoz = 0 }
                    else if (hablaDetectada) silencio += trozoMs else sinVoz += trozoMs
                    if ((hablaDetectada && silencio > 1200) || (!hablaDetectada && sinVoz > 8000) || total > 12000) break
                }
            } catch (e: Exception) { Log.e("ULTRON", "grabar", e) }
            finally {
                try { ar?.stop() } catch (_: Exception) { }
                ar?.release()
                try { out.close() } catch (_: Exception) { }   // fin del audio: el reconocedor ya contesta
                val n = nAudio
                if (n > 0) ultimoAudio = audio.copyOf(n) to n
            }
        }.also { it.start() }
    }

    /** Si este cel no acepta el audio de ULTRON, se regresa al modo normal y lo avisa en Ajustes */
    private fun revisarAudioPropio(e: Int) {
        val raro = e == SpeechRecognizer.ERROR_CLIENT || e == SpeechRecognizer.ERROR_AUDIO || e == SpeechRecognizer.ERROR_SERVER ||
            (Build.VERSION.SDK_INT >= 31 && (e == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || e == SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT))
        if (raro && hablaDetectada) fallasAudioPropio++ else if (!raro) fallasAudioPropio = 0
        if (fallasAudioPropio >= 3) {
            Log.w("ULTRON", "El reconocedor no acepta audio propio (error $e): sin verificación de voz")
            Ajustes.audioPropioNoJala = true
            fallasAudioPropio = 0
            actualizarEscucha()
        }
    }

    private fun procesar(alternativas: List<String>) {
        // El audio de esta frase se mide (si toca) y se tira
        val pcm = ultimoAudio
        ultimoAudio = null
        val verificar = conAudioPropio
        /** ¿Es la voz del dueño? Si no se puede verificar en este cel, deja pasar (modo palabra clave). */
        fun esElJefe(): Boolean {
            if (!verificar) return true
            val h = pcm?.let { MiVoz.huella(it.first, it.second) } ?: return false   // no se oyó bien la voz: no se arriesga
            val p = MiVoz.parecido(h)
            Log.d("ULTRON", "Parecido de voz: ${(p * 100).toInt()}%")
            if (p < MiVoz.UMBRAL) Historial.agregar("assistant", "Parecido de voz: ${(p * 100).toInt()}% (pide 75%). Si eres tú, vuelve a entrenar tu voz en Ajustes.", local = true)
            return p >= MiVoz.UMBRAL
        }
        fun rechazar() {
            val nombre = Ajustes.miNombre
            Comandos.responder(if (nombre.isNotEmpty()) "Voz no reconocida. Solo respondo a $nombre." else "Voz no reconocida.")
        }

        // 1) ¿Esperaba un "sí" o "no", o el comando después de "Oye ULTRON"? Va sin la palabra clave.
        if (Comandos.esperandoRespuesta()) {
            val alt = alternativas.firstOrNull { WakeWord.comando(normalizar(it)) == null } ?: alternativas[0]
            val cmd = WakeWord.comando(normalizar(alt))
            val texto = if (cmd == null) alt else WakeWord.comandoOriginal(alt, cmd).ifEmpty { alt }
            if (!esElJefe()) { if (cmd != null) rechazar(); return }   // alguien más contestó: se ignora
            Comandos.procesar(this, texto, porVoz = true)
            return
        }
        // 2) Solo reacciona a la palabra clave
        for (alt in alternativas) {
            val comando = WakeWord.comando(normalizar(alt)) ?: continue
            if (!esElJefe()) { rechazar(); return }
            if (!Ajustes.escuchaActiva) {
                // Dormido: solo "Oye ULTRON, despierta"
                if (Regex("^(despierta|despiertate|enciendete|prendete|activate)\\b.*").matches(comando))
                    Comandos.procesar(this, comando, porVoz = true)
                return
            }
            if (comando.isEmpty()) Comandos.esperarComando()
            else Comandos.procesar(this, WakeWord.comandoOriginal(alt, comando), porVoz = true)
            return
        }
        // 3) Lo demás se ignora: no se procesa ni se manda a ningún lado
    }
}
