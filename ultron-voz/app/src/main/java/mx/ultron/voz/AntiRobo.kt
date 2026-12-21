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

    fun bloquear(ctx: Context, motivo: String, alarma: Boolean = false) {
        Ajustes.bloqueado = true
        NotificacionesService.borrar()   // bloqueado: nada de mensajes en memoria
        Ajustes.motivoBloqueo = motivo
        Ajustes.brilloMax = alarma
        AntiRoboService.iniciar(ctx)
        mostrarBloqueo(ctx)
        if (alarma) sonar(ctx, 60)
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
            .setContentText("Celular protegido por ULTRON. Pon tu PIN.")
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
            n >= 6 -> { if (n == 6) avisarConfianza(ctx, "ULTRON: van 6 intentos fallidos para desbloquear tu celular.", conUbicacion = true); 5 * 60_000L }
            n >= 3 -> 30_000L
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

    fun sonar(ctx: Context, segundos: Int) {
        pararAlarma(ctx)
        val am = ctx.getSystemService(AudioManager::class.java)
        volumenAntes = am.getStreamVolume(AudioManager.STREAM_ALARM)
        try { am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) } catch (_: Exception) { }
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        try {
            mp = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(ctx, uri)
                isLooping = true
                prepare(); start()
            }
        } catch (e: Exception) { Log.e("ULTRON", "alarma", e) }
        // Aviso visible
        canal(ctx)
        val parar = PendingIntent.getBroadcast(ctx, 41, Intent(ctx, PararAlarmaReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(ctx, CANAL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("🔊 ULTRON está sonando la alarma")
            .setContentText("Alarma de ULTRON Anti-Robo (${segundos} s).")
            .setOngoing(true)
        // Bloqueado: no se puede parar desde la notificación (solo con PIN + voz)
        if (!Ajustes.bloqueado) b.addAction(Notification.Action.Builder(null, "PARAR", parar).build())
        try { ctx.getSystemService(NotificationManager::class.java).notify(NOTI_ALARMA, b.build()) } catch (_: Exception) { }
        val c = ctx.applicationContext
        paro = Runnable { pararAlarma(c) }.also { h.postDelayed(it, segundos * 1000L) }
    }

    fun pararAlarma(ctx: Context) {
        paro?.let { h.removeCallbacks(it) }; paro = null
        mp?.let { try { it.stop() } catch (_: Exception) { }; it.release() }
        mp = null
        if (volumenAntes >= 0) {
            try { ctx.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, volumenAntes, 0) } catch (_: Exception) { }
            volumenAntes = -1
        }
        ctx.getSystemService(NotificationManager::class.java).cancel(NOTI_ALARMA)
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
    fun pareceComando(texto: String) = Regex("^ultron\\s+(bloquear|bloquea|ubicacion|donde estas|sonar|suena|desbloquear|desbloquea|borrar|borra)\\b")
        .containsMatchIn(normalizar(texto))

    /**
     * "ULTRON BLOQUEAR 4829" por SMS o WhatsApp. Sin PIN correcto: se ignora y no contesta nada.
     * remitente: número que lo mandó (SMS) para confirmarle; null si vino de WhatsApp.
     */
    fun comandoRemoto(ctx: Context, texto: String, remitente: String?): Boolean {
        if (!Ajustes.antiRobo || !hayPin()) return false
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
                responder("ULTRON: tu celular quedó bloqueado y sonando.")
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
