package mx.ultron.voz

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/** El chat con el cerebro local. Vive aparte de la pantalla: si te sales, sigue contestando y lo guarda. Hilo principal. */
object ChatLocal {
    private val main = Handler(Looper.getMainLooper())
    var oyente: (() -> Unit)? = null
    /** Lo que lleva escrito, o null si no está contestando */
    var parcial: String? = null
        private set
    /** "Leyendo tu mensaje… 40%", "Escribiendo…" */
    var estado = ""
        private set
    /** Aviso de calor o de poca memoria */
    var aviso = ""
        private set
    private var porCalor = false

    private fun avisar() { oyente?.invoke() }
    private fun nota(ctx: Context, t: String) = HistorialLocal.agregar(ctx, "assistant", t, local = true)

    /** Abre el chat local. Sin cerebro no deja entrar. */
    fun abrir(ctx: Context, pregunta: String? = null): Int {
        if (!Cerebro7B.instalado(ctx)) return Sistema.NO_ABRIO
        val i = Intent(ctx, ChatLocalActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pregunta != null) i.putExtra("pregunta", pregunta)
        return Sistema.abrir(ctx, i, "tu cerebro local", avisar = false)
    }

    /** Al entrar: lo va prendiendo */
    fun entrar(ctx: Context) {
        Cerebro7B.enChat = true
        if (Ajustes.pensando7B && !Cerebro7B.trabajando) {
            Ajustes.pensando7B = false
            nota(ctx, "La vez pasada tu cel cerró ULTRON mientras yo pensaba. Cierra otras apps antes de preguntarme, compa.")
        }
        if (Cerebro7B.trabajando) { avisar(); return }
        if (Cerebro7B.estado != Cerebro7B.Estado.LISTO) { estado = "Despertando el cerebro local…"; aviso = Cerebro7B.pocaMemoria(ctx) ?: "" } else estado = ""
        Cerebro7B.iniciar(ctx) { e -> if (!Cerebro7B.trabajando) { estado = e ?: ""; avisar() } }
        avisar()
    }

    fun salir() { Cerebro7B.enChat = false }

    fun mandar(ctx: Context, t: String) {
        if (parcial != null) return
        val c = ctx.applicationContext
        if (Cerebro7B.muyPesado(t)) { HistorialLocal.agregar(c, "user", t, local = true); nota(c, Cerebro7B.MUY_PESADO); avisar(); return }
        if (Calor.nivel(c) == Calor.Nivel.MUCHO) { HistorialLocal.agregar(c, "user", t, local = true); nota(c, Calor.alto(c).replace("Lo paré, compa: tu", "Ahorita no, compa: tu")); avisar(); return }
        HistorialLocal.agregar(c, "user", t)
        parcial = ""; estado = "Leyendo tu mensaje…"; porCalor = false
        Ajustes.pensando7B = true
        main.postDelayed(termometro, 5000)
        avisar()
        Cerebro7B.preguntar(c, HistorialLocal.paraCerebro(c), object : Cerebro7B.Oye {
            override fun leyendo(pct: Int) { if (parcial != null) { estado = "Leyendo tu mensaje… $pct%"; avisar() } }
            override fun escribiendo(texto: String, rapidez: Double) { if (parcial != null) { parcial = texto; estado = "Escribiendo…" + if (rapidez > 0) " %.1f tokens por segundo".format(java.util.Locale.US, rapidez) else ""; avisar() } }
            override fun fin(como: Cerebro7B.Fin, texto: String) = acabo(c, como, texto)
        })
    }

    fun parar() { Cerebro7B.parar(); estado = "Parando…"; avisar() }

    private fun acabo(c: Context, como: Cerebro7B.Fin, texto: String) {
        parcial = null; estado = ""
        Ajustes.pensando7B = false
        main.removeCallbacks(termometro)
        if (texto.isNotEmpty()) HistorialLocal.agregar(c, "assistant", texto)
        when (como) {
            Cerebro7B.Fin.ACABO -> if (texto.isEmpty()) nota(c, "No me salió nada, compa. Dímelo de otra forma.")
            Cerebro7B.Fin.SE_LLENO -> nota(c, "Se me acabó el espacio. Dime \"sigue\" y continúo.")
            Cerebro7B.Fin.PARADO -> if (porCalor) nota(c, Calor.alto(c))
            Cerebro7B.Fin.MUY_LARGO -> nota(c, Cerebro7B.MUY_PESADO)
            Cerebro7B.Fin.SIN_RAM -> nota(c, "Lo paré: se iba a pasar de 6 GB de RAM. Cierra otras apps y pregúntame otra vez.")
            Cerebro7B.Fin.FALLO -> nota(c, "Me trabé, compa. Cierra otras apps e intenta otra vez.")
        }
        if (como == Cerebro7B.Fin.ACABO && texto.isNotEmpty()) Skills.avisar(c, "ULTRON ya te contestó 🧠", texto.take(120))
        avisar()
    }

