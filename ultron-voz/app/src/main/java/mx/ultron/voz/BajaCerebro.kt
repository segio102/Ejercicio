package mx.ultron.voz

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.StatFs
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import mx.ultron.voz.CerebroLocal.Modelo

/**
 * Baja los cerebros del cel, uno a la vez y solo el que tú escogiste. Con WiFi, o con tus datos si dijiste que sí. Si se va el internet, lo pausas o se apaga el cel, sigue donde iba. No manda nada tuyo.
 */
object BajaCerebro {
    enum class Paso { NADA, BAJANDO, BUSCANDO_WIFI, CORTADA, PAUSADA, REVISANDO, LISTO, FALLO }

    private const val SOBRA = 600_000_000L          // para que el cel no se quede lleno
    @JvmField var ESPERA = 5000L                    // se cambia en las pruebas

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var hilo: Thread? = null
    @Volatile private var conexion: HttpURLConnection? = null
    @Volatile private var prendido = false
    /** Solo sigue el hilo de ahorita: uno viejo que quedó a medias se da cuenta y se acaba */
    private val seguir get() = prendido && Thread.currentThread() === hilo
    @Volatile private var espera: Paso? = null      // por qué está esperando
    @Volatile private var revisado = -1             // % de la revisión, -1 = no está revisando
    @Volatile private var falla = ""
    /** Mientras espera el WiFi, el cel puede dormir */
    internal var despierto: ((Boolean) -> Unit)? = null

    /** El que se está bajando, o el último */
    val cual get() = Modelo.values().firstOrNull { it.id == Ajustes.cerebroCual } ?: Modelo.NORMAL
    private fun temporal(ctx: Context, m: Modelo) = File(CerebroLocal.carpeta(ctx), m.temporal)
    @JvmOverloads fun bajado(ctx: Context, m: Modelo = cual) = temporal(ctx, m).length()
    fun libre(ctx: Context) = try { StatFs(CerebroLocal.carpeta(ctx).path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }

    @JvmOverloads fun paso(ctx: Context, m: Modelo = cual) = when {
        revisado >= 0 && m == cual -> Paso.REVISANDO
        falla.isNotEmpty() && m == cual -> Paso.FALLO
        Ajustes.cerebroBajando && m == cual -> espera ?: if (hayRed(ctx)) Paso.BAJANDO else Paso.BUSCANDO_WIFI
        CerebroLocal.instalado(ctx, m) -> Paso.LISTO
        bajado(ctx, m) > 0 -> Paso.PAUSADA
        else -> Paso.NADA
    }
    @JvmOverloads fun pct(ctx: Context, m: Modelo = cual) = if (revisado >= 0 && m == cual) revisado else (bajado(ctx, m) * 100 / m.bytes).toInt().coerceIn(0, 100)

    private fun mb(b: Long) = "%,d".format(java.util.Locale.US, b / 1_000_000)
    /** "1,732 MB de 4,683 MB" */
    @JvmOverloads fun cuanto(ctx: Context, m: Modelo = cual) = "${mb(bajado(ctx, m))} MB de ${mb(m.bytes)} MB"
    /** "Descargando... 37%" */
    @JvmOverloads fun estado(ctx: Context, m: Modelo = cual) = when (paso(ctx, m)) {
        Paso.NADA -> "No descargado"
        Paso.BAJANDO -> "Descargando... ${pct(ctx, m)}%"
        Paso.BUSCANDO_WIFI -> "Buscando WiFi"
        Paso.CORTADA -> "Conexión interrumpida. Sigue sola"
        Paso.PAUSADA -> "En pausa · ${pct(ctx, m)}%"
        Paso.REVISANDO -> "Verificando... $revisado%"
        Paso.LISTO -> "Descargado"
        Paso.FALLO -> falla
    }

    /** WiFi de verdad: los datos móviles no cuentan */
    fun hayWifi(ctx: Context) = try {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.let { it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) && (it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) } == true
    } catch (_: Exception) { false }

    /** Con qué se puede bajar: WiFi, o tus datos si para ese dijiste que sí */
    private fun hayRed(ctx: Context) = hayWifi(ctx) || Ajustes.cerebroDatos && hayInternet(ctx)
    /** Hay internet pero es de tus datos: antes de empezar se pregunta */
    fun soloDatos(ctx: Context) = !hayWifi(ctx) && hayInternet(ctx)
    fun preguntaDatos(ctx: Context, m: Modelo) = "¿Seguro? Son %.1f GB con datos.".format(java.util.Locale.US, (m.bytes - bajado(ctx, m)) / 1e9)
    /** null = se puede bajar. Se dice antes de empezar, no a la mitad. */
    fun porQueNo(ctx: Context, m: Modelo): String? {
        if (m.coder && !Plan.pro) return Plan.ES_PRO
        val ocupa = m.bytes - bajado(ctx, m) + SOBRA
        return CerebroLocal.porQueNo(ctx, m) ?: if (libre(ctx) < ocupa) "Falta espacio: necesita %.1f GB libres y tienes %.1f GB.".format(java.util.Locale.US, ocupa / 1e9, libre(ctx) / 1e9) else null
    }
    /** Ya hay uno bajando */
    val ocupado get() = Ajustes.cerebroBajando || revisado >= 0

