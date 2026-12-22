package mx.ultron.voz

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.RemoteViews

/**
 * El reactor del widget: vive cuando hay voz y se muere cuando no. Aquí van los estados y los tiempos;
 * el dibujo (reactor, glow, partículas) está en ReactorDibujo.
 * No abre el micrófono: EscuchaService le avisa lo que oye (voz, volumen, silencio) y Voz cuándo habla ULTRON.
 * Todo corre en el hilo principal. Android no deja usar ObjectAnimator en un widget, así que se dibuja cuadro por cuadro.
 */
object Reactor {
    enum class Estado { IDLE_OFF, WAKEUP, LISTENING, SPEAKING, DYING }

    const val PRENDER_MS = 1_200L      // de apagado a encendido
    const val REVIVIR_MS = 600L        // lo mismo pero rápido, si se estaba muriendo
    const val PALIDO_MS = 5_000L       // sin voz: pasa a pálido
    const val MUERTE_MS = 15_000L      // sin voz: se apaga
    const val DOBLE_CLIC_MS = 350L
    private const val DESVANECER_MS = 500L   // encendido -> pálido
    private const val APAGON_MS = 600L       // como si se le fuera la luz
    private const val CHISPA_MS = 350L
    private const val ADIOS_MS = 2_000L      // cuánto se queda "SE DURMIÓ..." antes de "DORMIDO"
    private const val RESPIRA_CADA_MS = 10_000L   // dormido: un parpadeo muy tenue
    private const val RESPIRA_MS = 1_400L
    private const val CUADRO_MS = 50L
    private const val CUADRO_LENTO_MS = 100L      // pálido o respirando: no hace falta más
    private const val TAPADO_MS = 1_000L          // si no se ve, no dibuja: solo cuenta

