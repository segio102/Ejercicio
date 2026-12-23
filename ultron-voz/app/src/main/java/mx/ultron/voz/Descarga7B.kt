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

/**
 * Baja el cerebro local UNA vez a la carpeta interna de ULTRON: el ligero, el mediano o el completo, según la RAM (skill ultron-gama-baja). Lo que ya bajó nunca se vuelve a bajar:
 * se puede pausar, se puede ir el internet o apagarse el cel, y sigue donde iba. No manda nada tuyo.
 */
object Descarga7B {
    enum class Paso { NADA, BAJANDO, ESPERANDO, PAUSADA, REVISANDO, LISTO, FALLO }

    private const val SOBRA = 600_000_000L          // para que el cel no se quede lleno
    @JvmField var ESPERA = 5000L                    // se cambia en las pruebas

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var hilo: Thread? = null
    @Volatile private var conexion: HttpURLConnection? = null
    @Volatile private var seguir = false
    @Volatile private var espera = ""               // por qué está esperando
    @Volatile private var revisado = -1             // % de la revisión, -1 = no está revisando
    @Volatile private var falla = ""

    /** El que se está bajando, o el último que se bajó */
    fun cual() = Qwen.values().firstOrNull { it.name == Ajustes.bajaQwen } ?: Qwen.Q7
    fun bajado(ctx: Context) = cual().temporal(ctx).length()
    private fun libre(ctx: Context) = try { StatFs(Cerebro7B.carpeta(ctx).path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }

    fun paso(ctx: Context) = when {
        SinCode.fuera -> Paso.NADA
        revisado >= 0 -> Paso.REVISANDO
        falla.isNotEmpty() -> Paso.FALLO
        Ajustes.bajando7B && espera.isNotEmpty() -> Paso.ESPERANDO
        Ajustes.bajando7B -> Paso.BAJANDO
        bajado(ctx) > 0 && !cual().instalado(ctx) -> Paso.PAUSADA
        Cerebro7B.instalado(ctx) -> Paso.LISTO
        else -> Paso.NADA
    }
    fun pct(ctx: Context) = if (revisado >= 0) revisado else (bajado(ctx) * 100 / cual().bytes).toInt().coerceIn(0, 100)

    private fun mb(b: Long) = "%,d".format(java.util.Locale.US, b / 1_000_000)
    /** "37% · 1,732 MB de 4,683 MB" */
    fun texto(ctx: Context): String {
        val cuanto = "${pct(ctx)}% · ${mb(bajado(ctx))} MB de ${mb(cual().bytes)} MB"
        return when (paso(ctx)) {
            Paso.BAJANDO -> cuanto
            Paso.ESPERANDO -> "$espera\n$cuanto"
            Paso.PAUSADA -> "En pausa · $cuanto"
            Paso.REVISANDO -> "Verificando la descarga… $revisado%"
            Paso.FALLO -> falla
            else -> ""
        }
    }

    /** null = ya va. Si no, por qué no se puede. Si ya llevaba algo, sigue de ahí. */
    fun empezar(ctx: Context, q: Qwen = cual()): String? {
        SinCode.noBaja()?.let { return it }
        if (q.instalado(ctx)) { Ajustes.bajando7B = false; return "Ese cerebro ya está instalado." }
        // Primero la RAM: el 7B nunca se baja a huevo
        Cerebro7B.porQueNo(ctx, q)?.let { if (q == cual()) Ajustes.bajando7B = false; return it }
        if (q != cual() && !cual().instalado(ctx) && bajado(ctx) > 0 || q != cual() && Ajustes.bajando7B)
            return "Hay una descarga pendiente del cerebro ${cual().apodo}. Cancélala primero en la pantalla principal."
        Ajustes.bajaQwen = q.name
        val ocupa = q.bytes - bajado(ctx) + SOBRA
        if (libre(ctx) < ocupa) return "Espacio insuficiente. Necesita ${ModeloCerebro.decirPeso(ocupa)} libres y tienes ${ModeloCerebro.decirPeso(libre(ctx))}."
        falla = ""
        Ajustes.bajando7B = true
        return if (Descarga7BService.iniciar(ctx)) null else { Ajustes.bajando7B = false; "Android no permitió iniciar la descarga. Abre ULTRON e intenta de nuevo." }
    }

    fun pausar() { Ajustes.bajando7B = false; parar() }

    /** Borra lo que llevaba */
    fun cancelar(ctx: Context) { pausar(); falla = ""; Ajustes.datos7B = false; cual().temporal(ctx).delete() }

    /** Al abrir ULTRON: si se estaba bajando y se cortó, le sigue */
    fun retomar(ctx: Context) { if (Ajustes.bajando7B && hilo == null) empezar(ctx) }

    internal fun parar() { seguir = false; espera = ""; hilo?.interrupt(); val c = conexion; if (c != null) Skills.hilo.execute { try { c.disconnect() } catch (_: Exception) { } } }

    /** Lo llama el servicio */
    internal fun correr(ctx: Context, alAcabar: () -> Unit) {
        val c = ctx.applicationContext
        val antes = hilo
        seguir = true
        hilo = Thread {
            try { antes?.join(15_000) } catch (_: InterruptedException) { }
            try { bajar(c) } catch (e: Exception) { Log.e("ULTRON", "descarga del cerebro", e); if (seguir) fallar("Se cortó la descarga. Toca para continuar desde donde se quedó.") }
            val yo = Thread.currentThread()
            main.post { if (hilo === yo) { hilo = null; alAcabar() } }
        }.also { it.start() }
    }

    private fun fallar(por: String) { falla = por; Ajustes.bajando7B = false }

    private fun red(ctx: Context): String? {
        if (!hayInternet(ctx)) return "Sin internet. La descarga continuará sola"
        if (Ajustes.datos7B) return null
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val gratis = try { cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true } catch (_: Exception) { true }
        return if (gratis) null else "Esperando WiFi, para no gastar tus datos"
    }
    /** Está en datos móviles: hay que preguntar antes de gastar gigas */
    fun enDatos(ctx: Context) = hayInternet(ctx) && red(ctx) != null

    private fun dormir(ms: Long) { try { Thread.sleep(ms) } catch (_: InterruptedException) { } }

    private fun bajar(ctx: Context) {
        val q = cual()
        val t = q.temporal(ctx)
        val total = q.bytes
        var fallas = 0
        while (seguir && t.length() < total) {
            val no = red(ctx)
            if (no != null) { espera = no; dormir(ESPERA); continue }
            val antes = t.length()
            try { pedir(q.url, t, total) ; espera = "" }
            catch (e: IOException) {
                if (!seguir) return
                Log.w("ULTRON", "descarga del cerebro en ${t.length()}: ${e.javaClass.simpleName}")
                if (t.length() == 0L && libre(ctx) < SOBRA / 4 || (e.message ?: "").contains("ENOSPC")) { fallar("Almacenamiento lleno. Libera espacio y toca para continuar desde donde se quedó."); return }
                fallas = if (t.length() > antes) 0 else fallas + 1
                if (fallas >= 60) { fallar("No se pudo conectar para descargarlo. Toca para continuar desde donde se quedó."); return }
                espera = "Conexión interrumpida. La descarga continuará sola"
                dormir(ESPERA)
            }
            if (falla.isNotEmpty()) { Ajustes.bajando7B = false; return }
        }
        if (seguir) revisar(ctx, q, t)
    }

    /** Pide desde donde se quedó */
    private fun pedir(url: String, t: File, total: Long) {
        val hay = t.length()
        val c = URL(url).openConnection() as HttpURLConnection
        conexion = c
        try {
            c.connectTimeout = 20_000; c.readTimeout = 30_000
            c.setRequestProperty("Range", "bytes=$hay-")
            c.setRequestProperty("Accept-Encoding", "identity")
            val r = c.responseCode
            when {
                r == 206 -> {
                    val m = Regex("bytes (\\d+)-\\d+/(\\d+)").find(c.getHeaderField("Content-Range") ?: "")
                    if (m == null || m.groupValues[1].toLong() != hay) throw IOException("Content-Range raro")
                    if (m.groupValues[2].toLong() != total) { falla = "El archivo del cerebro cambió en internet. ULTRON necesita una actualización."; return }
                }
                r == 200 -> if (hay > 0) t.delete()      // no quiso seguir: desde cero
                r in listOf(401, 403, 404, 410) -> { falla = "El enlace del cerebro ya no funciona (error $r). ULTRON necesita una actualización."; return }
                else -> throw IOException("HTTP $r")
            }
            espera = ""
            FileOutputStream(t, true).use { o ->
                c.inputStream.use { i ->
                    val b = ByteArray(256 * 1024)
                    var van = t.length()
                    while (seguir) {
                        val n = i.read(b)
                        if (n < 0) break
                        if (van + n > total) throw IOException("llegó de más")
                        o.write(b, 0, n); van += n
                    }
                }
                o.fd.sync()
            }
        } finally { conexion = null; c.disconnect() }
    }

    /** Compara la huella antes de usarlo: un archivo dañado cerraría a ULTRON */
    private fun revisar(ctx: Context, q: Qwen, t: File) {
        revisado = 0
        try {
            val d = MessageDigest.getInstance("SHA-256")
            var van = 0L
            t.inputStream().use { i ->
                val b = ByteArray(1 shl 20)
                while (seguir) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n); van += n; revisado = (van * 100 / q.bytes).toInt() }
            }
            if (!seguir) return
            if (d.digest().joinToString("") { "%02x".format(it) } != q.sha256) { t.delete(); fallar("El archivo llegó dañado. Descárgalo de nuevo."); return }
            if (!t.renameTo(q.archivo(ctx))) { fallar("No se pudo guardar. Intenta de nuevo."); return }
            Ajustes.bajando7B = false; Ajustes.datos7B = false
            main.post {
                Cerebro7B.usar(q)
                Skills.avisar(ctx, "Cerebro ${q.apodo} listo", "Qwen ${q.corto}. ULTRON CODE está disponible sin internet.")
                Skills.alCallar { Comandos.responder(Cerebro7B.puesto(ctx, q)) }
            }
        } finally { revisado = -1 }
    }
}

