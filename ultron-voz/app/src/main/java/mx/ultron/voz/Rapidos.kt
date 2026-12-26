package mx.ultron.voz

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * BOTONES RÁPIDOS de la pantalla principal: cada uno abre Modo Escuela directo en su función. También se piden por voz o en el chat, con las mismas palabras.
 * Van en una fila que se desliza de lado, para no quitarle lugar al chat.
 */
object Rapidos {
    /** Extra de EscuelaActivity: a dónde va. La página lo recibe en window.ultronIr(destino). */
    const val IR = "ir"
    const val EXPLICA = "Explícame un tema"
    const val EXAMEN = "Hazme un examen"
    const val REPASO = "Repásame lo que fallé"
    const val SEGUIR = "Seguir estudiando"
    private const val PRE = "^(?:(?:oye|ultron|por favor|ya|ahora|quiero|quiero que) )*"
    private const val FIN = "(?: (?:de la escuela|por favor|ultron))*$"

    class Uno(val ir: String, val nombre: String, val dice: String, dicho: String) { val dicho = Regex("$PRE(?:$dicho)$FIN") }
    val TODOS = listOf(
        Uno("explica", EXPLICA, "Escoge el tema y te lo explico.", "(?:explica(?:me)?|expliques|ensename|ensenes) (?:un|algun|otro) tema"),
        Uno("examen", EXAMEN, "Va tu examen.", "(?:hazme|haz|ponme|pon|dame|hacer|me hagas|empieza|abre) (?:un |otro |el |mi )?examen(?: rapido)?"),
        Uno("repaso", REPASO, "Vamos con lo que fallaste.", "(?:repasame|repasa|repasar|repasemos|vamos a repasar|me repases) (?:lo que (?:falle|fallo|he fallado|tuve mal|me equivoque)|mis errores|mis fallas)(?: hoy)?"),
        Uno("seguir", SEGUIR, "Seguimos donde ibas.", "(?:seguir|sigue|sigo|sigamos|seguimos|vamos a seguir|continuar|continua|continuemos) (?:estudiando|con mis lecciones|mis lecciones|con mi leccion)"))

    fun vale(ir: String?) = TODOS.any { it.ir == ir }
    fun intento(ctx: Context, ir: String): Intent = Intent(ctx, EscuelaActivity::class.java).putExtra(IR, ir)

    /** Dicho o escrito en el chat. null = no era de esto. */
    fun comando(c: String): Uno? = TODOS.firstOrNull { c.matches(it.dicho) }

    // ================= La fila =================
    private var toque = 0L
    /** Cuenta como el botón ESCUELA: un comando del plan GRATIS. PRO no cuenta. */
    private fun abre(a: Activity, u: Uno) {
        val ya = SystemClock.elapsedRealtime()
        if (ya - toque in 0..700L) return      // dos toques seguidos no gastan doble
        toque = ya
        if (Plan.comando()) a.startActivity(intento(a, u.ir)) else Comandos.responder(Plan.SIN_COMANDOS)
    }

    fun principal(a: Activity) {
        val dp = a.resources.displayMetrics.density
        val hablar = a.findViewById<View>(R.id.btnHablar) ?: return
        val caja = hablar.parent as? LinearLayout ?: return
        val fila = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; setPadding((6 * dp).toInt(), 0, (6 * dp).toInt(), 0) }
        for (u in TODOS) fila.addView(Button(a).apply {
            text = u.nombre; isAllCaps = false; textSize = 14f; maxLines = 1; setTextColor(Color.WHITE); minWidth = 0; minimumWidth = 0
            setPadding((14 * dp).toInt(), 0, (14 * dp).toInt(), 0)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#330000"))
            setOnClickListener { abre(a, u) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        caja.addView(HorizontalScrollView(a).apply {
            tag = "rapidos"; isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = true; setFadingEdgeLength((32 * dp).toInt())      // se ve que hay más de ese lado
            addView(fila, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }, caja.indexOfChild(hablar), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * dp).toInt()))
        Lugar(a, caja)
    }

    /**
     * Que el chat siempre tenga lugar. Pantalla baja: la foto se encoge y CEREBRO y tu plan quedan en un renglón.
     * Con el teclado abierto: solo quedan la barra de arriba, el chat y donde escribes; al cerrarlo regresa todo.
     */
    private class Lugar(a: Activity, private val caja: LinearLayout) {
        private val dp = a.resources.displayMetrics.density
        private val foto = a.findViewById<View>(R.id.cajaFoto)
        private val ojo = a.findViewById<View>(R.id.ojo)
        private val puntito = a.findViewById<TextView>(R.id.puntitoCerebro)
        private val cerebro = a.findViewById<View>(R.id.btnCerebro)
        private val plan = a.findViewById<View>(R.id.btnPlan)
        private val hablar = a.findViewById<View>(R.id.btnHablar)
        private val panel = a.findViewById<View>(R.id.panelPlatica)
        private val quedan = setOf(R.id.barraArriba, R.id.aviso, R.id.scroll, R.id.panelPlatica, R.id.barraAbajo)
        private val tapados = ArrayList<View>()
        private var chica = false
        private val fotoAlta = foto.layoutParams.height
        private val hablarAlto = hablar.layoutParams.height

        init { caja.viewTreeObserver.addOnGlobalLayoutListener { acomoda() } }

        private fun acomoda() {
            val alto = caja.height / dp
            if (alto <= 0) return
            if (panel.visibility != View.VISIBLE) {      // en la plática manda PlaticaVista
                if (alto < TECLADO) {
                    for (i in 0 until caja.childCount) caja.getChildAt(i).let { if (it.id !in quedan && it.visibility == View.VISIBLE) { tapados.add(it); it.visibility = View.GONE } }
                    return
                }
                if (tapados.isNotEmpty()) { tapados.forEach { it.visibility = View.VISIBLE }; tapados.clear() }
                if (chica != alto < BAJA) encoge(alto < BAJA)
            }
            if (chica) enRenglon()
        }

        private fun encoge(si: Boolean) {
            chica = si
            foto.layoutParams = foto.layoutParams.apply { height = if (si) (56 * dp).toInt() else fotoAlta }
            hablar.layoutParams = hablar.layoutParams.apply { height = if (si) (56 * dp).toInt() else hablarAlto }
            plan.layoutParams = (plan.layoutParams as FrameLayout.LayoutParams).apply { gravity = (if (si) Gravity.TOP else Gravity.BOTTOM) or Gravity.END; topMargin = if (si) (2 * dp).toInt() else 0 }
            puntito.maxLines = 1; puntito.ellipsize = TextUtils.TruncateAt.END
            puntito.maxWidth = if (si) (136 * dp).toInt() else Int.MAX_VALUE
            if (!si) { plan.translationX = 0f; ojo.translationX = 0f }
        }
        /** Tu plan a la izquierda de CEREBRO, y la foto en medio de lo que queda libre */
        private fun enRenglon() {
            plan.translationX = -(cerebro.width + 2 * dp)
            val libre = (puntito.right + plan.left + plan.translationX) / 2f
            ojo.translationX = libre - foto.width / 2f
        }
        private companion object { const val TECLADO = 560; const val BAJA = 700 }
    }
}