    var estado = Estado.IDLE_OFF
        private set
    private var desde = 0L
    /** DYING ya en su apagón final (0 = todavía no) */
    private var apagonDesde = 0L
    private var ultimaVoz = 0L
    private var prenderDura = PRENDER_MS
    private var chispaDesde = 0L
    private var respiraDesde = 0L
    private var picadoDesde = 0L
    private var oyendo = false
    private var volumen = 0f          // 0 = bajito, 1 = fuerte
    private var volumenSuave = 0f
    private var glowSuave = 0f
    private var fase = 0f             // en qué parte del latido va (0..1)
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
        programar()
    }

    /** Pusieron o quitaron un widget */
    fun buscarWidgets() {
        val c = ctx ?: return
        ids = AppWidgetManager.getInstance(c)?.getAppWidgetIds(ComponentName(c, ReactorWidget::class.java)) ?: IntArray(0)
    }

    /** Se oyó voz: si se estaba muriendo, cancela la muerte al instante */
    fun voz() {
        if (!Ajustes.escuchaActiva) return   // lo mandaste a dormir: sigue así hasta "despierta" o que lo piques
        oyendo = true
        ultimaVoz = ahora()
        when (estado) {
            Estado.IDLE_OFF -> prender(PRENDER_MS)
            Estado.DYING -> prender(REVIVIR_MS)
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

    /** Picaste el widget dormido */
    fun despertar() {
        picadoDesde = ahora()
        ultimaVoz = ahora()
        prender(PRENDER_MS)
    }

    /** El cerebro ya despertó: de pálido a encendido */
    fun encender() {
        if (!Ajustes.escuchaActiva || EscuchaService.instancia == null || estado == Estado.SPEAKING) return
        ultimaVoz = ahora()
        prender(REVIVIR_MS)
    }

    /** ¿Lo acaban de despertar de un toque? Entonces el segundo toque es un doble clic. */
    fun recienPicado() = picadoDesde > 0 && ahora() - picadoDesde < DOBLE_CLIC_MS + 150

    /** Con apagón animado: "SE DURMIÓ..." */
    fun dormir() {
        oyendo = false; volumen = 0f
        if (estado == Estado.IDLE_OFF || apagonDesde > 0) return
        cambiar(Estado.DYING)
        apagonDesde = ahora()
    }

    /** Se apagó la escucha: apagado de una vez */
    fun apagar() {
        oyendo = false; volumen = 0f
        if (!Voz.hablando) cambiar(Estado.IDLE_OFF)   // si está hablando, se apaga al terminar
    }

    private fun empezoAHablar() { oyendo = false; volumen = 0f; cambiar(Estado.SPEAKING) }

    private fun terminoDeHablar() {
        if (estado != Estado.SPEAKING) return
        ultimaVoz = ahora()
        // Sin micrófono prendido no puede decir "ESCUCHANDO": se duerme
        if (EscuchaService.instancia != null && Ajustes.escuchaActiva) cambiar(Estado.LISTENING) else dormir()
    }

    // ================= Estados =================
    private fun prender(ms: Long) { prenderDura = ms; cambiar(Estado.WAKEUP) }

    private fun cambiar(e: Estado) {
        estado = e
        desde = ahora()
        apagonDesde = 0L
        respiraDesde = 0L
        if (e == Estado.IDLE_OFF) { glowSuave = 0f; dibujar() }
        programar(if (e == Estado.IDLE_OFF) RESPIRA_CADA_MS else 0)
    }

    /** Lo que cambia solo con el tiempo */
    private fun avanzar(t: Long) {
        val sinVoz = if (oyendo) 0L else t - ultimaVoz
        when (estado) {
            Estado.WAKEUP -> if (t - desde >= prenderDura) { cambiar(Estado.LISTENING); chispaDesde = t; fase = 0f; glowSuave = 1f }
            Estado.LISTENING -> if (sinVoz >= PALIDO_MS) { cambiar(Estado.DYING); fase = 0.5f }
            Estado.DYING ->
                if (apagonDesde > 0) { if (t - apagonDesde >= ADIOS_MS) cambiar(Estado.IDLE_OFF) }
                else if (sinVoz >= MUERTE_MS) apagonDesde = t
            else -> { }
        }
    }

    private fun programar(ms: Long = if (estado == Estado.IDLE_OFF) RESPIRA_CADA_MS else 0) {
        h.removeCallbacks(ticR)
        if (ids.isNotEmpty()) h.postDelayed(ticR, ms)
    }

    private fun seVe(c: Context) =
        c.getSystemService(PowerManager::class.java)?.isInteractive != false && !Sistema.appVisible   // con ULTRON abierto queda tapado

    private fun tic() {
        val c = ctx ?: return
        val t = ahora()
        val seVe = seVe(c)
        if (estado == Estado.IDLE_OFF) { respirar(t, seVe); return }
        avanzar(t)
        if (estado == Estado.IDLE_OFF) return   // ya se dibujó dormido y quedó programado
        if (seVe) { mover(t); dibujar() }
        ultimoTic = t
        programar(when {
            !seVe -> TAPADO_MS
            estado == Estado.DYING && apagonDesde == 0L -> CUADRO_LENTO_MS
            else -> CUADRO_MS
        })
    }

    /** Dormido: cada 10 s un parpadeo rojo muy tenue, para que se vea que sigue vivo */
    private fun respirar(t: Long, seVe: Boolean) {
        if (respiraDesde == 0L && seVe) respiraDesde = t
        val acabo = !seVe || t - respiraDesde >= RESPIRA_MS
        if (acabo) respiraDesde = 0L
        if (seVe) dibujar()
        programar(if (acabo) RESPIRA_CADA_MS else CUADRO_LENTO_MS)
    }

    // ================= Animación =================
    private fun entre(a: Float, b: Float, x: Float) = a + (b - a) * x.coerceIn(0f, 1f)

    /** Cuánto lleva sin voz, de 0 (hablando) a 1 (5 s) */
    private fun callado(t: Long) = if (oyendo) 0f else ((t - ultimaVoz).toFloat() / PALIDO_MS).coerceIn(0f, 1f)

    private fun mover(t: Long) {
        val dt = (t - ultimoTic).coerceIn(0, 200)
        volumenSuave += (volumen - volumenSuave) * (if (volumen > volumenSuave) 0.6f else 0.15f)
        val periodo = when (estado) {
            // Fuerte: cada 0.7 s. Bajito: cada 1.5 s. Callado: cada vez más lento.
            Estado.LISTENING -> if (oyendo) entre(1500f, 700f, volumenSuave) else entre(1250f, 2500f, callado(t))
            else -> 2500f
        }
        fase = (fase + dt / periodo) % 1f
        // Fuerte: glow 120%. Bajito: 60%. Callado: de 100% a 30%.
        val meta = if (oyendo) entre(0.6f, 1.2f, volumenSuave) else entre(1f, 0.3f, callado(t))
        glowSuave += (meta - glowSuave) * 0.25f
    }

    /** bum-bum del latido: x de 0 a 1 en todo el ciclo, regresa el tamaño que se suma (0..0.08) */
    private fun latido(x: Float): Float {
        val ms = x * 1250f   // 150 sube, 150 baja a la mitad, 100 pausa, 150 sube, 400 baja, 300 pausa
        fun suave(k: Float) = k * k * (3 - 2 * k)
        return when {
            ms < 150 -> entre(0f, 0.08f, suave(ms / 150))
            ms < 300 -> entre(0.08f, 0.03f, suave((ms - 150) / 150))
            ms < 400 -> 0.03f
            ms < 550 -> entre(0.03f, 0.08f, suave((ms - 400) / 150))
            ms < 950 -> entre(0.08f, 0f, suave((ms - 550) / 400))
            else -> 0f
        }
    }

    /** Un solo golpe débil al principio del ciclo (muriendo) */
    private fun golpeDebil(x: Float) = if (x < 0.2f) Math.sin(Math.PI * x / 0.2).toFloat() else 0f

    private fun cuadro(t: Long): Cuadro = when (estado) {
        Estado.IDLE_OFF -> {
            val r = if (respiraDesde == 0L) 0f else Math.sin(Math.PI * ((t - respiraDesde).toFloat() / RESPIRA_MS).coerceIn(0f, 1f)).toFloat()
            Cuadro(palido = 0.35f * r, glow = 0.2f * r)
        }
        Estado.WAKEUP -> prendiendo((t - desde).toFloat() * PRENDER_MS / prenderDura)
        Estado.LISTENING -> {
            val b = latido(fase)
            val fuerza = b / 0.08f
            Cuadro(palido = 1f, encendido = 1f,
                brillo = 0.62f + 0.42f * glowSuave + 0.14f * fuerza,
                escala = 1f + b,
                glow = glowSuave * (0.65f + 0.35f * fuerza),
                anillo = fase, particulas = 12f, humo = 1f,
                chispa = if (chispaDesde > 0 && t - chispaDesde < CHISPA_MS) 1f - (t - chispaDesde).toFloat() / CHISPA_MS else 0f)
        }
        // Vibra: 1.0 -> 1.03 -> 1.0 cada 100 ms, con 3 ondas que salen y se borran
        Estado.SPEAKING -> Cuadro(palido = 1f, encendido = 1f, brillo = 1.5f,
            escala = if ((t / CUADRO_MS) % 2 == 0L) 1f else 1.03f,
            glow = 1f, particulas = 12f, humo = 1f, ondas = true)
        Estado.DYING -> {
            val sin = (t - ultimaVoz - PALIDO_MS).toFloat() / (MUERTE_MS - PALIDO_MS)
            val b = golpeDebil(fase)
            if (apagonDesde == 0L) Cuadro(palido = 1f,
                encendido = 1f - ((t - desde).toFloat() / DESVANECER_MS).coerceIn(0f, 1f),
                brillo = 0.75f, brilloPalido = 0.9f + 0.25f * b, escala = 1f + 0.03f * b,
                glow = entre(0.3f, 0.12f, (t - desde).toFloat() / DESVANECER_MS) + 0.1f * b,
                particulas = 12f * (1f - sin.coerceIn(0f, 1f)),   // se apagan una por una
                humo = 0.6f * (1f - sin.coerceIn(0f, 1f)))
            else {
                val x = ((t - apagonDesde).toFloat() / APAGON_MS).coerceIn(0f, 1f)
                Cuadro(palido = 1f - x, brilloPalido = 0.9f * (1f - x), glow = 0.15f * (1f - x),
                    escala = 1f - 0.05f * Math.sin(Math.PI * x).toFloat())
            }
        }
    }

    /** ms de la animación completa (0 a 1200) */
    private fun prendiendo(ms: Float): Cuadro = when {
        ms < 200 -> Cuadro()
        ms < 320 -> Cuadro(palido = 1f, glow = 0.12f)     // parpadeo 1
        ms < 440 -> Cuadro()
        ms < 600 -> Cuadro(palido = 1f, glow = 0.12f)     // parpadeo 2
        ms < 900 -> { val x = (ms - 600) / 300; Cuadro(palido = 1f, brilloPalido = 1f + 0.3f * x, escala = 1f + 0.05f * x, glow = entre(0.12f, 0.4f, x), particulas = 6f * x, humo = 0.5f * x) }
        else -> { val x = ((ms - 900) / 300).coerceIn(0f, 1f); Cuadro(palido = 1f, encendido = x, brilloPalido = 1.3f, escala = 1.05f - 0.05f * x, glow = entre(0.4f, 1f, x), particulas = 6f + 6f * x, humo = 0.5f + 0.5f * x) }
    }

    private fun textoYColor(t: Long): Pair<String, Int> {
        val dormido = "ULTRON DORMIDO" to Color.parseColor("#888888")
        return when (estado) {
            Estado.IDLE_OFF -> dormido
            Estado.WAKEUP -> if (prenderDura == PRENDER_MS && t - desde < 200) dormido else "DESPERTANDO..." to Color.parseColor("#CC5A5A")
            Estado.LISTENING -> "ESCUCHANDO..." to Color.parseColor("#FF3B3B")
            Estado.SPEAKING -> "ULTRON HABLA..." to Color.WHITE
            Estado.DYING -> if (apagonDesde > 0) "ULTRON SE DURMIÓ..." to Color.parseColor("#888888")
                else "MURIENDO..." to Color.parseColor("#A05050")
        }
    }

    // ================= Mandar el cuadro al widget =================
    fun dibujar() {
        val c = ctx ?: return
        if (ids.isEmpty()) return
        val t = ahora()
        val q = cuadro(t)
        val (texto, color) = textoYColor(t)
        val rv = RemoteViews(c.packageName, R.layout.widget_reactor)
        rv.setImageViewBitmap(R.id.reactorGlow, ReactorDibujo.glow(q, t))
        rv.setImageViewBitmap(R.id.reactorImagen, ReactorDibujo.reactor(c, q))
        rv.setImageViewBitmap(R.id.reactorParticulas, ReactorDibujo.particulas(q, t))
        rv.setTextViewText(R.id.reactorTexto, texto)
        rv.setTextColor(R.id.reactorTexto, color)
        rv.setOnClickPendingIntent(R.id.reactorFondo, alPicar(c))
        try { AppWidgetManager.getInstance(c).updateAppWidget(ids, rv) } catch (_: Exception) { }
    }

    /** Dormido = lo despierta. Despierto = ClicActivity (1 toque abre la app, 2 lo duermen). */
    private fun alPicar(c: Context): PendingIntent {
        val f = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val dormido = estado == Estado.IDLE_OFF || apagonDesde > 0
        // Sin permiso de micrófono (o bloqueado) no se puede despertar desde aquí: abre la app
        val puede = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED && !Ajustes.bloqueado
        return when {
            dormido && puede -> PendingIntent.getForegroundService(c, 50,
                Intent(c, EscuchaService::class.java).setAction(EscuchaService.ACCION_DESPERTAR), f)
            dormido -> PendingIntent.getActivity(c, 51, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), f)
            else -> PendingIntent.getActivity(c, 52, Intent(c, ClicActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION), f)
        }
    }
}