/** Mantiene la descarga viva aunque salgas de ULTRON, con su notificación y el botón Pausar */
class Descarga7BService : Service() {
    companion object {
        private const val ID = 7007
        private const val CANAL = "descarga_cerebro"
        private const val PAUSAR = "mx.ultron.voz.PAUSAR_7B"
        fun iniciar(ctx: Context) = try { ctx.startForegroundService(Intent(ctx, Descarga7BService::class.java)); true } catch (e: Exception) { Log.e("ULTRON", "descarga del cerebro", e); false }
    }

    private val main = Handler(Looper.getMainLooper())
    private var despierto: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private val reloj = object : Runnable { override fun run() { getSystemService(NotificationManager::class.java).notify(ID, aviso()); main.postDelayed(this, 2000) } }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        Ajustes.init(this)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, aviso(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID, aviso())
        } catch (e: Exception) { Log.e("ULTRON", "descarga del cerebro", e); stopSelf(); return START_NOT_STICKY }
        if (i?.action == PAUSAR) Descarga7B.pausar()
        if (!Ajustes.bajando7B) { acabar(); return START_NOT_STICKY }
        if (despierto == null) {
            despierto = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultron:cerebro").apply { setReferenceCounted(false); acquire(12 * 3600_000L) }
            @Suppress("DEPRECATION")
            wifi = applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ultron:cerebro").apply { setReferenceCounted(false); acquire() }
            main.post(reloj)
        }
        Descarga7B.correr(this) { acabar() }
        return START_STICKY          // si Android lo cierra, lo vuelve a abrir y sigue donde iba
    }

    private fun aviso(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CANAL, "Descarga del cerebro local", NotificationManager.IMPORTANCE_LOW))
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val pausa = PendingIntent.getService(this, 1, Intent(this, Descarga7BService::class.java).setAction(PAUSAR), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CANAL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Descargando cerebro ${Descarga7B.cual().apodo}")
            .setContentText(Descarga7B.texto(this).replace("\n", " · ")).setProgress(100, Descarga7B.pct(this), false).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(abrir)
            .addAction(Notification.Action.Builder(null, "Pausar", pausa).build()).build()
    }

    private fun acabar() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }

    override fun onDestroy() {
        main.removeCallbacks(reloj)
        Descarga7B.parar()
        try { despierto?.release(); wifi?.release() } catch (_: Exception) { }
        super.onDestroy()
    }
}
