package mx.ultron.voz

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Anti-Robo para TU PROPIO celular. Todo visible y con APIs oficiales de Android:
 * - PIN de ULTRON (4 a 6 dígitos) guardado como hash PBKDF2 con sal: nunca en texto plano.
 * - Pantalla "Celular protegido por ULTRON": PIN + tu voz ("Oye ULTRON soy yo").
 * - Se bloquea si cambian la SIM, o si mandas "ULTRON BLOQUEAR <PIN>" por SMS o WhatsApp desde otro cel.
 * - Sin PIN correcto, los comandos se ignoran sin contestar nada.
 * - Nada de fotos, nada escondido, no impide apagar, no borra datos (para eso: Encontrar mi dispositivo de Google).
 */
object AntiRobo {
    const val CANAL = "antirobo"
    private const val NOTI_BLOQUEO = 40
    private const val NOTI_ALARMA = 41
    const val ENCONTRAR = "https://www.google.com/android/find"
    private val h = Handler(Looper.getMainLooper())

    // ================= PIN =================
    fun pinValido(pin: String) = pin.matches(Regex("^\\d{4,6}$"))
    fun hayPin() = Ajustes.pinHash.isNotEmpty()

    private fun hash(pin: String, sal: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), sal, 20000, 256)).encoded

    fun guardarPin(pin: String) {
        val sal = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Ajustes.pinHash = Base64.encodeToString(sal, Base64.NO_WRAP) + ":" + Base64.encodeToString(hash(pin, sal), Base64.NO_WRAP)
    }

    fun pinCorrecto(pin: String): Boolean {
        val partes = Ajustes.pinHash.split(":")
        if (partes.size != 2 || !pinValido(pin)) return false
        return try {
            MessageDigest.isEqual(hash(pin, Base64.decode(partes[0], Base64.NO_WRAP)), Base64.decode(partes[1], Base64.NO_WRAP))
        } catch (_: Exception) { false }
    }

    // ================= SIM =================
    /** Huella de las SIM puestas. null = no se puede saber (falta permiso de Teléfono). */
    @SuppressLint("MissingPermission")
    fun huellaSim(ctx: Context): String? {
        if (ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            val l = ctx.getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList ?: emptyList()
            if (l.isEmpty()) "sin-sim"
            else l.map { "${it.subscriptionId}|${it.mccString ?: it.mcc}|${it.mncString ?: it.mnc}|${it.carrierName}" }.sorted().joinToString(";")
        } catch (e: Exception) { Log.e("ULTRON", "SIM", e); null }
    }

    /** Si la SIM es otra, bloquea. Se llama al prender el cel y cuando Android avisa que cambió la SIM. */
    fun revisarSim(ctx: Context) {
        if (!Ajustes.antiRobo || Ajustes.bloqueado) return
        val guardada = Ajustes.simHuella
        val ahora = huellaSim(ctx) ?: return
        if (guardada.isEmpty()) { Ajustes.simHuella = ahora; return }
        if (ahora != guardada) {
            registrar("SIM diferente detectada")
            bloquear(ctx, "Cambiaron la SIM de este celular.")
            avisarConfianza(ctx, "ULTRON: cambiaron la SIM de tu celular. Ya está bloqueado.", conUbicacion = true)
        }
    }

    // ================= Activar / bloquear =================
    fun activar(ctx: Context) {
        Ajustes.antiRobo = true
        huellaSim(ctx)?.let { Ajustes.simHuella = it }
        AntiRoboService.iniciar(ctx)
    }

    fun desactivar(ctx: Context) {
        Ajustes.antiRobo = false
        Ajustes.bloqueado = false
        pararAlarma(ctx)
        AntiRoboService.detener(ctx)
    }

    /** alarma = suena TU alarma en bucle hasta que pongas tu PIN o mandes tu frase de desbloqueo */
    fun bloquear(ctx: Context, motivo: String, alarma: Boolean = false) {
        prueba = false
        Ajustes.bloqueado = true
        NotificacionesService.borrar()   // bloqueado: nada de mensajes en memoria
        Ajustes.motivoBloqueo = motivo
        Ajustes.brilloMax = alarma
        AntiRoboService.iniciar(ctx)
        mostrarBloqueo(ctx)
        if (alarma) sonar(ctx, 0)
    }

    // ================= Frases propias (solo desde tu número de confianza) =================
    const val FRASE_BLOQUEO = "ULTRON BLOQUEAR"
    const val FRASE_DESBLOQUEO = "ULTRON DESBLOQUEAR"

    /** "Bloquea mi cel" → "BLOQUEA MI CEL" (mayúsculas, sin acentos ni signos) */
    fun limpiarFrase(t: String) = normalizar(t).uppercase(Locale.ROOT)

    fun fraseValida(f: String) = f.length in 6..40 && f.contains(Regex("[A-Z]"))

    /** ¿Lo mandó tu número de confianza? SMS: por número. WhatsApp: por el nombre con que lo tienes guardado. */
    fun esConfianza(numero: String?, nombreWhats: String?): Boolean {
        val conf = Contactos.numeroWhats(Ajustes.contactoConfianza).takeLast(10)
        if (conf.length < 10) return false
        if (numero != null) return Contactos.numeroWhats(numero).takeLast(10) == conf
        if (nombreWhats != null) return try { Contactos.buscar(nombreWhats).any { Contactos.numeroWhats(it.numero).takeLast(10) == conf } } catch (_: Exception) { false }
        return false
    }

    /** Aviso a tu número de confianza cuando se bloquea */
    fun alerta(ctx: Context, frase: String) {
        ubicacion(ctx) { loc ->
            val hora = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "MX")).format(Date())
            val maps = if (loc == null) "no disponible (GPS apagado o sin permiso)" else "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
            sms(ctx, Ajustes.contactoConfianza, "🚨 ALERTA ULTRON - ANTI ROBO\nSe activó el bloqueo con tu frase: $frase\n📍 Última ubicación de tu equipo: $maps\n🕐 Hora: $hora\nPara desbloquear manda: ${Ajustes.fraseDesbloqueo}")
        }
    }

    // ================= Pruebas =================
    @Volatile var prueba = false
        private set

    /** "ULTRON PROBAR BLOQUEO": 10 segundos y se quita solo */
    fun probarBloqueo(ctx: Context, seg: Int = 10) {
        bloquear(ctx, "Prueba de bloqueo: se quita solo en $seg segundos.")
        prueba = true
        registrar("Prueba de bloqueo ($seg s)")
        val c = ctx.applicationContext
        h.postDelayed({ if (prueba && Ajustes.bloqueado) { prueba = false; desbloquear(c) } }, seg * 1000L)
    }

    // ================= Tu alarma =================
    /** Tu audio (Ajustes > Elegir mi alarma) o la sirena de ULTRON */
    fun archivoAlarma(ctx: Context): java.io.File {
        val propia = java.io.File(ctx.filesDir, "alarma_personalizada.mp3")
        if (propia.length() > 0) return propia
        val sirena = java.io.File(ctx.filesDir, "alarma-ultron.wav")
        if (sirena.length() == 0L) crearSirena(sirena)
        return sirena
    }

    fun tieneAlarmaPropia(ctx: Context) = java.io.File(ctx.filesDir, "alarma_personalizada.mp3").length() > 0

    /** Sirena de ULTRON (sube y baja de tono), hecha en el cel: no hace falta descargar nada */
    private fun crearSirena(f: java.io.File) {
        val rate = 22050; val seg = 2; val n = rate * seg
        val pcm = java.nio.ByteBuffer.allocate(n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var fase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            val frec = 650 + 900 * (if (t < 0.5) t * 2 else (1 - t) * 2)
            fase += 2 * Math.PI * frec / rate
            val v = Math.sin(fase) + 0.3 * Math.sin(3 * fase)
            pcm.putShort((v / 1.3 * 32000).toInt().toShort())
        }
        val datos = pcm.array()
        val head = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        head.put("RIFF".toByteArray()).putInt(36 + datos.size).put("WAVE".toByteArray()).put("fmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(datos.size)
        f.outputStream().use { it.write(head.array()); it.write(datos) }
    }

    /** Pantalla de bloqueo encima de todo (con notificación visible de respaldo) */
    fun mostrarBloqueo(ctx: Context) {
        val i = Intent(ctx, BloqueoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        try { ctx.startActivity(i) } catch (_: Exception) { }
        canal(ctx)
        val pi = PendingIntent.getActivity(ctx, 40, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CANAL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("🔒 Modo Protegido - ULTRON")
            .setContentText("Celular protegido por ULTRON. Ingresa tu PIN.")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(NOTI_BLOQUEO, n) } catch (_: Exception) { }
    }

    fun desbloquear(ctx: Context) {
        Ajustes.bloqueado = false
        Ajustes.motivoBloqueo = ""
        Ajustes.brilloMax = false
        Ajustes.intentos = 0
        Ajustes.esperaHasta = 0L
        huellaSim(ctx)?.let { Ajustes.simHuella = it }   // el dueño desbloqueó: esta SIM ya es la buena
        pararAlarma(ctx)
        ctx.getSystemService(NotificationManager::class.java).cancel(NOTI_BLOQUEO)
        registrar("Desbloqueado por el dueño")
        BloqueoActivity.cerrar()
    }

    private fun canal(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CANAL, "ULTRON Anti-Robo", NotificationManager.IMPORTANCE_HIGH))
    }

    // ================= Intentos fallidos =================
    /** Registra un intento malo y devuelve cuántos ms hay que esperar (0 = nada) */
    fun intentoFallido(ctx: Context, que: String): Long {
        val n = ++Ajustes.intentos
        registrar("Intento fallido #$n: $que")
        val espera = when {
            n >= 10 -> { sonar(ctx, 60); 60 * 60_000L }
            n >= 6 -> 5 * 60_000L
            n >= 3 -> { if (n == 3) avisarConfianza(ctx, "🚨 ULTRON: se ingresó un PIN incorrecto 3 veces en tu celular.", conUbicacion = true); 30_000L }
            else -> 0L
        }
        if (espera > 0) Ajustes.esperaHasta = System.currentTimeMillis() + espera
        return espera
    }

    /** Fecha y hora visible en Ajustes (últimos 20) */
    fun registrar(que: String) {
        val l = try { JSONArray(Ajustes.intentosLog) } catch (_: Exception) { JSONArray() }
        l.put(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "MX")).format(Date()) + " - " + que)
        while (l.length() > 20) l.remove(0)
        Ajustes.intentosLog = l.toString()
    }

    fun registro(): List<String> = try { val l = JSONArray(Ajustes.intentosLog); (l.length() - 1 downTo 0).map { l.getString(it) } } catch (_: Exception) { emptyList() }

    // ================= Alarma (suena aunque esté en silencio) =================
    private var mp: MediaPlayer? = null
    private var volumenAntes = -1
    private var paro: Runnable? = null
    private var musicaAntes = -1
    private var filtroAntes = -1

    /** segundos <= 0 = en bucle hasta tu PIN o tu frase de desbloqueo */
    fun sonar(ctx: Context, segundos: Int) {
        pararAlarma(ctx)
        val am = ctx.getSystemService(AudioManager::class.java)
        volumenAntes = am.getStreamVolume(AudioManager.STREAM_ALARM)
        musicaAntes = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        try { am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) } catch (_: Exception) { }
        try { am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0) } catch (_: Exception) { }
        // Modo Protegido: quita No molestar mientras suena (si diste el permiso de No molestar)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.isNotificationPolicyAccessGranted) try {
            filtroAntes = nm.currentInterruptionFilter
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        } catch (_: Exception) { }
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        try {
            mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(archivoAlarma(ctx).absolutePath)
                isLooping = true
                prepare(); start()
            }
        } catch (e: Exception) {
            Log.e("ULTRON", "alarma propia falló, uso la del celular", e)
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                mp = MediaPlayer().apply { setAudioAttributes(attrs); setDataSource(ctx, uri); isLooping = true; prepare(); start() }
            } catch (e2: Exception) { Log.e("ULTRON", "alarma", e2) }
        }
        if (Ajustes.alarmaConVoz) hablarAlarma(ctx.applicationContext)
        // Aviso visible
        canal(ctx)
        val parar = PendingIntent.getBroadcast(ctx, 41, Intent(ctx, PararAlarmaReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(ctx, CANAL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("🔊 ULTRON está sonando la alarma")
            .setContentText(if (segundos > 0) "Alarma de ULTRON Anti-Robo (${segundos} s)." else "Suena hasta que ingreses tu PIN o mandes tu frase de desbloqueo.")
            .setOngoing(true)
        // Bloqueado: no se puede parar desde la notificación (solo con PIN + voz)
        if (!Ajustes.bloqueado) b.addAction(Notification.Action.Builder(null, "PARAR", parar).build())
        try { ctx.getSystemService(NotificationManager::class.java).notify(NOTI_ALARMA, b.build()) } catch (_: Exception) { }
        val c = ctx.applicationContext
        if (segundos > 0) paro = Runnable { pararAlarma(c) }.also { h.postDelayed(it, segundos * 1000L) }
    }

    /** Opcional: "Este celular es de ULTRON" cada 8 segundos mientras suena */
    private var tts: android.speech.tts.TextToSpeech? = null
    private val voz = object : Runnable {
        override fun run() {
            if (mp == null) return
            tts?.speak("Este celular es de ULTRON, este celular es de ULTRON", android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "ultron_alarma")
            h.postDelayed(this, 8_000)
        }
    }
    private fun hablarAlarma(ctx: Context) {
        if (tts == null) tts = android.speech.tts.TextToSpeech(ctx) { ok ->
            if (ok == android.speech.tts.TextToSpeech.SUCCESS) {
                tts?.language = Locale("es", "MX")
                tts?.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                h.post(voz)
            }
        } else h.post(voz)
    }

    fun pararAlarma(ctx: Context) {
        paro?.let { h.removeCallbacks(it) }; paro = null
        mp?.let { try { it.stop() } catch (_: Exception) { }; it.release() }
        mp = null
        if (volumenAntes >= 0) {
            try { ctx.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, volumenAntes, 0) } catch (_: Exception) { }
            volumenAntes = -1
        }
        if (musicaAntes >= 0) {
            try { ctx.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_MUSIC, musicaAntes, 0) } catch (_: Exception) { }
            musicaAntes = -1
        }
        h.removeCallbacks(voz); tts?.stop()
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (filtroAntes > 0) { try { if (nm.isNotificationPolicyAccessGranted) nm.setInterruptionFilter(filtroAntes) } catch (_: Exception) { }; filtroAntes = -1 }
        nm.cancel(NOTI_ALARMA)
    }

    // ================= Ubicación y SMS =================
    fun sms(ctx: Context, numero: String, texto: String) {
        if (numero.isBlank() || ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return
        try {
            @Suppress("DEPRECATION")
            val sm = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
            sm.sendMultipartTextMessage(numero, null, sm.divideMessage(texto), null, null)
            registrar("SMS mandado a $numero")
        } catch (e: Exception) { Log.e("ULTRON", "sms", e) }
    }

    /** Manda el texto (y la ubicación GPS si se pide) al contacto de confianza por SMS */
    fun avisarConfianza(ctx: Context, texto: String, conUbicacion: Boolean) {
        val num = Ajustes.contactoConfianza
        if (num.isBlank()) return
        if (!conUbicacion) { sms(ctx, num, texto); return }
        ubicacion(ctx) { loc -> sms(ctx, num, texto + "\n" + textoUbicacion(loc)) }
    }

    private fun textoUbicacion(loc: Location?) = if (loc == null) "Ubicación: no disponible (GPS apagado o sin permiso)."
        else "Ubicación: https://maps.google.com/?q=${loc.latitude},${loc.longitude} (±${loc.accuracy.toInt()} m, " +
            SimpleDateFormat("HH:mm", Locale("es", "MX")).format(Date(loc.time)) + ")"

    @SuppressLint("MissingPermission")
    fun ubicacion(ctx: Context, listo: (Location?) -> Unit) {
        val fina = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val gruesa = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fina && !gruesa) { listo(null); return }
        val lm = ctx.getSystemService(LocationManager::class.java)
        val ultima = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { try { lm.getLastKnownLocation(it) } catch (_: Exception) { null } }.maxByOrNull { it.time }
        if (Build.VERSION.SDK_INT < 30) { listo(ultima); return }
        val prov = if (fina && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER
            else if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) LocationManager.NETWORK_PROVIDER else null
        if (prov == null) { listo(ultima); return }
        var listoYa = false
        val fin = { l: Location? -> if (!listoYa) { listoYa = true; listo(l ?: ultima) } }
        h.postDelayed({ fin(null) }, 25_000)
        try { lm.getCurrentLocation(prov, null, ctx.mainExecutor) { l -> fin(l) } } catch (_: Exception) { fin(null) }
    }

    // ================= Comandos desde otro cel =================
    private val COMANDO = Regex("^ultron\\s+(bloquear|bloquea|ubicacion|donde estas|sonar|suena|desbloquear|desbloquea|borrar|borra)\\s+(\\d{4,6})$")

    /** ¿Ese texto es un comando de Anti-Robo (con o sin PIN bueno)? Para esconder la notificación. */
    fun pareceComando(texto: String) = limpiarFrase(texto).let { it == Ajustes.fraseBloqueo || it == Ajustes.fraseDesbloqueo } || Regex("^ultron\\s+(bloquear|bloquea|ubicacion|donde estas|sonar|suena|desbloquear|desbloquea|borrar|borra)\\b")
        .containsMatchIn(normalizar(texto))

    /**
     * "ULTRON BLOQUEAR 4829" por SMS o WhatsApp. Sin PIN correcto: se ignora y no contesta nada.
     * remitente: número que lo mandó (SMS) para confirmarle; null si vino de WhatsApp.
     */
    fun comandoRemoto(ctx: Context, texto: String, remitente: String?, nombreWhats: String? = null): Boolean {
        if (!Ajustes.antiRobo || !hayPin()) return false
        // Tu frase EXACTA, solo desde tu número de confianza
        val frase = limpiarFrase(texto)
        if (frase == Ajustes.fraseBloqueo || frase == Ajustes.fraseDesbloqueo) {
            if (!esConfianza(remitente, nombreWhats)) { registrar("Frase de Anti-Robo desde un número que no es el de confianza (ignorada)"); return false }
            if (frase == Ajustes.fraseBloqueo) {
                registrar("BLOQUEO con tu frase")
                bloquear(ctx, "Bloqueado con tu frase.", alarma = true)
                alerta(ctx, frase)
            } else {
                desbloquear(ctx)
                sms(ctx, Ajustes.contactoConfianza, "ULTRON: tu celular quedó desbloqueado y la alarma parada.")
            }
            return true
        }
        val m = COMANDO.find(normalizar(texto)) ?: return false
        if (!pinCorrecto(m.groupValues[2])) { registrar("Comando remoto con PIN incorrecto (ignorado)"); return false }
        val responder = { t: String ->
            if (remitente != null) sms(ctx, remitente, t)
            if (remitente == null || Contactos.numeroWhats(remitente).takeLast(10) != Contactos.numeroWhats(Ajustes.contactoConfianza).takeLast(10))
                avisarConfianza(ctx, t, conUbicacion = false)
        }
        when (m.groupValues[1]) {
            "bloquear", "bloquea" -> {
                registrar("BLOQUEAR por comando remoto")
                bloquear(ctx, "Bloqueado a distancia por el dueño.", alarma = true)
                alerta(ctx, "ULTRON BLOQUEAR + PIN")
            }
            "ubicacion", "donde estas" -> {
                registrar("UBICACION por comando remoto")
                ubicacion(ctx) { loc ->
                    val t = "ULTRON: " + textoUbicacion(loc)
                    sms(ctx, Ajustes.contactoConfianza, t)
                    if (remitente != null && Contactos.numeroWhats(remitente).takeLast(10) != Contactos.numeroWhats(Ajustes.contactoConfianza).takeLast(10)) sms(ctx, remitente, t)
                }
            }
            "sonar", "suena" -> { registrar("SONAR por comando remoto"); sonar(ctx, 60); responder("ULTRON: sonando la alarma 1 minuto.") }
            "desbloquear", "desbloquea" -> { desbloquear(ctx); responder("ULTRON: desbloqueado.") }
            else -> responder("ULTRON no borra datos. Para borrar tu celular entra a $ENCONTRAR (Encontrar mi dispositivo de Google).")
        }
        return true
    }
}

/** SMS que llegan: solo se revisa si es un comando "ULTRON … <PIN>" */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        Ajustes.init(ctx)
        if (!Ajustes.antiRobo) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val de = msgs.firstOrNull()?.originatingAddress ?: return
        val texto = msgs.joinToString("") { it.messageBody ?: "" }.trim()
        AntiRobo.comandoRemoto(ctx, texto, de)
    }
}

class PararAlarmaReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Ajustes.init(ctx)
        if (!Ajustes.bloqueado) AntiRobo.pararAlarma(ctx)
    }
}
