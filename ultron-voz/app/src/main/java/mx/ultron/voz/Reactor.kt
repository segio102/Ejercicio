package mx.ultron.voz

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.RemoteViews

/**
 * El reactor del widget: vive cuando hay voz y se muere cuando no.
 * No abre el micrófono: EscuchaService le avisa lo que oye (voz, volumen, silencio) y Voz cuándo habla ULTRON.
 * Todo corre en el hilo principal. Android no deja usar ObjectAnimator en un widget, así que se dibuja cuadro por cuadro.
 */
object Reactor {
    enum class Estado { IDLE_OFF, WAKEUP, LISTENING, SPEAKING, DYING }

    const val DESPERTANDO_MS = 800L    // pálido antes de encender
    const val PALIDO_MS = 5_000L       // sin voz: ya está pálido
    const val MUERTE_MS = 15_000L      // sin voz: se apaga
    const val APAGON_MS = 500L         // el brillo baja a 0
    private const val ADIOS_MS = 2_000L      // cuánto se queda "SE DURMIÓ..." antes de "DORMIDO"
    private const val CUADRO_MS = 80L
    private const val TAPADO_MS = 1_000L   // si no se ve, no dibuja: solo cuenta
    private const val LADO = 360

    var estado = Estado.IDLE_OFF
        private set
    /** DYING ya en su apagón final */
    private var apagonDesde = 0L
    private var desde = 0L
    private var ultimaVoz = 0L
    private var oyendo = false
    private var volumen = 0f          // 0 = susurro, 1 = fuerte
    private var volumenSuave = 0f
    private var nivel = 0f            // 0 = apagado, 1 = pálido, 2 = encendido
    private var fase = 0.0            // en qué parte del latido va (0..1)
    private var ultimoTic = 0L
    private var ctx: Context? = null
    private var ids = IntArray(0)
    private val h = Handler(Looper.getMainLooper())
    private val ticR = Runnable { tic() }

    private fun ahora() = SystemClock.uptimeMillis()

    // ================= Avisos de afuera =================
    /** Se puede llamar muchas veces */
    fun iniciar(c: Context) {
        if (ctx == null) {
            ctx = c.applicationContext
            Voz.oyente { habla -> if (habla) empezoAHablar() else terminoDeHablar() }
        }
        buscarWidgets()
        dibujar()
        programar(0)
    }

    /** Pusieron o quitaron un widget */
    fun buscarWidgets() {
        val c = ctx ?: return
        ids = AppWidgetManager.getInstance(c)?.getAppWidgetIds(ComponentName(c, ReactorWidget::class.java)) ?: IntArray(0)
    }

    /** Se oyó voz: revive al instante si se estaba muriendo */
    fun voz() {
        if (!Ajustes.escuchaActiva) return   // le dijiste "duérmete": sigue dormido hasta "despierta"
        oyendo = true
        ultimaVoz = ahora()
        when (estado) {
            Estado.IDLE_OFF -> cambiar(Estado.WAKEUP)
            Estado.DYING -> if (apagonDesde > 0) cambiar(Estado.WAKEUP) else { nivel = 2f; cambiar(Estado.LISTENING) }
            else -> { }
        }
    }

    /** Volumen de la voz, de 0 a 1 */
    fun volumen(v: Float) { volumen = v.coerceIn(0f, 1f) }

    /** Dejaste de hablar: empieza la cuenta de la muerte */
    fun silencio() {
        volumen = 0f
        if (!oyendo) return
        oyendo = false
        ultimaVoz = ahora()
    }

    /** Picaste el widget muerto */
    fun despertar() {
        ultimaVoz = ahora()
        cambiar(Estado.WAKEUP)
    }

    /** Se apagó la escucha: apagado de una vez */
    fun apagar() {
        oyendo = false; volumen = 0f
        if (Voz.hablando) return   // se apaga cuando termine de hablar
        cambiar(Estado.IDLE_OFF)
    }

    private fun empezoAHablar() { oyendo = false; volumen = 0f; cambiar(Estado.SPEAKING) }

    private fun terminoDeHablar() {
        if (estado != Estado.SPEAKING) return
        ultimaVoz = ahora()
        // Sin micrófono prendido no puede decir "ESCUCHANDO": se apaga
        if (EscuchaService.instancia != null && Ajustes.escuchaActiva) cambiar(Estado.LISTENING)
        else { cambiar(Estado.DYING); apagonDesde = ahora() }
    }

    // ================= Estados =================
    private fun cambiar(e: Estado) {
        if (e == estado && e != Estado.WAKEUP) return
        estado = e
        desde = ahora()
        apagonDesde = 0L
        if (e == Estado.IDLE_OFF) { h.removeCallbacks(ticR); nivel = 0f; dibujar() }   // quieto: no gasta nada
        else programar(0)
    }

