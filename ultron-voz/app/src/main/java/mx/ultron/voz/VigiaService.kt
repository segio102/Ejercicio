package mx.ultron.voz

import android.accessibilityservice.AccessibilityService
import android.annotation.TargetApi
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import java.time.ZoneId

/**
 * Skill "Vigilar a Claude": cada 3 minutos mira Termux y, si Claude Code se paró, le escribe que siga.
 * Siempre con su notificación y su botón "Apagar". Solo escribe con Termux al frente y con el cuadro de Claude a la vista;
 * lo revisa otra vez antes de escribir y otra antes del Enter. Permisos, menús, contraseñas y la terminal sola no se tocan: se avisan.
 */
class VigiaService : Service() {
    companion object {
        @Volatile var instancia: VigiaService? = null
            private set
        private const val CANAL = "vigia"
        private const val NOTI_ID = 61
        private const val NO_PUDE = "No pude escribirle a Claude"
        private const val APAGAR = "mx.ultron.voz.VIGIA_APAGAR"
        /** Si tocaste la pantalla hace menos de esto, no se mete */
        private const val USANDO = 2 * Vigilante.MIN
        private const val NADIE = 5 * Vigilante.MIN

        fun iniciar(c: Context) {
            if (!Ajustes.vigilar || instancia != null || Vigia.alReiniciar(c)) return
            try { c.startForegroundService(Intent(c, VigiaService::class.java)) }
            catch (_: Exception) { Vigia.avisar(c, "Vigilar a Claude se detuvo", "Android cerró a Ultron. Toca aquí para que siga vigilando.") }
        }
        /** Le hablaste o le escribiste a Ultron: es como si hubieras tocado la pantalla */
        fun uso() { instancia?.let { it.ultimoToque = SystemClock.elapsedRealtime() } }
        fun detener(c: Context) { instancia?.soltar(); c.stopService(Intent(c, VigiaService::class.java)) }
    }

