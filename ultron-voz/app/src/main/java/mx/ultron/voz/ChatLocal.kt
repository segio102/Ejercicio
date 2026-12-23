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
    /** La pregunta la hiciste con la voz: la respuesta también se dice */
    private var enVoz = false

    private fun avisar() { oyente?.invoke() }
    private fun nota(ctx: Context, t: String) = HistorialLocal.agregar(ctx, "assistant", t, local = true)

    /** Abre el chat local. Sin cerebro no deja entrar. */
    fun abrir(ctx: Context, pregunta: String? = null): Int {
        if (!Cerebro7B.instalado(ctx)) return Sistema.NO_ABRIO
        val i = Intent(ctx, ChatLocalActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pregunta != null) i.putExtra("pregunta", pregunta)
        return Sistema.abrir(ctx, i, "ULTRON CODE", avisar = false)
    }

    /** Al entrar: lo va prendiendo */
    fun entrar(ctx: Context) {
        Cerebro7B.enChat = true
        if (Ajustes.pensando7B && !Cerebro7B.trabajando) {
            Ajustes.pensando7B = false
            nota(ctx, "La vez pasada tu cel cerró ULTRON mientras yo pensaba. Cierra otras apps antes de preguntarme, compa.")
        }
        if (Cerebro7B.trabajando) { avisar(); return }
        if (Cerebro7B.estado != Cerebro7B.Estado.LISTO) { estado = "Despertando a ULTRON CODE…"; aviso = Cerebro7B.pocaMemoria(ctx) ?: "" } else estado = ""
        Cerebro7B.iniciar(ctx) { e -> if (!Cerebro7B.trabajando) { estado = e ?: ""; avisar() } }
        avisar()
    }

    fun salir() { Cerebro7B.enChat = false }

    fun mandar(ctx: Context, t: String) {
        if (parcial != null) return
        val c = ctx.applicationContext
        if (Cerebro7B.muyPesado(t, Cerebro7B.activo(c) ?: return)) { HistorialLocal.agregar(c, "user", t, local = true); nota(c, Cerebro7B.noAguanta(c)); if (enVoz) Voz.decir(Cerebro7B.noAguanta(c)); enVoz = false; avisar(); return }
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

    /** No hay otro cerebro para contestar lo que preguntaste con la voz: lo contesta este, y te lo dice */
    fun preguntar(ctx: Context, t: String): Boolean {
        if (!Cerebro7B.instalado(ctx) || parcial != null || abrir(ctx, t) != Sistema.ABIERTA) return false
        enVoz = true
        return true
    }

    /**
     * Una pregunta suelta para ULTRON CODE, sin pasar por su chat (el rescate). Cuida el calor y la RAM igual.
     * Contesta en el hilo principal: lo que dijo, o null y por qué no.
     */
    fun deUna(ctx: Context, t: String, listo: (String?, String?) -> Unit) {
        val c = ctx.applicationContext
        val no = when {
            parcial != null -> "ULTRON CODE está contestando otra cosa"
            Cerebro7B.muyPesado(t, Cerebro7B.activo(c) ?: Qwen.Q7) -> "ULTRON CODE no aguanta eso"
            Calor.nivel(c) == Calor.Nivel.MUCHO -> "tu cel está muy caliente para ULTRON CODE"
            else -> null
        }
        if (no != null) { listo(null, no); return }
        parcial = ""; estado = "Contestando en el otro chat…"; porCalor = false
        Ajustes.pensando7B = true
        main.postDelayed(termometro, 5000)
        avisar()
        Cerebro7B.preguntar(c, listOf(Mensaje("user", t, false)), object : Cerebro7B.Oye {
            override fun leyendo(pct: Int) { }
            override fun escribiendo(texto: String, rapidez: Double) { }      // esta respuesta sale en el chat de ULTRON, no aquí
            override fun fin(como: Cerebro7B.Fin, texto: String) {
                parcial = null; estado = ""
                Ajustes.pensando7B = false
                main.removeCallbacks(termometro)
                avisar()
                if (texto.isNotEmpty() && (como == Cerebro7B.Fin.ACABO || como == Cerebro7B.Fin.SE_LLENO)) listo(texto, null)
                else listo(null, if (porCalor) "tu cel se calentó y paré a ULTRON CODE" else if (como == Cerebro7B.Fin.PARADO) "paraste a ULTRON CODE" else "ULTRON CODE se trabó")
            }
        })
    }

    fun parar() { enVoz = false; Cerebro7B.parar(); estado = "Parando…"; avisar() }

    private fun acabo(c: Context, como: Cerebro7B.Fin, texto: String) {
        parcial = null; estado = ""
        Ajustes.pensando7B = false
        main.removeCallbacks(termometro)
        if (texto.isNotEmpty()) HistorialLocal.agregar(c, "assistant", DisenoKit.completarMensaje(texto))
        if (enVoz && como == Cerebro7B.Fin.ACABO) Voz.decir(if ("```" in texto) "Listo, compa. Ahí está el código." else texto.take(600))
        enVoz = false
        when (como) {
            Cerebro7B.Fin.ACABO -> if (texto.isEmpty()) nota(c, "No me salió nada, compa. Dímelo de otra forma.")
            Cerebro7B.Fin.SE_LLENO -> nota(c, "Se me acabó el espacio. Dime \"sigue\" y continúo.")
            Cerebro7B.Fin.PARADO -> if (porCalor) nota(c, Calor.alto(c))
            Cerebro7B.Fin.MUY_LARGO -> nota(c, Cerebro7B.noAguanta(c))
            Cerebro7B.Fin.SIN_RAM -> nota(c, "Lo paré: se iba a pasar de ${"%.1f".format(java.util.Locale.US, (Cerebro7B.activo(c) ?: Qwen.Q7).ramMaxima / 1e9).removeSuffix(".0")} GB de RAM. Cierra otras apps y pregúntame otra vez.")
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
    // Skill ultron-gama-baja
    private const val BAJAR = "(?:baja|bajar|bajame|descarga|descargar|descargame|instala|instalar|ponme|pon|quiero)"
    private const val USAR = "(?:usa|usar|cambia|cambiate|pasa|pasate|activa|prende)"
    private val LIGERO = Regex("$YO($BAJAR|$USAR) (?:(?:a|al|el|tu|mi|un|de) )*(?:cerebro )?(?:local )?(?:ligero|(?:$QWEN )?(?:tres b|3b|uno punto cinco|1 5b))$FIN")
    private val COMPLETO = Regex("$YO($BAJAR|$USAR) (?:(?:a|al|el|tu|mi|un|de) )*(?:cerebro (?:local )?completo|(?:cerebro )?(?:$QWEN )?(?:7b|siete b))$FIN")
    private val GAMA_BAJA = Regex("$YO(?:(?:activa|prende|pon|ponte|usa|entra) )?(?:(?:el|en|al) )?(?:(?:modo|skill|ultron) )*(?:(?:para|de) )?gama baja$FIN")
    private val NO_GAMA_BAJA = Regex("$YO(?:(?:quita|apaga|desactiva|sal de|salte de|sal del) (?:el )?modo gama baja|(?:(?:activa|prende|pon|ponte en|usa) )?(?:el )?modo gama alta)$FIN")
    private const val CODE = "ultron (?:code|cod|kode|kod|coud|cold)"
    private val BAJA_CODE = Regex("$YO(?:baja|bajar|bajame|descarga|descargar|descargame|instala|instalar) (?:(?:a|al|el) )?$CODE$FIN")
    private val ABRE_CODE = Regex("$YO(?:abre|abrir|usa|usar|pon|ponte|cambia|cambiate|pasa|pasate|entra) (?:(?:a|al|en|el|modo|con) )*$CODE$FIN|^(?:oye )?(?:ultron )?(?:code|kode)$")
    private val A_ULTRON = Regex("$YO(?:usa|cambia a|pasa a|regresa a|vuelve a|regresame a) ultron$")
    private val ABRE = Regex("$YO(?:abre|abrir|usa|usar|pon|ponte|cambia|cambiate|pasa|pasate|entra) (?:(?:a|al|en|el|tu|mi|modo|ultron|con) )*(cerebro local|$QWEN(?: 7b| siete b)?|cerebro $QWEN|ultron local|chat local|local)$FIN")
    private val ONLINE = Regex("$YO(?:usa|usar|cambia|cambiate|pasa|pasate|ponte|pon|regresa) (?:(?:a|al|en|el|modo|cerebro|ultron) )*(?:online|en linea|onlain)$FIN")
    private val CODIGO = Regex("$YO(?:haz|hazme|crea|creame|escribe|escribeme|programa|programame|genera|generame) (?:un |una |el |la )?(?:codigo|script|funcion|programita|macro) .{3,}$")
    private val NO_CODIGO = Regex("\\bcodigo (?:postal|qr|de barras|penal|civil)\\b")

    /** El ligero que ya tengas, o el que le toca a tu RAM */
    private fun elLigero(ctx: Context) = Qwen.values().lastOrNull { it.ligero && it.instalado(ctx) } ?: Cerebro7B.ligero(ctx)

    /** "Modo gama baja": ve cuánta RAM hay y pone el ligero. Con 8 GB o más pregunta, porque ese cel sí aguanta el completo. */
    private fun modoGamaBaja(ctx: Context) {
        val q = elLigero(ctx)
        if (q.instalado(ctx)) { Cerebro7B.usar(q); Comandos.responder(Cerebro7B.puesto(ctx, q)); return }
        if (Cerebro7B.recomendado(ctx).ligero || bajando(ctx)) { poner(ctx, q, bajarlo = true); return }
        Comandos.preguntar("Compa, tu cel tiene ${Cerebro7B.gb(ctx)} GB, sí aguanta el completo. ¿Te bajo de todos modos el ligero? Pesa ${q.pesa}.", "Va, compa. Lo dejo como está.") { poner(ctx, q, bajarlo = true) }
    }

    private fun bajando(ctx: Context) = Descarga7B.paso(ctx) in listOf(Descarga7B.Paso.BAJANDO, Descarga7B.Paso.ESPERANDO, Descarga7B.Paso.REVISANDO)

    /** Usa [q], o lo baja si no está. Primero revisa la RAM. */
    private fun poner(ctx: Context, q: Qwen, bajarlo: Boolean) {
        Comandos.responder(when {
            q.instalado(ctx) -> { Cerebro7B.usar(q); if (bajarlo) "Ya lo tienes, compa. Ya estoy usando el cerebro ${q.apodo}." else "Listo, compa. Ya uso el cerebro ${q.apodo}." }
            bajando(ctx) && Descarga7B.cual() == q -> "Ya lo estoy bajando, compa. Va en ${Descarga7B.pct(ctx)} por ciento."
            !bajarlo -> Cerebro7B.porQueNo(ctx, q) ?: "No tienes el cerebro ${q.apodo}, compa. Di: baja el cerebro ${q.apodo}."
            else -> Descarga7B.empezar(ctx, q) ?: ((if (Cerebro7B.gamaBaja(ctx)) "Compa, vi que tu cel tiene ${Cerebro7B.gb(ctx)}GB, te bajo el cerebro ligero para que no se trabe. " else "Va, compa. ") +
                (if (Descarga7B.enDatos(ctx)) "Empiezo en cuanto tengas WiFi, porque pesa ${q.pesa}." else "Estoy bajando el cerebro ${q.apodo}: pesa ${q.pesa}."))
        })
    }

    /** true = era de esto */
    fun comando(ctx: Context, c: String, original: String): Boolean {
        val usuario = { Historial.agregar("user", original, local = true) }
        val hay = Cerebro7B.instalado(ctx)
        val m = ABRE.find(c)
        val pideLigero = LIGERO.find(c); val pideCompleto = COMPLETO.find(c)
        when {
            c.matches(GAMA_BAJA) -> { usuario(); modoGamaBaja(ctx) }
            c.matches(NO_GAMA_BAJA) -> { usuario(); poner(ctx, Qwen.Q7, bajarlo = false) }
            pideLigero != null -> { usuario(); poner(ctx, elLigero(ctx), pideLigero.groupValues[1].matches(Regex(BAJAR))) }
            pideCompleto != null -> { usuario(); poner(ctx, Qwen.Q7, pideCompleto.groupValues[1].matches(Regex(BAJAR))) }
            c.matches(BAJA) || c.matches(BAJA_CODE) -> {
                usuario()
                if (hay) Comandos.responder("Ya lo tienes, compa. Di: usa ULTRON CODE.")
                else poner(ctx, if (Descarga7B.bajado(ctx) > 0) Descarga7B.cual() else Cerebro7B.recomendado(ctx), bajarlo = true)
            }
            c.matches(ABRE_CODE) -> { usuario(); Comandos.responder(if (abrir(ctx) == Sistema.ABIERTA) "Listo, compa. Ya estás en ULTRON CODE." else "${Cerebro7B.PRIMERO}.") }
            m != null -> {
                if (hay) { usuario(); if (abrir(ctx) == Sistema.ABIERTA) Comandos.responder("Listo, compa. Ya estás en ULTRON CODE.") }
                // "Cerebro local" también es el chico, el que contesta por voz: si ese está, es ese
                else if (m.groupValues[1].let { it == "cerebro local" || it == "local" } && (UltronBrainLocal.disponible(ctx) || Ajustes.groqActivo)) return false
                else { usuario(); Comandos.responder("${Cerebro7B.PRIMERO}.") }
            }
            c.matches(ONLINE) || c.matches(A_ULTRON) -> { usuario(); Comandos.responder(Cerebro.usarGroq(ctx)) }
            hay && !GroqTurbo.activo(ctx) && c.matches(CODIGO) && !NO_CODIGO.containsMatchIn(c) -> { usuario(); if (abrir(ctx, original) == Sistema.ABIERTA) Comandos.responder("Va, compa. Te lo hago en ULTRON CODE.") }
            else -> return false
        }
        return true
    }
}
