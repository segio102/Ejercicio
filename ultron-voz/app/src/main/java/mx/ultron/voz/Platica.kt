package mx.ultron.voz

import android.annotation.SuppressLint
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * HABLAR CON ULTRON: te escucha, piensa, contesta hablando y vuelve a abrir el micrófono solo, hasta que le picas "Terminar plática".
 * Aquí van las reglas, sin nada de Android, para poder probarlas. Quien hace las cosas es [Manos].
 *
 * Nunca se queda pegada: [latido] corre 4 veces por segundo, mira qué está pasando DE VERDAD (¿suena la voz?, ¿sigue pensando?) y cada estado tiene su límite.
 */
internal class PlaticaReglas(private val m: Manos) {
    enum class Estado { APAGADA, ESCUCHO, PIENSO, HABLO }
    enum class Fin { PEDIDO, DESPEDIDA, SILENCIO, RUIDO, SEGUNDO_PLANO, LLAMADA, SIN_PERMISO, MIC_OCUPADO, SIN_RED, SIN_OIDO }
    enum class Falla { NO_ENTENDI, SILENCIO, PERMISO, MIC, RED, OTRA }

    interface Manos {
        /** Milisegundos, siempre para adelante */
        val ahora: Long
        val visible: Boolean
        val llamada: Boolean
        /** Está diciendo algo, o esperando su audio */
        val habla: Boolean
        /** De verdad está saliendo sonido */
        val suena: Boolean
        /** Cuántas letras está diciendo */
        val letras: Int
        val piensa: Boolean
        /** Cambia cuando el cerebro del cel va avanzando */
        val avance: Int
        /** Lo más que se espera a que piense esta pregunta */
        val esperaPensar: Long
        fun abrirMic()
        fun cerrarMic()
        /** El mismo camino que lo que escribes: comandos y el modelo que escogiste */
        fun mandar(t: String)
        /** "No te escuché bien, repítemelo." */
        fun repetir()
        fun callarVoz()
        fun callarCerebro()
        /** Se tardó de más en pensar */
        fun tardo()
        fun pintar()
        fun acabo(por: Fin)
    }

    var estado = Estado.APAGADA
        private set
    val activa get() = estado != Estado.APAGADA
    /** Ya dijiste algo y falta lo demás */
    var oyendoAlgo = false
        private set
    /** Lo que lleva oído */
    var oido = ""
        private set
    val micAbierto get() = abierto
    /** Está diciendo "No te escuché bien, repítemelo." */
    var repite = false
        private set

    private var abierto = false
    private var listo = false
    private var callaste = false
    private var abreA = 0L
    private var senal = 0L          // la última señal del reconocedor
    private var desde = 0L          // cuándo empezó el estado
    private var quieto = 0L         // desde cuándo no piensa ni habla
    private var sonido = 0L         // la última vez que de verdad sonó
    private var ultimoAvance = 0
    private var ultimasLetras = 0
    private var silencios = 0
    private var ruidos = 0
    private var fallas = 0

    fun empezar() {
        if (activa) return
        silencios = 0; ruidos = 0; fallas = 0
        m.callarVoz()
        escuchar(0)
    }

    fun terminar(por: Fin = Fin.PEDIDO) {
        if (!activa) return
        cierra()
        estado = Estado.APAGADA
        m.acabo(por)
    }

    /** Callar: deja de hablar (o de pensar) y te vuelve a escuchar */
    fun callar() {
        if (estado != Estado.HABLO && estado != Estado.PIENSO) return
        m.callarCerebro(); m.callarVoz()
        escuchar(PAUSA)
    }

    private fun cierra() { if (abierto) { abierto = false; m.cerrarMic() }; oyendoAlgo = false; listo = false; callaste = false; oido = "" }

    private fun a(e: Estado) { repite = false; estado = e; desde = m.ahora; quieto = m.ahora; sonido = m.ahora; ultimoAvance = m.avance; m.pintar() }

    /** [pausa]: que se acabe el eco de su propia voz antes de abrir el micrófono */
    private fun escuchar(pausa: Long) { cierra(); a(Estado.ESCUCHO); abreA = m.ahora + pausa }

    // ================= Lo que avisa el reconocedor =================
    fun listo() { if (!abierto) return; listo = true; senal = m.ahora; m.pintar() }
    fun empezoVoz() { if (!abierto) return; oyendoAlgo = true; senal = m.ahora }
    fun parcial(t: String) { if (!abierto || t.isBlank()) return; oyendoAlgo = true; oido = t; senal = m.ahora; m.pintar() }
    fun callaste() { if (!abierto) return; callaste = true; senal = m.ahora }