    /** Lo que cambia solo con el tiempo */
    private fun avanzar(t: Long) {
        val sinVoz = if (oyendo) 0L else t - ultimaVoz
        when (estado) {
            Estado.WAKEUP -> if (t - desde >= DESPERTANDO_MS) cambiar(if (oyendo) Estado.LISTENING else Estado.DYING)
            Estado.LISTENING -> if (sinVoz >= PALIDO_MS) { nivel = 1f; cambiar(Estado.DYING) }   // ya se veía pálido: sin brinco
            Estado.DYING ->
                if (apagonDesde > 0) { if (t - apagonDesde >= ADIOS_MS) cambiar(Estado.IDLE_OFF) }
                else if (sinVoz >= MUERTE_MS) apagonDesde = t
            else -> { }
        }
    }

    private fun programar(ms: Long) {
        h.removeCallbacks(ticR)
        if (ids.isNotEmpty() && estado != Estado.IDLE_OFF) h.postDelayed(ticR, ms)
    }

    private fun tic() {
        val c = ctx ?: return
        val t = ahora()
        avanzar(t)
        if (estado == Estado.IDLE_OFF) return
        val prendida = c.getSystemService(PowerManager::class.java)?.isInteractive != false
        val seVe = prendida && !Sistema.appVisible   // con ULTRON abierto el widget queda tapado
        if (seVe) { mover(t); dibujar() }
        ultimoTic = t
        programar(if (seVe) CUADRO_MS else TAPADO_MS)
    }

    // ================= Cómo se ve =================
    /** Un cuadro ya calculado */
    private class Cuadro(val palido: Float, val encendido: Float, val brillo: Float, val escala: Float, val sacudida: Boolean, val ondas: Boolean)

    private fun mover(t: Long) {
        val dt = (t - ultimoTic).coerceIn(0, 200)
        volumenSuave += (volumen - volumenSuave) * (if (volumen > volumenSuave) 0.7f else 0.25f)
        // Muriendo late cada vez más lento: de cada 1.2 s a cada 3 s
        val periodo = if (estado == Estado.DYING)
            1200 + 1800 * ((t - ultimaVoz - PALIDO_MS).toFloat() / (MUERTE_MS - PALIDO_MS)).coerceIn(0f, 1f) else 1200f
        fase = (fase + dt / periodo) % 1.0
        periodoActual = periodo
        val meta = when (estado) {
            Estado.IDLE_OFF -> 0f
            Estado.WAKEUP -> 1f
            Estado.LISTENING, Estado.SPEAKING -> 2f
            Estado.DYING -> 1f
        }
        val paso = dt / 300f   // cambia de imagen en 0.3 s
        nivel = if (nivel < meta) minOf(meta, nivel + paso) else maxOf(meta, nivel - paso)
    }
    private var periodoActual = 1200f

    /** bum-bum: dos golpes de 0.24 s al principio de cada latido */
    private fun latido(): Float {
        val ms = (fase * periodoActual).toFloat()
        fun golpe(en: Float, fuerza: Float) = if (ms < en || ms > en + 240) 0f else fuerza * Math.sin(Math.PI * (ms - en) / 240).toFloat()
        return golpe(0f, 1f) + golpe(260f, 0.7f)
    }

    private fun cuadro(t: Long): Cuadro {
        val p = nivel.coerceIn(0f, 1f)
        val e = (nivel - 1f).coerceIn(0f, 1f)
        val b = latido()
        return when (estado) {
            Estado.IDLE_OFF -> Cuadro(0f, 0f, 1f, 1f, false, false)
            Estado.WAKEUP -> Cuadro(p, e, 1f, 1f, false, false)
            Estado.LISTENING -> {
                // Fuerte = más brillo, susurro = menos. Sin voz se va apagando hasta quedar pálido a los 5 s.
                val seVa = if (oyendo) 0f else ((t - ultimaVoz).toFloat() / PALIDO_MS).coerceIn(0f, 1f)
                val brillo = (0.7f + 0.65f * volumenSuave + 0.12f * b) * (1f - 0.55f * seVa)
                // el último medio segundo ya se cruza con la imagen pálida
                Cuadro(p, e * (1f - ((seVa - 0.9f) / 0.1f).coerceIn(0f, 1f)), brillo, 1f + 0.08f * b, false, false)
            }
            Estado.SPEAKING -> Cuadro(p, e, 1.5f, 1.02f, true, true)
            Estado.DYING -> {
                val queda = if (apagonDesde == 0L) 1f else 1f - ((t - apagonDesde).toFloat() / APAGON_MS).coerceIn(0f, 1f)
                Cuadro(p * queda, e * queda, (0.85f + 0.35f * b) * queda, 1f + 0.05f * b * queda, false, false)
            }
        }
    }

    private fun textoYColor(): Pair<String, Int> = when (estado) {
        Estado.IDLE_OFF -> "ULTRON DORMIDO" to Color.parseColor("#888888")
        Estado.WAKEUP -> "DESPERTANDO..." to Color.parseColor("#CC5A5A")
        Estado.LISTENING -> "ESCUCHANDO..." to Color.parseColor("#FF3B3B")
        Estado.SPEAKING -> "ULTRON HABLA..." to Color.WHITE
        Estado.DYING -> if (apagonDesde > 0) "ULTRON SE DURMIÓ..." to Color.parseColor("#888888")
            else "MURIENDO..." to Color.parseColor("#A05050")
    }

