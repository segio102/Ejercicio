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
import android.location.Geocoder
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Recordatorio por lugar: "cuando llegue a la escuela recuérdame comprar cartulina".
 * Usa las alertas de proximidad de Android (LocationManager, GPS del cel). La ubicación nunca sale del cel.
 * Lugares guardados: "este lugar es la escuela" guarda dónde estás parado.
 * Mientras haya recordatorios se ve la notificación "📍 ULTRON: recordatorios por lugar".
 */
object Lugares {
    data class RecordatorioLugar(val id: Int, val texto: String, val lat: Double, val lon: Double,
                                 val radioMetros: Float = 200f, val nombreLugar: String, val alSalir: Boolean = false,
                                 val dentro: Boolean = false)

    private const val NOTI = 50
    private const val CANAL = "lugares"
    private val prefs get() = Ajustes.ctx.getSharedPreferences("ultron", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())

    fun permiso(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun permisoSiempre(ctx: Context) = Build.VERSION.SDK_INT < 29 || ctx.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    // ----- Guardado (en el cel) -----
    fun lista(): List<RecordatorioLugar> = try {
        val a = JSONArray(prefs.getString("lugares_rec", "[]"))
        List(a.length()) { i -> a.getJSONObject(i).let {
            RecordatorioLugar(it.getInt("id"), it.getString("texto"), it.getDouble("lat"), it.getDouble("lon"),
                it.optDouble("radio", 200.0).toFloat(), it.getString("lugar"), it.optBoolean("salir"), it.optBoolean("dentro"))
        } }
    } catch (_: Exception) { emptyList() }

    private fun guardar(l: List<RecordatorioLugar>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("texto", it.texto).put("lat", it.lat).put("lon", it.lon)
            .put("radio", it.radioMetros.toDouble()).put("lugar", it.nombreLugar).put("salir", it.alSalir).put("dentro", it.dentro)) }
        prefs.edit().putString("lugares_rec", a.toString()).apply()
    }

    /** Lugares con nombre: "escuela" → (lat, lon) */
    private fun guardados(): JSONObject = try { JSONObject(prefs.getString("lugares_nombres", "{}")) } catch (_: Exception) { JSONObject() }
    fun clave(nombre: String) = normalizar(nombre).replace(Regex("^(la |el |mi |los |las |al |a la |a )+"), "").trim()
    fun lugarGuardado(nombre: String): Pair<Double, Double>? = guardados().optJSONArray(clave(nombre))?.let { it.getDouble(0) to it.getDouble(1) }

    /** "Este lugar es la escuela": guarda donde estás (GPS). listo(true) si se pudo. */
    fun guardarAqui(ctx: Context, nombre: String, listo: (Boolean) -> Unit) {
        AntiRobo.ubicacion(ctx) { loc ->
            if (loc == null) { listo(false); return@ubicacion }
            val g = guardados().put(clave(nombre), JSONArray().put(loc.latitude).put(loc.longitude))
            prefs.edit().putString("lugares_nombres", g.toString()).apply()
            listo(true)
        }
    }

    /** Busca una dirección con el Geocoder de Android. Responde en el hilo principal. */
    fun buscarDireccion(ctx: Context, direccion: String, listo: (Pair<Double, Double>?) -> Unit) {
        if (!Geocoder.isPresent()) { listo(null); return }
        Thread {
            val r = try {
                @Suppress("DEPRECATION")
                Geocoder(ctx, Locale("es", "MX")).getFromLocationName(direccion, 1)?.firstOrNull()?.let { it.latitude to it.longitude }
            } catch (_: Exception) { null }
            main.post { listo(r) }
        }.start()
    }

    fun agregar(ctx: Context, texto: String, nombreLugar: String, lat: Double, lon: Double, alSalir: Boolean): RecordatorioLugar {
        val r = RecordatorioLugar((System.currentTimeMillis() % 1_000_000).toInt() + 5_000_000, texto, lat, lon, 200f, nombreLugar, alSalir)
        guardar(lista() + r)
        vigilar(ctx, r)
        notificacion(ctx)
        return r
    }

    fun cancelarTodos(ctx: Context): Int {
        val l = lista()
        val lm = ctx.getSystemService(LocationManager::class.java)
        l.forEach { try { lm.removeProximityAlert(pi(ctx, it.id)) } catch (_: Exception) { } }
        guardar(emptyList())
        notificacion(ctx)
        return l.size
    }

    private fun pi(ctx: Context, id: Int) = PendingIntent.getBroadcast(ctx, id,
        Intent(ctx, LugarReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))

    @SuppressLint("MissingPermission")
    private fun vigilar(ctx: Context, r: RecordatorioLugar) {
        if (!permiso(ctx)) return
        try { ctx.getSystemService(LocationManager::class.java).addProximityAlert(r.lat, r.lon, r.radioMetros, -1, pi(ctx, r.id)) }
        catch (_: Exception) { }
    }

    /** Al prender el cel: vuelve a vigilar */
    fun reprogramar(ctx: Context) { lista().forEach { vigilar(ctx, it) }; notificacion(ctx) }

    /** Android avisa que entraste/saliste del radio (GPS). Nunca se inventa. */
    fun cruzo(ctx: Context, id: Int, entrando: Boolean) {
        val l = lista()
        val r = l.firstOrNull { it.id == id } ?: return
        if (entrando && !r.alSalir || !entrando && r.alSalir && r.dentro) {
            guardar(l.filter { it.id != id })
            try { ctx.getSystemService(LocationManager::class.java).removeProximityAlert(pi(ctx, id)) } catch (_: Exception) { }
            val titulo = if (r.alSalir) "Saliste de ${r.nombreLugar}" else "Llegaste a ${r.nombreLugar}"
            Sistema.notificar(ctx, "📍 $titulo", r.texto)
            val voz = "$titulo: ${r.texto}"
            main.post {
                if (!Ajustes.bloqueado) { Historial.agregarEfimero("assistant", "📍 $voz"); Voz.decir(voz) }
            }
            notificacion(ctx)
        } else guardar(l.map { if (it.id == id) it.copy(dentro = entrando) else it })
    }

    /** Aviso visible mientras haya recordatorios por lugar */
    private fun notificacion(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val l = lista()
        if (l.isEmpty()) { nm.cancel(NOTI); return }
        nm.createNotificationChannel(NotificationChannel(CANAL, "Recordatorios por lugar", NotificationManager.IMPORTANCE_LOW))
        val abrir = PendingIntent.getActivity(ctx, NOTI, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTI, Notification.Builder(ctx, CANAL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("📍 ULTRON: ${l.size} recordatorio${if (l.size == 1) "" else "s"} por lugar")
            .setContentText(l.joinToString(" · ") { (if (it.alSalir) "Al salir de " else "Al llegar a ") + it.nombreLugar + ": " + it.texto })
            .setOngoing(true).setContentIntent(abrir).build())
    }
}

class LugarReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Ajustes.init(ctx)
        if (!intent.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING)) return
        Lugares.cruzo(ctx, intent.getIntExtra("id", -1), intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false))
    }
}