    fun oyo(t: String) {
        if (!abierto) return
        if (t.isBlank()) { fallo(if (oyendoAlgo) Falla.NO_ENTENDI else Falla.SILENCIO); return }
        cierra()
        silencios = 0; ruidos = 0; fallas = 0
        a(Estado.PIENSO)
        m.mandar(t.trim())
    }

    fun fallo(f: Falla) {
        if (!abierto) return
        val habloAlguien = oyendoAlgo
        cierra()
        when {
            f == Falla.PERMISO -> terminar(Fin.SIN_PERMISO)
            f == Falla.SILENCIO || f == Falla.NO_ENTENDI && !habloAlguien -> { fallas = 0; if (++silencios >= SILENCIOS) terminar(Fin.SILENCIO) else escuchar(CORTA) }
            f == Falla.NO_ENTENDI -> {
                silencios = 0; fallas = 0
                if (++ruidos >= RUIDOS) { terminar(Fin.RUIDO); return }
                a(Estado.HABLO)
                repite = true
                m.pintar()
                m.repetir()
            }
            ++fallas >= FALLAS -> terminar(when (f) { Falla.MIC -> Fin.MIC_OCUPADO; Falla.RED -> Fin.SIN_RED; else -> Fin.SIN_OIDO })
            else -> escuchar(500L * fallas)
        }
    }

    /** El reconocedor pidió otra vuelta (ya sin su modo sin internet): no cuenta como falla */
    fun otraVez() { if (abierto) escuchar(CORTA) }

    // ================= El reloj =================
    fun latido() {
        if (!activa) return
        if (!m.visible) { terminar(Fin.SEGUNDO_PLANO); return }
        if (m.llamada) { terminar(Fin.LLAMADA); return }
        val t = m.ahora
        when (estado) {
            Estado.ESCUCHO -> when {
                // Va a hablar (un aviso, una respuesta que llegó tarde): fuera el micrófono, para que no se oiga a sí mismo
                m.habla -> { cierra(); a(Estado.HABLO) }
                !abierto -> if (t >= abreA) { abierto = true; senal = t; m.abrirMic(); if (abierto) m.pintar() }
                !listo && t - senal > SIN_ABRIR -> fallo(Falla.OTRA)
                listo && t - senal > (if (callaste) SIN_RESULTADO else if (oyendoAlgo) HABLANDO else CALLADO) ->
                    if (oido.isNotBlank()) oyo(oido) else if (callaste || oyendoAlgo) fallo(Falla.OTRA) else fallo(Falla.SILENCIO)
            }
            Estado.PIENSO -> when {
                m.habla -> a(Estado.HABLO)
                m.piensa -> {
                    quieto = t
                    if (m.avance != ultimoAvance) { ultimoAvance = m.avance; desde = t }
                    if (t - desde > m.esperaPensar) { m.callarCerebro(); a(Estado.HABLO); m.tardo() }
                }
                // Un comando que no dijo nada, o que contesta después
                t - quieto > NADA -> escuchar(0)
            }
            Estado.HABLO -> {
                if (!m.habla) { if (m.piensa) a(Estado.PIENSO) else if (t - quieto >= PAUSA) escuchar(0); return }
                quieto = t
                if (m.suena) sonido = t
                if (m.letras != ultimasLetras) { ultimasLetras = m.letras; desde = t }      // ya dice otra cosa
                // La voz no avisó que ya acabó, o su audio nunca llegó. El texto ya está en el chat.
                if (t - sonido > SIN_SONIDO || t - desde > SIN_SONIDO + m.letras * POR_LETRA) { m.callarVoz(); escuchar(PAUSA) }
            }
            Estado.APAGADA -> {}
        }
    }

    companion object {
        /** Silencios seguidos para dejar la plática */
        const val SILENCIOS = 3
        const val RUIDOS = 5
        const val FALLAS = 4
        const val PAUSA = 500L
        const val CORTA = 250L
        /** Sin pensar ni hablar después de tu comando */
        const val NADA = 1500L
        const val SIN_ABRIR = 6000L
        const val SIN_RESULTADO = 9000L
        const val HABLANDO = 20_000L
        const val CALLADO = 12_000L
        const val SIN_SONIDO = 25_000L
        const val POR_LETRA = 130L
    }
}

/** La plática de verdad: el micrófono de Android, la voz y los comandos de siempre */
object Platica {
    const val NO_TE_OI = "No te escuché bien, repítemelo."
    /** Se le agrega a las reglas del cerebro cuando la pregunta te la oyó */
    const val REGLA = "Esta pregunta te la hizo hablando y tu respuesta se va a oír: contesta como en una plática, natural y directo, en 1 a 3 frases cortas, sin listas, tablas, símbolos ni direcciones. Solo si pide un código, un archivo o un texto largo, dáselo completo."