    /** Si ya llevaba algo, sigue de ahí. Lo que no se pueda, queda dicho en [estado]. [datos] = dijiste que sí a gastar tus datos en este. */
    @JvmOverloads fun empezar(ctx: Context, m: Modelo = cual, datos: Boolean = false) {
        if (ocupado && m != cual) return      // de uno en uno
        if (m.coder && !Plan.pro) { Ajustes.cerebroBajando = false; return }
        falla = ""
        Ajustes.cerebroDatos = datos
        Ajustes.cerebroCual = m.id
        if (CerebroLocal.instalado(ctx, m)) { Ajustes.cerebroBajando = false; return }
        porQueNo(ctx, m)?.let { fallar(it); return }
        Ajustes.cerebroBajando = true
        if (!BajaCerebroService.iniciar(ctx)) fallar("Android no permitió iniciar la descarga. Abre ULTRON e intenta de nuevo.")
    }

    fun pausar() { Ajustes.cerebroBajando = false; parar() }
    /** Borra lo que llevaba */
    @JvmOverloads fun cancelar(ctx: Context, m: Modelo = cual) { if (m == cual) { pausar(); falla = "" }; temporal(ctx, m).delete() }
    /** Al abrir ULTRON: si se estaba bajando y se cortó, le sigue */
    fun retomar(ctx: Context) { AhorroDatos.frenaCerebro(ctx as? android.app.Activity); if (Ajustes.cerebroBajando && hilo == null) empezar(ctx, datos = Ajustes.cerebroDatos) }

    internal fun parar() { prendido = false; espera = null; hilo?.interrupt(); val c = conexion; if (c != null) Skills.hilo.execute { try { c.disconnect() } catch (_: Exception) { } } }

    /** Lo llama el servicio */
    internal fun correr(ctx: Context, alAcabar: () -> Unit) {
        val c = ctx.applicationContext
        val antes = hilo
        val m = cual
        prendido = true
        val nuevo = Thread {
            try { antes?.join(15_000) } catch (_: InterruptedException) { }
            try { bajar(c, m) } catch (e: Exception) { Log.e("ULTRON", "descarga del cerebro", e); if (seguir) fallar("Se cortó la descarga. Pícale Seguir: lo que llevas no se pierde.") }
            val yo = Thread.currentThread()
            main.post { if (hilo === yo) { hilo = null; alAcabar() } }
        }
        hilo = nuevo
        nuevo.start()
    }

    private fun fallar(por: String) { falla = por; Ajustes.cerebroBajando = false }
    private fun dormir() { try { Thread.sleep(ESPERA) } catch (_: InterruptedException) { } }

    private fun bajar(ctx: Context, m: Modelo) {
        val t = temporal(ctx, m)
        val total = m.bytes
        var fallas = 0
        while (seguir && t.length() < total) {
            if (!hayRed(ctx)) { espera = Paso.BUSCANDO_WIFI; despierto?.invoke(false); dormir(); continue }
            despierto?.invoke(true)
            val antes = t.length()
            try { pedir(ctx, m, t, total); espera = null }
            catch (e: IOException) {
                if (!seguir) return
                Log.w("ULTRON", "descarga del cerebro en ${t.length()}: ${e.javaClass.simpleName}")
                if (libre(ctx) < SOBRA / 4 || (e.message ?: "").contains("ENOSPC")) { fallar("Almacenamiento lleno. Libera espacio: lo que llevas no se pierde."); return }
                fallas = if (t.length() > antes) 0 else fallas + 1
                if (fallas >= 60) { fallar("No me pude conectar para descargarlo. Revisa tu internet y pícale Seguir: lo que llevas no se pierde."); return }
                espera = if (hayRed(ctx)) Paso.CORTADA else Paso.BUSCANDO_WIFI
                dormir()
            }
            if (falla.isNotEmpty()) { Ajustes.cerebroBajando = false; return }
        }
        if (seguir) revisar(ctx, m, t)
    }

    /** Pide desde donde se quedó */
    private fun pedir(ctx: Context, m: Modelo, t: File, total: Long) {
        val hay = t.length()
        val c = URL(m.url).openConnection() as HttpURLConnection
        conexion = c
        try {
            c.connectTimeout = 20_000; c.readTimeout = 30_000
            c.setRequestProperty("Range", "bytes=$hay-")
            c.setRequestProperty("Accept-Encoding", "identity")
            val r = c.responseCode
            when {
                r == 206 -> {
                    val x = Regex("bytes (\\d+)-\\d+/(\\d+)").find(c.getHeaderField("Content-Range") ?: "")
                    if (x == null || x.groupValues[1].toLong() != hay) throw IOException("Content-Range raro")
                    if (x.groupValues[2].toLong() != total) { falla = "El archivo del cerebro cambió en internet. ULTRON necesita una actualización."; return }
                }
                r == 200 -> if (hay > 0) t.delete()      // no quiso seguir: desde cero
                r in listOf(401, 403, 404, 410) -> { falla = "El enlace del cerebro ya no funciona (error $r). ULTRON necesita una actualización."; return }
                else -> throw IOException("HTTP $r")
            }
            espera = null
            FileOutputStream(t, true).use { o ->
                c.inputStream.use { i ->
                    val b = ByteArray(256 * 1024)
                    var van = t.length(); var mire = van
                    while (seguir) {
                        val n = i.read(b)
                        if (n < 0) break
                        if (van + n > total) throw IOException("llegó de más")
                        o.write(b, 0, n); van += n
                        // Cada 8 MB ve si sigue el WiFi: nunca se pasa a tus datos sin permiso
                        if (van - mire > 8_000_000) { mire = van; if (!hayRed(ctx)) break }
                    }
                }
                o.fd.sync()
            }
        } finally { conexion = null; c.disconnect() }
    }

