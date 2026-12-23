package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Ajustes > 🧠 CEREBRO y Ajustes > AVISOS */
class CerebroAjustes(private val a: Activity, private val cerebro: LinearLayout, private val avisos: LinearLayout) {
    private val dp = a.resources.displayMetrics.density
    private var estado: TextView? = null
    private var pintadoCon = ""

    private fun txt(c: LinearLayout, t: String, tam: Float = 16f, color: String = "#FFFFFF") = TextView(a).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); setPadding(0, (10 * dp).toInt(), 0, 0)
    }.also { c.addView(it) }

    private fun boton(c: LinearLayout, t: String, rojo: Boolean = false, click: () -> Unit) = c.addView(Button(a).apply {
        text = t; setTextColor(Color.WHITE); backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (rojo) "#FF1A1A" else "#330000"))
        setOnClickListener { click() }
    }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (56 * dp).toInt()).apply { topMargin = (10 * dp).toInt() })

    private fun interruptor(c: LinearLayout, t: String, si: Boolean, se: Boolean = true, cambiar: (Boolean) -> Unit) = c.addView(Switch(a).apply {
        text = t; textSize = 16f; setTextColor(Color.WHITE); minHeight = (52 * dp).toInt(); isChecked = si; isEnabled = se
        val rojo = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Color.parseColor("#FF1A1A"), Color.parseColor("#888888")))
        thumbTintList = rojo; trackTintList = rojo
        setOnCheckedChangeListener { _, on -> cambiar(on) }
    })

    private fun textoEstado(): String {
        val m = ModeloCerebro.instalado(a)
        val v = if (DescargaCerebro.activa()) DescargaCerebro.avance(a) else null
        return "Estado: " + when {
            !ModeloCerebro.sePuede() -> "tu celular es de 32 bits, no es compatible"
            v != null -> "descargando… ${v.texto}"
            m == null -> "No descargado"
            else -> when (UltronBrainLocal.estado(a)) {
                UltronBrainLocal.Estado.CARGANDO -> "Cargando…"
                UltronBrainLocal.Estado.FALLO -> "Descargado, pero no inició. ${UltronBrainLocal.NO_ALCANZA}"
                UltronBrainLocal.Estado.LISTO -> "Descargado y activo"
                else -> "Descargado (en reposo, se activa al hablarle)"
            } + "\n${m.nombre} · ${m.quien} · ${m.pesa}"
        }
    }

    /** Se llama cada segundo mientras se ve Ajustes: el estado cambia solo */
    fun pintar(todo: Boolean = false) {
        val clave = "${ModeloCerebro.instalado(a)}|${DescargaCerebro.activa()}"
        if (todo || clave != pintadoCon) { pintadoCon = clave; armar() }
        estado?.text = textoEstado()
    }

    private fun armar() {
        cerebro.removeAllViews()
        estado = txt(cerebro, "")
        if (ModeloCerebro.instalado(a) != null) boton(cerebro, "BORRAR CEREBRO") {
            AlertDialog.Builder(a).setTitle("¿Borrar el cerebro?")
                .setMessage("Libera espacio. Para volver a usarlo hay que descargarlo de nuevo.")
                .setPositiveButton("Borrar") { _, _ -> UltronBrainLocal.borrar(a); aviso("Cerebro borrado"); pintar() }
                .setNegativeButton("Cancelar", null).show()
        } else if (Nvidia.ofreceDescarga()) boton(cerebro, if (DescargaCerebro.activa()) "VER DESCARGA" else "DESCARGAR CEREBRO", rojo = true) {
            Ajustes.sinCerebro = false
            a.startActivity(Intent(a, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        val nombres = listOf("Mínima (0.2)", "Normal (0.7)", "Máxima (1.0): habla relajado y con bromas")
        val t = txt(cerebro, "Creatividad: ${nombres[Ajustes.creatividad]}")
        cerebro.addView(SeekBar(a).apply {
            max = 2; progress = Ajustes.creatividad; minimumHeight = (48 * dp).toInt()
            progressTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A")); thumbTintList = progressTintList
            contentDescription = "Creatividad"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, n: Int, mio: Boolean) { Ajustes.creatividad = n; t.text = "Creatividad: ${nombres[n]}" }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        interruptor(cerebro, "Cerebro local: piensa en el celular, sin internet", si = true, se = false) { }
        txt(cerebro, "Siempre activado, no se puede apagar. Sin key y sin cuenta. Si activas el Turbo Groq, este queda como respaldo.", 14f, "#AAAAAA")
        if (Oido.faltaPaquete) txt(cerebro, "⚠️ Tu celular no tiene el español para escuchar sin internet, así que Google convierte tu voz a texto en línea. " +
            "Para que tampoco eso salga del celular: Ajustes del celular > Idioma > Reconocimiento de voz de Google > Sin conexión > Español (México).", 14f, "#FFB74D")

        avisos.removeAllViews()
        interruptor(avisos, "ULTRON puede mandarme notificaciones", Ajustes.notificaciones) { on ->
            Ajustes.notificaciones = on
            if (on && !Avisos.permiso(a) && Build.VERSION.SDK_INT >= 33) a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 11)
        }
        txt(avisos, "Dile \"avísame a las 8 que tome agua\" o \"recuérdame en 10 minutos que saque la basura\". Te avisa aunque esté cerrado, con la voz de Gojo si hay internet. " +
            "Las alarmas y timers suenan siempre.", 14f, "#AAAAAA")
        boton(avisos, "Probar aviso") {
            when {
                !Ajustes.notificaciones -> aviso("Primero activa \"ULTRON puede mandarme notificaciones\".")
                !Avisos.permiso(a) -> { aviso("Da el permiso de Notificaciones y toca de nuevo.")
                    if (Build.VERSION.SDK_INT >= 33) a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 11) }
                else -> {
                    Tareas.cancelar(a, "prueba")
                    val exacta = Tareas.programar(a, "prueba", System.currentTimeMillis() + 10_000, Avisos.PRUEBA)
                    aviso("El aviso llegará en 10 segundos. Puedes salir de la app." + if (exacta) "" else " Puede tardar más: activa Alarmas exactas en PERMISOS.")
                }
            }
        }
    }

    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()
}