    private val h = Handler(Looper.getMainLooper())
    private var cpu: PowerManager.WakeLock? = null
    private var ocupado = false
    private var ultimoToque = 0L
    private var miToque = 0L
    private var abrio = 0L
    private var paro = 0L
    private var alFrente = false
    private val revisarR = Runnable { revisar() }
    private val ventanaR = Runnable { velo() }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        Ajustes.init(this)
        if (i?.action == APAGAR) { Vigia.apagar(this, "La apagaste"); stopSelf(); return START_NOT_STICKY }
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTI_ID, notificacion(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(NOTI_ID, notificacion())
        } catch (_: Exception) {
            Vigia.avisar(this, "Vigilar a Claude se detuvo", "Android cerró a Ultron. Toca aquí para que siga vigilando.")
            stopSelf(); return START_NOT_STICKY
        }
        if (!Ajustes.vigilar || Vigia.alReiniciar(this)) { stopSelf(); return START_NOT_STICKY }
        if (instancia == null) {
            instancia = this
            ultimoToque = SystemClock.elapsedRealtime()
            registerReceiver(pantalla, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) })
            h.postDelayed(revisarR, 4_000)
        }
        return START_STICKY
    }

    override fun onDestroy() { soltar(); super.onDestroy() }

    /** Lo deja todo como estaba: la pantalla, el brillo y la batería */
    fun soltar() {
        h.removeCallbacksAndMessages(null)
        quitarVelo()
        try { unregisterReceiver(pantalla) } catch (_: Exception) { }
        try { if (cpu?.isHeld == true) cpu?.release() } catch (_: Exception) { }
        cpu = null; ocupado = false
        if (instancia === this) instancia = null
    }

    // ================= Notificación =================
    private fun notificacion(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CANAL, "Vigilar a Claude", NotificationManager.IMPORTANCE_LOW))
        val apagar = PendingIntent.getService(this, 62, Intent(this, VigiaService::class.java).setAction(APAGAR), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val t = Vigia.lineaYCuenta(this)
        return Notification.Builder(this, CANAL).setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("Vigilando a Claude").setContentText(t)
            .setStyle(Notification.BigTextStyle().bigText(t)).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(Vigia.aAjustes(this))
            .addAction(Notification.Action.Builder(null, "Apagar", apagar).build()).build()
    }

    private fun pinta(t: String) {
        Vigia.linea(this, t)
        if (Ajustes.vigilar) try { getSystemService(NotificationManager::class.java).notify(NOTI_ID, notificacion()) } catch (_: Exception) { }
    }

    /** Se anota y se avisa una vez, no en cada revisión */
    private fun unaVez(e: Vigilante.Estado, clave: String, titulo: String, texto: String) {
        if (e.aviso == clave) return
        e.aviso = clave
        Vigia.anotar(this, titulo)
        Vigia.avisar(this, titulo, texto)
    }

    // ================= Pantalla prendida, solo con Termux al frente =================
    private var veloV: View? = null
    private var veloDe: AccessibilityService? = null
    private val lp = WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, 0, PixelFormat.TRANSPARENT).apply { gravity = Gravity.TOP or Gravity.START }

    /** Ya se puede ver Termux: revisa en un momento, sin esperar los 3 minutos */
    fun pronto() { h.removeCallbacks(revisarR); h.postDelayed(revisarR, 3_000) }

    /** Si apagas la pantalla, ya no se mantiene prendida. Si la desbloqueas, la estás usando: los 5 minutos empiezan otra vez. */
    private val pantalla = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_USER_PRESENT) {
            uso()
            Vigia.guardar(c, Vigia.estado(c).apply { desde = System.currentTimeMillis(); vistas = 0 })
        }
        velo(); cambioVentana()
    } }

    fun cambioVentana() { h.removeCallbacks(ventanaR); h.postDelayed(ventanaR, 600) }

    /** Un punto transparente de 1 pixel: no tapa nada ni recibe toques, solo se entera de que tocaste. Con Termux al frente mantiene la pantalla prendida y con poco brillo. */
    private fun velo() {
        val s = UltronAccessibilityService.instancia ?: return quitarVelo()
        val termux = !Ajustes.bloqueado && !candado() && getSystemService(PowerManager::class.java).isInteractive && s.enTermux()
        if (termux && !alFrente) pronto()
        alFrente = termux
        val oscuro = termux && SystemClock.elapsedRealtime() - ultimoToque > 60_000
        val base = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        val flags = if (termux) base or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else base
        val brillo = if (oscuro) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (veloV != null && veloDe === s && lp.flags == flags && lp.screenBrightness == brillo) return
        lp.flags = flags; lp.screenBrightness = brillo
        try {
            if (veloV != null && veloDe !== s) quitarVelo()
            val v = veloV
            if (v != null) s.getSystemService(WindowManager::class.java).updateViewLayout(v, lp)
            else {
                val n = View(s)
                n.setOnTouchListener { _, m -> if (m.actionMasked == MotionEvent.ACTION_OUTSIDE && SystemClock.elapsedRealtime() > miToque) { ultimoToque = SystemClock.elapsedRealtime(); cambioVentana(); h.removeCallbacks(oscureceR); h.postDelayed(oscureceR, 62_000) }; false }
                s.getSystemService(WindowManager::class.java).addView(n, lp); veloV = n; veloDe = s
                h.postDelayed(oscureceR, 62_000)
            }
        } catch (_: Exception) { veloV = null }
    }
    private val oscureceR = Runnable { velo() }
    private fun quitarVelo() { val v = veloV ?: return; veloV = null; try { veloDe?.getSystemService(WindowManager::class.java)?.removeView(v) } catch (_: Exception) { }; veloDe = null }

    // ================= ¿Se puede? =================
    private fun candado() = getSystemService(KeyguardManager::class.java).isKeyguardLocked
    private fun llamada() = getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
    private fun usando(ms: Long) = SystemClock.elapsedRealtime() - ultimoToque < ms

    /** Ultron está haciendo algo contigo: hablando, oyéndote, mandando un mensaje o esperando que le contestes */
    private fun conUltron(): Boolean {
        if (!(Voz.hablando || EscuchaService.instancia?.oyendoAlgo() == true || MainActivity.dictando || Comandos.esperandoRespuesta() || EnviarService.instancia?.enviando == true)) { conDesde = 0; return false }
        val ya = SystemClock.elapsedRealtime()
        if (conDesde == 0L) conDesde = ya
        return ya - conDesde < 15 * Vigilante.MIN          // más de eso es que algo se quedó trabado: no se queda toda la noche esperando
    }
    private var conDesde = 0L

    /** Se pregunta justo antes de cada cosa que toca. null = adelante */
    private fun impide(s: UltronAccessibilityService): String? = when {
        !Ajustes.vigilar || instancia !== this -> "La apagaste"
        Ajustes.bloqueado || candado() -> "El cel está bloqueado"
        Platica.activa || llamada() -> "Estás hablando"
        conUltron() -> { uso(); "Estás usando a Ultron" }
        usando(USANDO) -> "Estás usando el cel"
        !s.enTermux() -> "Termux ya no está al frente"
        else -> null
    }

    // ================= La revisión =================
    private fun revisar() {
        h.removeCallbacks(revisarR)
        if (!Ajustes.vigilar) { stopSelf(); return }
        if (ocupado) { h.postDelayed(revisarR, 30_000); return }
        // Que el cel no se duerma entre una revisión y otra. Se suelta solo si esto se muere.
        val w = cpu ?: getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultron:vigia").also { it.setReferenceCounted(false); cpu = it }
        w.acquire(Vigilante.REVISA * 2)
        h.postDelayed(revisarR, Vigilante.REVISA)
        val e = Vigia.estado(this)
        val s = UltronAccessibilityService.instancia
        alFrente = s?.enTermux() == true
        velo()
        if (conUltron()) uso()
        when {
            !Vigia.hayTermux(this) -> { pinta("No tienes Termux en este cel"); unaVez(e, "TERMUX", "No encuentro Termux", "Vigilar a Claude solo funciona con la app Termux instalada.") }
            s == null || !UltronAccessibilityService.activo(this) -> { pinta("Falta activar la Accesibilidad de Ultron"); if (!usando(USANDO)) unaVez(e, "ACCESIBILIDAD", "Falta la Accesibilidad de Ultron", "Sin ella no puedo ver Termux. Toca aquí y pica Activar Accesibilidad.") }
            Ajustes.bloqueado || candado() -> { pinta("El cel está bloqueado: así no puedo ver Termux"); unaVez(e, "CANDADO", "El cel está bloqueado", "Así no puedo ver Termux ni escribir. Desbloquéalo y deja Termux abierto: mientras esté al frente, la pantalla no se apaga sola.") }
            !getSystemService(PowerManager::class.java).isInteractive -> { pinta("La pantalla está apagada: así no puedo ver Termux"); unaVez(e, "PANTALLA", "La pantalla está apagada", "Así no puedo ver Termux ni escribir. Préndela y deja Termux abierto: mientras esté al frente, no se apaga sola.") }
            Platica.activa || llamada() -> pinta("En pausa mientras hablas")
            !s.enTermux() -> buscarTermux(s)
            else -> mirar(s, e)
        }
        Vigia.guardar(this, e)
    }

    /** Termux no está al frente. Si nadie está usando el cel, lo abre; pero solo desde la pantalla de inicio o desde Ultron: cualquier otra app abierta es que la dejaste ahí. */
    private fun buscarTermux(s: UltronAccessibilityService) {
        val ya = SystemClock.elapsedRealtime()
        val hay = try { s.rootInActiveWindow?.packageName?.toString() } catch (_: Exception) { null }
        if (hay == null || hay != packageName && hay != Comandos.pantallaInicio(this)) { pinta("Esperando a que Termux esté al frente"); return }
        if (usando(NADIE) || getSystemService(AudioManager::class.java).isMusicActive || abrio > 0 && ya - abrio < 10 * Vigilante.MIN) { pinta("Esperando a que Termux esté al frente"); return }
        abrio = ya
        if (Vigia.abrirTermux(this)) { Vigia.anotar(this, "Abrí Termux porque no estaba al frente"); pinta("Abrí Termux"); h.removeCallbacks(revisarR); h.postDelayed(revisarR, 8_000) }
        else pinta("Abre Termux para poder vigilar")
    }

    private fun mirar(s: UltronAccessibilityService, e: Vigilante.Estado) {
        val v = Vigilante.ver(s.leerTermux() ?: return pinta("Esperando a que Termux esté al frente"))
        if (e.aviso in listOf("TERMUX", "ACCESIBILIDAD", "CANDADO", "PANTALLA")) e.aviso = ""
        val antes = e.limite
        val d = Vigilante.decide(v, e, System.currentTimeMillis(), ZoneId.systemDefault())
        if (e.limite.isNotEmpty() && e.limite != antes && d.por == Vigilante.Por.LIMITE)
            Vigia.anotar(this, if (v.limite?.hora.isNullOrEmpty()) "Claude avisó del límite, sin decir la hora. Espero hasta ${Vigia.hora(d.hasta)}" else "Claude avisó del límite. Espero hasta ${Vigia.hora(d.hasta)}", limite = true)
        when (d.haz) {
            Vigilante.Haz.NADA -> {
                if (d.por == Vigilante.Por.TRABAJA && e.aviso.isNotEmpty()) { e.aviso = ""; Vigia.quitarAviso(this) }      // lo que se avisó ya se resolvió; queda en el registro
                pinta(when (d.por) {
                    Vigilante.Por.TRABAJA -> "Claude está trabajando"
                    Vigilante.Por.LIMITE -> "Claude llegó a su límite. Espero hasta ${Vigia.hora(d.hasta)}"
                    Vigilante.Por.ESPERA -> "Claude se detuvo. Si no cambia, le escribo"
                    else -> "La pantalla está cambiando"
                })
            }
            Vigilante.Haz.AVISAR -> {
                val (t, x) = when (d.por) {
                    Vigilante.Por.VACIA -> "Termux no me deja leer" to Vigia.LEE_VACIO
                    Vigilante.Por.PERMISO -> "Claude te pide permiso o que escojas" to "Eso lo decides tú. No le contesté nada. Abre Termux y contéstale."
                    Vigilante.Por.CLAVE -> "Termux pide una contraseña" to "Ahí nunca escribo. Abre Termux y ponla tú."
                    Vigilante.Por.MATADA -> "Android cerró la sesión de Termux" to "Claude se cerró con ella (signal 9). Abre Termux y prende Claude otra vez. Para que no se repita: ${Vigia.PROCESOS}"
                    Vigilante.Por.NO_ESCRIBE -> NO_PUDE to "Lo intenté ${Vigilante.FALLAS} veces y no se pudo. Ya no escribo hasta que cambie la pantalla. Abre Termux, toca el cuadro de Claude y pica Prueba ahora en Ultron."
                    Vigilante.Por.SHELL -> "Claude se cerró" to "En Termux solo está la terminal. No escribí nada. Abre Claude otra vez para que siga."
                    Vigilante.Por.TEXTO_TUYO -> "Hay algo tuyo escrito en el cuadro" to "No lo toqué. Mándalo o bórralo para que siga vigilando."
                    Vigilante.Por.SIN_REACCION -> "Claude no reaccionó a mi mensaje" to "Ya no le escribo hasta ver que se mueva. Dale una vuelta a Termux."
                    Vigilante.Por.MENU_LIMITE -> "Claude pide que escojas qué hacer con el límite" to "Ahí hay opciones que cobran, así que no escogí ninguna."
                    else -> "No veo el cuadro de Claude" to "En Termux hay otra cosa abierta. No escribí nada."
                }
                pinta(t); unaVez(e, d.por.name + if (d.por == Vigilante.Por.VACIA) "" else v.huella, t, x)
            }
            Vigilante.Haz.DETENER -> {
                if (d.por == Vigilante.Por.TOPE) terminar("Ya mandé ${Vigilante.MAXIMO} mensajes esta noche", "Es el máximo, así que la apagué. Revisa cómo va Claude.")
                else terminar("Me detuve: el mismo error ${Vigilante.ERRORES} veces", "Claude marcó: " + Llaves.tapar(d.error ?: "").take(140))
            }
            else -> {
                val quien = impide(s)
                if (quien != null) { pinta("Claude se detuvo, pero espero: ${quien.replaceFirstChar { it.lowercase() }}"); return }
                if (d.haz != Vigilante.Haz.ESCAPE && paro != e.desde) Vigia.anotar(this, "Claude se paró. Sin cambios desde las ${Vigia.hora(e.desde)}", limite = v.limite != null)
                paro = e.desde
                pinta("Claude se detuvo. Le estoy escribiendo")
                Manos(s, v, d).empezar()
            }
        }
    }

    private fun terminar(titulo: String, texto: String) { Vigia.avisar(this, titulo, texto); Vigia.apagar(this, titulo) }

    // ================= Escribir: un paso a la vez, viendo la pantalla entre uno y otro =================
    private inner class Manos(val s: UltronAccessibilityService, var v: Vigilante.Pantalla, val d: Vigilante.Decision) {
        private val esperado = v.cuadro
        private val primero = v
        private var teclado = false

        fun empezar() {
            ocupado = true
            miToque = SystemClock.elapsedRealtime() + 1_500
            s.tocarTermux(v.altura)
            luego(1_800) { tocado() }
        }
        /** Alguien usa el cel o Termux ya no está: no es falla, se intenta después */
        private fun luego(ms: Long, f: () -> Unit) { h.postDelayed({ val q = impide(s); if (q != null) fin("No escribí: ${q.replaceFirstChar { it.lowercase() }}") else f() }, ms) }
        private fun mira(): Vigilante.Pantalla { v = Vigilante.ver(s.leerTermux() ?: ""); return v }

        /** No se pudo escribir: siempre avisa. A la segunda seguida ya no se intenta hasta que cambie la pantalla. */
        private fun falla(que: String, cambia: (Vigilante.Estado) -> Unit = {}) = fin(que, true) { cambia(it); Vigilante.fallo(it, primero.huella) }

        /** [anota] null = todo bien */
        private fun fin(anota: String?, avisa: Boolean = false, cambia: (Vigilante.Estado) -> Unit = {}) {
            ocupado = false
            val e = Vigia.estado(this@VigiaService); cambia(e)
            if (anota != null && Ajustes.vigilar) {
                pinta(anota)
                if (avisa) unaVez(e, "FALLA$anota", NO_PUDE, "$anota.".replace("..", "."))
                else if (e.aviso != "FALLA$anota") { e.aviso = "FALLA$anota"; Vigia.anotar(this@VigiaService, anota) }
            }
            Vigia.guardar(this@VigiaService, e)
        }

        private fun tocado() {
            mira()
            teclado = Build.VERSION.SDK_INT >= 33 && Teclado.listo(s)
            if (d.haz == Vigilante.Haz.ESCAPE) {
                if (v.ve != Vigilante.Ve.MENU_LIMITE) return fin("La pantalla cambió. No toqué nada")
                if (!(if (teclado) Teclado.tecla(s, KeyEvent.KEYCODE_ESCAPE) else s.clickPorTexto("ESC"))) return fin("No pude cerrar el menú del límite", true) { it.escapes++ }
                luego(2_500) { mira(); fin(if (v.conCuadro) "Se acabó la espera del límite. Cerré su menú sin escoger nada" else "El menú del límite no se cerró", !v.conCuadro) { it.escapes++ } }
                return
            }
            if (!v.conCuadro || v.cuadro != esperado) return fin("La pantalla cambió. No escribí nada")
            if (d.haz == Vigilante.Haz.SOLO_ENTER) return enter()
            if (!teclado && campoListo() == null) return falla("Termux no me dio el teclado. En Termux desliza la fila de teclas (ESC, CTRL) a la izquierda, para que salga su barra de texto")
            // Siempre primero una sola letra: si no sale dentro del cuadro, ese cuadro es viejo o ahí hay otra cosa, y el mensaje nunca se escribe.
            // También dice si lo que hay es tuyo o una sugerencia gris de Claude: la sugerencia desaparece con la primera letra; lo tuyo no.
            pon(",") { luego(1_000) {
                val c = Vigilante.junto(mira().cuadro)
                val salio = v.conCuadro && c.contains(',') && c != Vigilante.junto(esperado)
                // Si una vez pasada alguien tocó la pantalla justo aquí, pudo quedarse una letra de prueba: se quitan juntas
                val mias = salio && c.all { it == ',' }
                borra(if (mias) c.length else 1) {
                    if (!salio) return@borra falla("Puse una letra de prueba y no salió en el cuadro de Claude. No escribí nada más")
                    if (!mias) return@borra fin("Hay algo tuyo escrito en el cuadro. No lo toqué") { Vigilante.esTuyo(it, esperado) }
                    luego(800) { mira(); if (v.conCuadro && (v.cuadro.isEmpty() || v.cuadro == esperado)) pon(Vigilante.MENSAJE) { comprueba(0) } else fin("La pantalla cambió. No escribí nada") }
                }
            } }
        }

        /** Como teclado; si no se puede (Android 12 o menos), directo en la barra de texto de Termux: el primer Enter de esa barra pasa el texto a la terminal */
        private fun pon(t: String, sigue: () -> Unit) {
            if (teclado) { if (Teclado.texto(s, t)) sigue() else falla("Termux no recibió el texto"); return }
            val c = campoListo()
            if (c == null || !pone(c, t)) return falla("No pude usar la barra de texto de Termux")
            luego(500) { if (enterDelCampo()) sigue() else { campoTexto()?.let { pone(it, "") }; falla("No pude presionar Enter en la barra de texto de Termux") } }
        }
        /** Quita la letra de prueba. En la barra de texto, el carácter 127 es la tecla de borrar. */
        private fun borra(n: Int, sigue: () -> Unit) { if (teclado) { repeat(n) { Teclado.tecla(s, KeyEvent.KEYCODE_DEL) }; sigue() } else pon("\u007f".repeat(n), sigue) }

        /** El Enter va aparte, y solo si en el cuadro está el mensaje completo y nada más */
        private fun comprueba(veces: Int): Unit = luego(1_200) {
            mira()
            when {
                v.conCuadro && Vigilante.esNuestro(v.cuadro) -> enter()
                veces < 3 -> comprueba(veces + 1)
                else -> {
                    val c = Vigilante.junto(v.cuadro); val n = Vigilante.junto(Vigilante.MENSAJE)
                    // Quedó junto a otra cosa: se quita solo lo que se puso
                    if (teclado && v.conCuadro && c != n && c.contains(n)) repeat(Vigilante.MENSAJE.length) { Teclado.tecla(s, KeyEvent.KEYCODE_DEL) }
                    falla("El mensaje no quedó bien escrito. No lo mandé")
                }
            }
        }

        private fun enter() {
            mira()
            if (!v.conCuadro || !Vigilante.esNuestro(v.cuadro)) return fin("La pantalla cambió. No lo mandé", true)
            impide(s)?.let { return fin("No lo mandé: ${it.replaceFirstChar { x -> x.lowercase() }}") }
            val dio = if (teclado) Teclado.tecla(s, KeyEvent.KEYCODE_ENTER) else enterDelCampo()
            if (!dio) return falla("No pude presionar Enter en Termux")
            h.postDelayed({
                val t = s.leerTermux()
                fin(null) { e ->
                    val era = e.mandados
                    if (e.aviso.isNotEmpty()) { e.aviso = ""; Vigia.quitarAviso(this@VigiaService) }
                    Vigilante.mandado(e, primero, t?.let(Vigilante::ver)?.takeIf { it.ve != Vigilante.Ve.VACIA }, System.currentTimeMillis())
                    if (e.mandados > era) Vigia.anotar(this@VigiaService, "Mandé el mensaje ${e.mandados} de ${Vigilante.MAXIMO}", Vigilante.MENSAJE)
                    else Vigia.anotar(this@VigiaService, "Presioné Enter otra vez: el mensaje seguía en el cuadro")
                }
                pinta("Le escribí a Claude a las ${Vigia.hora(System.currentTimeMillis())}")
            }, 5_000)
        }

        // ===== Respaldo (Android 12 o menos, o si no se pudo como teclado): la barra de texto de Termux =====
        private fun campoTexto() = if (Build.VERSION.SDK_INT < 30) null else s.campoTermux()
        private fun campoListo(): AccessibilityNodeInfo? = campoTexto()?.takeIf { it.text.isNullOrBlank() || it.text.toString() == it.hintText?.toString() }
        private fun pone(c: AccessibilityNodeInfo, t: String) = c.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t) })
        private fun enterDelCampo(): Boolean {
            if (Build.VERSION.SDK_INT < 30) return false
            val c = s.campoTermux() ?: return false
            if (!c.isFocused) c.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            return c.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
    }

    /** Android 13+: escribir como lo hace un teclado. Aparte, para que en Android viejito nadie cargue esas clases. */
    @TargetApi(33)
    internal object Teclado {
        private fun ic(s: AccessibilityService) = s.inputMethod?.takeIf { it.currentInputStarted && it.currentInputEditorInfo?.packageName == Vigia.TERMUX }?.currentInputConnection
        fun listo(s: AccessibilityService) = try { ic(s) != null } catch (_: Exception) { false }
        fun texto(s: AccessibilityService, t: String) = try { ic(s)?.commitText(t, 1, null) != null } catch (_: Exception) { false }
        fun tecla(s: AccessibilityService, k: Int) = try {
            val c = ic(s); val ya = SystemClock.uptimeMillis()
            c?.sendKeyEvent(KeyEvent(ya, ya, KeyEvent.ACTION_DOWN, k, 0)); c?.sendKeyEvent(KeyEvent(ya, ya, KeyEvent.ACTION_UP, k, 0)); c != null
        } catch (_: Exception) { false }
    }
}