    /** Compara la huella antes de usarlo: un archivo dañado cerraría a ULTRON */
    private fun revisar(ctx: Context, m: Modelo, t: File) {
        revisado = 0
        try {
            val d = MessageDigest.getInstance("SHA-256")
            var van = 0L
            t.inputStream().use { i ->
                val b = ByteArray(1 shl 20)
                while (seguir) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n); van += n; revisado = (van * 100 / m.bytes).toInt() }
            }
            if (!seguir) return
            if (d.digest().joinToString("") { "%02x".format(it) } != m.sha256) { t.delete(); fallar("El archivo llegó dañado. Descárgalo de nuevo."); return }
            // El que ya contestaba se queda en uso: bajar otro no lo cambia
            if (Ajustes.cerebroUso.isEmpty()) CerebroLocal.enUso(ctx)?.let { Ajustes.cerebroUso = it.id }
            if (!t.renameTo(CerebroLocal.archivo(ctx, m))) { fallar(Fallas.NO_GUARDO); return }
            Ajustes.cerebroBajando = false
            main.post {
                Historial.repintar()
                val dice = "El ${m.nombre} está listo. " + if (CerebroLocal.enUso(ctx) == m) "Ya contesto sin internet." else "Para usarlo, en CEREBRO pícale Usar este."
                Skills.avisar(ctx, "Cerebro listo", dice)
                Skills.alCallar { Comandos.responder(dice) }
            }
        } finally { revisado = -1 }
    }
}

/** Mantiene la descarga viva aunque salgas de ULTRON, con su notificación y el botón Pausar */
class BajaCerebroService : Service() {
    companion object {
        private const val ID = 7007
        private const val CANAL = "descarga_cerebro"
        private const val PAUSAR = "mx.ultron.voz.PAUSAR_CEREBRO"
        fun iniciar(ctx: Context) = try { ctx.startForegroundService(Intent(ctx, BajaCerebroService::class.java)); true } catch (e: Exception) { Log.e("ULTRON", "descarga del cerebro", e); false }
    }

    private val main = Handler(Looper.getMainLooper())
    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private val reloj = object : Runnable { override fun run() { getSystemService(NotificationManager::class.java).notify(ID, aviso()); main.postDelayed(this, 2000) } }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        Ajustes.init(this)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, aviso(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID, aviso())
        } catch (e: Exception) { Log.e("ULTRON", "descarga del cerebro", e); stopSelf(); return START_NOT_STICKY }
        if (i?.action == PAUSAR) BajaCerebro.pausar()
        AhorroDatos.frenaCerebro(null)      // Android lo volvió a abrir con el ahorro prendido y sin tu permiso
        if (!Ajustes.cerebroBajando) { acabar(); return START_NOT_STICKY }
        if (cpu == null) {
            cpu = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultron:cerebro").apply { setReferenceCounted(false) }
            @Suppress("DEPRECATION")
            wifi = applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ultron:cerebro").apply { setReferenceCounted(false) }
            BajaCerebro.despierto = ::despierto
            main.post(reloj)
        }
        BajaCerebro.correr(this) { acabar() }
        return START_STICKY          // si Android lo cierra, lo vuelve a abrir y sigue donde iba
    }

    @Synchronized private fun despierto(si: Boolean) {
        try { if (si) { cpu?.acquire(12 * 3600_000L); wifi?.acquire() } else { cpu?.release(); if (wifi?.isHeld == true) wifi?.release() } } catch (_: Exception) { }
    }

    private fun aviso(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CANAL, "Descarga del cerebro", NotificationManager.IMPORTANCE_LOW))
        val abrir = PendingIntent.getActivity(this, 70, Intent(this, CerebroActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val pausa = PendingIntent.getService(this, 71, Intent(this, BajaCerebroService::class.java).setAction(PAUSAR), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CANAL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(BajaCerebro.estado(this)).setContentText("${BajaCerebro.cual.nombre} · ${BajaCerebro.cuanto(this)}")
            .setProgress(100, BajaCerebro.pct(this), false).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(abrir)
            .addAction(Notification.Action.Builder(null, "Pausar", pausa).build()).build()
    }

    private fun acabar() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }

    override fun onDestroy() {
        main.removeCallbacks(reloj)
        BajaCerebro.despierto = null
        BajaCerebro.parar()
        despierto(false)
        super.onDestroy()
    }
}