    private val h = Handler(Looper.getMainLooper())
    private var vista: PlaticaVista? = null
    private var sr: SpeechRecognizer? = null
    /** Los avisos de un micrófono que ya se cerró no cuentan */
    private var turno = 0
    private var limite = 0L
    @Volatile private var prendida = false
    private var suenaA = 0L
    private var sonaba = false

    /** ¿Están platicando? Se lee también fuera del hilo principal. */
    val activa get() = prendida
    /** Te está oyendo, o te acaba de pedir que repitas: la pregunta de "sí o no" te espera */
    val oyendo get() = prendida && (reglas.oyendoAlgo || reglas.estado == PlaticaReglas.Estado.HABLO)

    private val manos = object : PlaticaReglas.Manos {
        override val ahora get() = SystemClock.elapsedRealtime()
        override val visible get() = Sistema.appVisible && vista != null
        override val llamada get() = (Ajustes.ctx.getSystemService(AudioManager::class.java)?.mode ?: AudioManager.MODE_NORMAL) in listOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)
        override val habla get() = Voz.hablando
        override val suena: Boolean get() { val t = ahora; if (t - suenaA > 900 || t < suenaA) { suenaA = t; sonaba = Voz.suena }; return sonaba }
        override val letras get() = Voz.letras
        override val piensa get() = Historial.pensando
        override val avance get() = CerebroLocal.parcial.length
        override val esperaPensar get() = limite
        override fun abrirMic() = this@Platica.abrirMic()
        override fun cerrarMic() { turno++; try { sr?.cancel() } catch (_: Exception) { } }
        override fun mandar(t: String) = this@Platica.mandar(t)
        override fun repetir() = Voz.decir(NO_TE_OI)
        override fun callarVoz() = Voz.parar()
        override fun callarCerebro() { if (Historial.pensando) Cerebro.callar() else Rescate.callar() }
        override fun tardo() = Comandos.responder("Me tardé de más y no salió la respuesta. Pregúntame otra vez.")
        override fun pintar() { vista?.pintar() }
        override fun acabo(por: PlaticaReglas.Fin) = this@Platica.acabo(por)
    }
    internal val reglas = PlaticaReglas(manos)

    private val late = object : Runnable { override fun run() { if (!prendida) return; reglas.latido(); if (prendida) h.postDelayed(this, 250) } }
    // En cuanto empieza a hablar se cierra el micrófono, sin esperar al reloj
    private val alHablar: (Boolean) -> Unit = { if (it) reglas.latido() }

    /** Ya hay permiso y quien escuche (los revisa [PlaticaVista]) */
    internal fun empezar(v: PlaticaVista) {
        if (prendida) return
        vista = v
        prendida = true
        Rescate.mudo = false
        EscuchaService.instancia?.pausar()
        Voz.oyente(alHablar)
        v.abrir()
        reglas.empezar()
        h.removeCallbacks(late); h.post(late)
    }
    fun callar() = reglas.callar()
    fun terminar() = reglas.terminar()
    /** Saliste de la pantalla */
    fun alSalir() = reglas.terminar(PlaticaReglas.Fin.SEGUNDO_PLANO)

    // ================= Lo que dijiste =================
    private val ADIOS = Regex("^(?:(?:ya|bueno|ok|okey|gracias|muchas) )*(?:adios|hasta luego|nos vemos|bye|(?:eso|es|seria) (?:es )?todo|ya estuvo|(?:termina|terminar|terminamos|acaba|cierra|corta) (?:la |esta )?(?:platica|conversacion))(?: (?:gracias|ultron|por hoy|por ahora))*$")

    private fun mandar(dicho: String) {
        val v = vista ?: return
        // "Oye Ultron, ¿qué hora es?": aquí ya no hace falta la palabra, pero la costumbre queda
        val c = normalizar(dicho)
        val sinClave = WakeWord.comando(c)
        val t = if (sinClave.isNullOrEmpty()) dicho else WakeWord.comandoOriginal(dicho, sinClave)
        if (!Comandos.esperandoRespuesta() && normalizar(t).matches(ADIOS)) { reglas.terminar(PlaticaReglas.Fin.DESPEDIDA); return }
        // El código y los archivos tardan más
        limite = if (Cerebro.que(t) == Cerebro.Pide.CODIGO) 200_000L else 100_000L
        Comandos.procesar(v.a, t, porVoz = true)
    }

    // ================= El micrófono =================
    @SuppressLint("MissingPermission")
    private fun abrirMic() {
        val v = vista ?: return
        val mio = ++turno
        fun vale() = mio == turno && prendida
        try {
            val rec = sr ?: SpeechRecognizer.createSpeechRecognizer(v.a).also { sr = it }
            rec.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { if (vale()) reglas.listo() }
                override fun onBeginningOfSpeech() { if (vale()) reglas.empezoVoz() }
                override fun onRmsChanged(r: Float) { }
                override fun onBufferReceived(b: ByteArray?) { }
                override fun onEndOfSpeech() { if (vale()) reglas.callaste() }
                override fun onEvent(t: Int, p: Bundle?) { }
                override fun onPartialResults(r: Bundle?) { if (vale()) reglas.parcial(texto(r)) }
                override fun onResults(r: Bundle?) { if (vale()) { Oido.bien(); Comandos.oyo(r); reglas.oyo(texto(r)) } }
                override fun onError(e: Int) { if (vale()) error(e) }
            })
            rec.startListening(Oido.preparar(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, v.a.packageName)))
        } catch (e: Exception) {
            Log.w("ULTRON", "Plática, micrófono: ${e.javaClass.simpleName}")
            soltar()
            h.post { if (vale()) reglas.fallo(PlaticaReglas.Falla.OTRA) }
        }
    }
    private fun texto(r: Bundle?) = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
    private fun soltar() { try { sr?.destroy() } catch (_: Exception) { }; sr = null }

    private fun error(e: Int) {
        if (Oido.fallo(e)) { reglas.otraVez(); return }
        val f = when (e) {
            SpeechRecognizer.ERROR_NO_MATCH -> PlaticaReglas.Falla.NO_ENTENDI
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> PlaticaReglas.Falla.SILENCIO
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> PlaticaReglas.Falla.PERMISO
            SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> PlaticaReglas.Falla.MIC
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> PlaticaReglas.Falla.RED
            else -> PlaticaReglas.Falla.OTRA
        }
        // El que se atoró no se vuelve a usar
        if (f == PlaticaReglas.Falla.MIC || f == PlaticaReglas.Falla.OTRA) soltar()
        reglas.fallo(f)
    }

    // ================= Se acabó =================
    private fun acabo(por: PlaticaReglas.Fin) {
        prendida = false
        turno++
        h.removeCallbacks(late)
        Voz.quitarOyente(alHablar)
        soltar()
        // Si todavía piensa, la respuesta llega al chat, pero callada
        Rescate.mudo = Historial.pensando
        Comandos.olvidarPregunta()
        val v = vista
        vista = null
        v?.cerrar()
        // "Abriendo YouTube" sí se acaba de oír al irte; una respuesta larga, no
        if (por != PlaticaReglas.Fin.SEGUNDO_PLANO || Voz.letras > 90) Voz.parar()
        val aviso = when (por) {
            PlaticaReglas.Fin.PEDIDO, PlaticaReglas.Fin.SEGUNDO_PLANO, PlaticaReglas.Fin.LLAMADA -> null
            PlaticaReglas.Fin.DESPEDIDA -> "Sale. Aquí ando cuando me ocupes."
            PlaticaReglas.Fin.SILENCIO -> "Ya no te oí, así que apagué el micrófono. Pica Hablar con Ultron y le seguimos."
            PlaticaReglas.Fin.RUIDO -> "Hay mucho ruido y no te escucho bien. Acércate al micrófono y pica Hablar con Ultron otra vez."
            PlaticaReglas.Fin.SIN_PERMISO -> PlaticaVista.SIN_PERMISO
            PlaticaReglas.Fin.MIC_OCUPADO -> "Otra app está usando el micrófono. Ciérrala y pica Hablar con Ultron otra vez."
            PlaticaReglas.Fin.SIN_RED -> if (hayInternet()) "El reconocedor de voz no tuvo conexión. Inténtalo otra vez, o escríbeme aquí." else "Me quedé sin internet. Revisa tu conexión y le seguimos."
            PlaticaReglas.Fin.SIN_OIDO -> "Tu celular no pudo pasar tu voz a texto. Actualiza la app de Google e inténtalo otra vez. Mientras, escríbeme aquí."
        }
        if (aviso != null) {
            Historial.agregarEfimero("assistant", aviso)      // se ve, pero no llena el historial
            Voz.decir(aviso)
        }
        // La palabra "Ultron" vuelve a jalar; mientras esté hablando, se espera sola
        EscuchaService.instancia?.reanudar()
    }
}