    // ================= Dibujo =================
    private var imgApagado: Bitmap? = null
    private var imgPalido: Bitmap? = null
    private var imgEncendido: Bitmap? = null
    private var lienzo: Bitmap? = null
    private val pincel = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val linea = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.parseColor("#FF2020") }

    private fun imagen(c: Context, id: Int) = BitmapFactory.decodeResource(c.resources, id, BitmapFactory.Options().apply { inScaled = false })

    private fun pintarImagen(cv: Canvas, b: Bitmap, alfa: Float, brillo: Float, donde: RectF) {
        if (alfa <= 0.01f) return
        pincel.alpha = (alfa * 255).toInt().coerceIn(0, 255)
        pincel.colorFilter = if (brillo == 1f) null else ColorMatrixColorFilter(ColorMatrix().apply { setScale(brillo, brillo, brillo, 1f) })
        cv.drawBitmap(b, null as Rect?, donde, pincel)
    }

    private fun bitmap(c: Context, t: Long): Bitmap {
        val a = imgApagado ?: imagen(c, R.drawable.reactor_apagado).also { imgApagado = it }
        val p = imgPalido ?: imagen(c, R.drawable.reactor_palido).also { imgPalido = it }
        val e = imgEncendido ?: imagen(c, R.drawable.reactor_encendido).also { imgEncendido = it }
        val b = lienzo ?: Bitmap.createBitmap(LADO, LADO, Bitmap.Config.ARGB_8888).also { lienzo = it }
        val q = cuadro(t)
        val cv = Canvas(b)
        b.eraseColor(Color.TRANSPARENT)
        val centro = LADO / 2f
        val r = centro * q.escala
        val dx = if (q.sacudida) (Math.random() * 10 - 5).toFloat() else 0f
        val dy = if (q.sacudida) (Math.random() * 10 - 5).toFloat() else 0f
        val donde = RectF(centro - r + dx, centro - r + dy, centro + r + dx, centro + r + dy)
        if (q.palido < 1f) pintarImagen(cv, a, 1f, 1f, donde)
        // El pálido viene muy oscuro para un widget chiquito: se sube para que se note
        val brilloPalido = if (estado == Estado.LISTENING) 0.85f else q.brillo.coerceAtMost(1.2f)   // al cruzarse entra con su brillo de reposo
        if (q.encendido < 1f) pintarImagen(cv, p, q.palido, 1.9f * brilloPalido, donde)
        pintarImagen(cv, e, q.encendido, q.brillo, donde)
        if (q.ondas) ondas(cv, centro, t)
        return b
    }

    /** Ondas de voz rojas que salen del reactor */
    private fun ondas(cv: Canvas, centro: Float, t: Long) {
        for (k in 0..2) {
            val av = ((t / 900f) + k / 3f) % 1f
            val radio = centro * (0.72f + 0.24f * av)
            linea.alpha = (230 * (1 - av)).toInt()
            linea.strokeWidth = 5f - 3f * av
            val pasos = 90
            val camino = Path()
            for (i in 0..pasos) {
                val g = 2 * Math.PI * i / pasos
                val rr = radio + 5f * Math.sin(g * 12 + t / 60.0 + k * 2).toFloat()
                val x = centro + rr * Math.cos(g).toFloat(); val y = centro + rr * Math.sin(g).toFloat()
                if (i == 0) camino.moveTo(x, y) else camino.lineTo(x, y)
            }
            camino.close()
            cv.drawPath(camino, linea)
        }
    }

    fun dibujar() {
        val c = ctx ?: return
        if (ids.isEmpty()) return
        val (texto, color) = textoYColor()
        val rv = RemoteViews(c.packageName, R.layout.widget_reactor)
        rv.setImageViewBitmap(R.id.reactorImagen, bitmap(c, ahora()))
        rv.setTextViewText(R.id.reactorTexto, texto)
        rv.setTextColor(R.id.reactorTexto, color)
        rv.setOnClickPendingIntent(R.id.reactorFondo, alPicar(c))
        try { AppWidgetManager.getInstance(c).updateAppWidget(ids, rv) } catch (_: Exception) { }
    }

    /** Muerto = lo despierta. Encendido = abre la app. */
    private fun alPicar(c: Context): PendingIntent {
        val f = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val muerto = estado == Estado.IDLE_OFF || apagonDesde > 0
        // Sin permiso de micrófono no se puede despertar desde aquí: la app lo pide
        val puede = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        return if (muerto && puede && !Ajustes.bloqueado)
            PendingIntent.getForegroundService(c, 50, Intent(c, EscuchaService::class.java).setAction(EscuchaService.ACCION_DESPERTAR), f)
        else PendingIntent.getActivity(c, 51, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f)
    }
}