    /** Mientras piensa, cada 5 segundos ve qué tan caliente está el cel */
    private val termometro = object : Runnable {
        override fun run() {
            val c = Ajustes.ctx
            when (Calor.nivel(c)) {
                Calor.Nivel.MUCHO -> if (!porCalor) { porCalor = true; aviso = Calor.aviso(c); Cerebro7B.parar(); Voz.decir(Calor.aviso(c)) }
                Calor.Nivel.CALIENTE -> { val ya = aviso.contains("calentando"); aviso = Calor.aviso(c); if (!ya) Voz.decir(aviso) }
                Calor.Nivel.BIEN -> if (aviso.contains("calentando")) aviso = ""
            }
            avisar()
            main.postDelayed(this, 5000)
        }
    }

    // ================= Con la voz =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?(?:quiero )?"
    private const val QWEN = "(?:qwen|cuen|kwen|quen|qüen)"
    private const val FIN = "(?: (?:por favor|porfa|compa|jefe|ultron|otra vez))*$"
    private val BAJA = Regex("$YO(?:baja|bajar|bajame|descarga|descargar|descargame|instala|instalar) (?:(?:el|tu|mi|al|un) )?(?:cerebro (?:local|$QWEN|7b|siete b)(?: 7b| siete b| $QWEN)*|$QWEN(?: 7b| siete b)?)$FIN")
    private val ABRE = Regex("$YO(?:abre|abrir|usa|usar|pon|ponte|cambia|cambiate|pasa|pasate|entra) (?:(?:a|al|en|el|tu|mi|modo|ultron|con) )*(cerebro local|$QWEN(?: 7b| siete b)?|cerebro $QWEN|ultron local|chat local|local)$FIN")
    private val ONLINE = Regex("$YO(?:usa|usar|cambia|cambiate|pasa|pasate|ponte|pon|regresa) (?:(?:a|al|en|el|modo|cerebro|ultron) )*(?:online|en linea|onlain)$FIN")
    private val CODIGO = Regex("$YO(?:haz|hazme|crea|creame|escribe|escribeme|programa|programame|genera|generame) (?:un |una |el |la )?(?:codigo|script|funcion|programita|macro) .{3,}$")
    private val NO_CODIGO = Regex("\\bcodigo (?:postal|qr|de barras|penal|civil)\\b")

    /** true = era de esto */
    fun comando(ctx: Context, c: String, original: String): Boolean {
        val usuario = { Historial.agregar("user", original, local = true) }
        val hay = Cerebro7B.instalado(ctx)
        val m = ABRE.find(c)
        when {
            c.matches(BAJA) -> {
                usuario()
                Comandos.responder(when {
                    hay -> "Ya lo tienes, compa. Di: usa el cerebro local."
                    Descarga7B.paso(ctx) in listOf(Descarga7B.Paso.BAJANDO, Descarga7B.Paso.ESPERANDO, Descarga7B.Paso.REVISANDO) -> "Ya lo estoy bajando, compa. Va en ${Descarga7B.pct(ctx)} por ciento."
                    else -> Descarga7B.empezar(ctx) ?: if (Descarga7B.enDatos(ctx)) "Va, compa. Empiezo en cuanto tengas WiFi, porque pesa 4.7 gigas." else "Va, compa. Estoy bajando el cerebro local: son 4.7 gigas."
                })
            }
            m != null -> {
                if (hay) { usuario(); if (abrir(ctx) == Sistema.ABIERTA) Comandos.responder("Listo, compa. Ya estás con el cerebro local.") }
                // "Cerebro local" también es el chico, el que contesta por voz: si ese está, es ese
                else if (m.groupValues[1].let { it == "cerebro local" || it == "local" } && (UltronBrainLocal.disponible(ctx) || Ajustes.groqActivo)) return false
                else { usuario(); Comandos.responder("${Cerebro7B.PRIMERO}.") }
            }
            c.matches(ONLINE) -> { usuario(); Comandos.responder(Cerebro.usarGroq(ctx)) }
            hay && !GroqTurbo.activo(ctx) && c.matches(CODIGO) && !NO_CODIGO.containsMatchIn(c) -> { usuario(); if (abrir(ctx, original) == Sistema.ABIERTA) Comandos.responder("Va, compa. Te lo hago en el chat local.") }
            else -> return false
        }
        return true
    }
}
