package mx.ultron.voz

import android.app.Activity
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Ajustes > Skills: prender o apagar Imagen, Video y Diseñador, y las API Keys (cifradas) */
class SkillsAjustes(private val a: Activity) {
    companion object { val IDS = listOf("cloudflare", "zhipu", "pollinations", "runway", "replicate", "pika") }
    /** [forma] = cómo se ven sus keys, para guardarla donde va aunque hayas escogido otro. null = no se sabe */
    private class Servicio(val id: String, val nombre: String, val que: String, val donde: String, val forma: Regex? = null)

    private val servicios = listOf(
        Servicio("cloudflare", "Cloudflare", "imágenes, gratis", "Entra a dash.cloudflare.com, luego Workers AI y \"Use REST API\". Ahí creas el token y copias el Account ID. Son dos datos."),
        Servicio("zhipu", "Zhipu", "videos, gratis", "Se saca en open.bigmodel.cn, en API Keys.", Regex("[0-9a-f]{32}\\.\\w{8,40}")),
        Servicio("pollinations", "Pollinations", "imágenes y videos, con su saldo", "Se saca en enter.pollinations.ai. Es la que empieza con sk_.", Regex("sk_.+")),
        Servicio("runway", "Runway", "videos, cobra", "Se saca en dev.runwayml.com.", Regex("key_.+")),
        Servicio("replicate", "Replicate", "videos, cobra", "Se saca en replicate.com/account/api-tokens.", Regex("r8_.+")),
        Servicio("pika", "Pika", "videos, cobra", "Se saca en dev.pika.art."),
    )
    private var cual = servicios.first()

    private val campo = a.findViewById<EditText>(R.id.keySkill)
    private val cuenta = a.findViewById<EditText>(R.id.cuentaSkill)
    private val ojito = a.findViewById<Button>(R.id.btnVerSkill)
    private val cuales = a.findViewById<RadioGroup>(R.id.cualesSkill)
    private val donde = a.findViewById<TextView>(R.id.dondeSkill)
    private val estadoImagen = a.findViewById<TextView>(R.id.estadoSkillImagen)
    private val estadoVideo = a.findViewById<TextView>(R.id.estadoSkillVideo)

    private val estadoDiseno = a.findViewById<TextView>(R.id.estadoSkillDiseno)

    init {
        a.findViewById<Switch>(R.id.swSkillDiseno).apply { isChecked = Ajustes.skillDiseno; setOnCheckedChangeListener { _, on -> Ajustes.skillDiseno = on; if (!on) SkillDiseno.modo = false; pintar() } }
        a.findViewById<Switch>(R.id.swSkillImagen).apply { isChecked = Ajustes.skillImagen; setOnCheckedChangeListener { _, on -> Ajustes.skillImagen = on; pintar() } }
        a.findViewById<Switch>(R.id.swSkillVideo).apply { isChecked = Ajustes.skillVideo; setOnCheckedChangeListener { _, on -> Ajustes.skillVideo = on; pintar() } }
        for (s in servicios) cuales.addView(RadioButton(a).apply { tag = s.id; setTextColor(0xFFFFFFFF.toInt()); textSize = 16f; minHeight = (44 * a.resources.displayMetrics.density).toInt(); id = View.generateViewId() })
        cuales.setOnCheckedChangeListener { g, id -> val t = g.findViewById<RadioButton>(id)?.tag ?: return@setOnCheckedChangeListener; cual = servicios.first { it.id == t }; pintar() }
        campo.isSaveEnabled = false      // Android no guarda copia de lo que escribes aquí
        cuenta.isSaveEnabled = false
        ver(false)
        ojito.setOnClickListener { ver(campo.transformationMethod is PasswordTransformationMethod) }
        a.findViewById<Button>(R.id.btnGuardarSkill).setOnClickListener { guardar() }
        a.findViewById<Button>(R.id.btnBorrarSkill).setOnClickListener {
            campo.setText(""); cuenta.setText(""); Llaves.borrar(cual.id)
            if (cual.id == Cloudflare.id) Llaves.borrar(Cloudflare.CUENTA)
            aviso("Key de ${cual.nombre} borrada"); pintar()
        }
        marcar(servicios.firstOrNull { Llaves.de(it.id).isNotEmpty() } ?: cual)
    }

    private fun guardar() {
        val k = campo.text.toString().trim()
        val suyo = servicios.firstOrNull { it.forma?.matches(k) == true } ?: cual
        if (k.isNotEmpty() && suyo.forma?.matches(k) == false) { aviso("El texto no parece una key de ${suyo.nombre}. Revisa cuál elegiste."); return }
        if (suyo.id == Cloudflare.id) {
            val id = cuenta.text.toString().trim().lowercase()
            if (id.isEmpty() && Llaves.de(Cloudflare.CUENTA).isEmpty()) { aviso("A Cloudflare también le falta el Account ID."); return }
            if (id.isNotEmpty() && !id.matches(Regex("[0-9a-f]{32}"))) { aviso("El texto no parece un Account ID: son 32 letras y números."); return }
            // Solo corriges el Account ID: el token ya estaba
            val falla = (if (k.isEmpty() && Llaves.de(suyo.id).isNotEmpty()) null else Llaves.guardar(suyo.id, k)) ?: if (id.isEmpty()) null else Llaves.guardar(Cloudflare.CUENTA, id)
            terminar(suyo, falla)
        } else terminar(suyo, Llaves.guardar(suyo.id, k))
    }

    private fun terminar(s: Servicio, falla: String?) {
        if (falla == null) { campo.setText(""); cuenta.setText(""); ver(false); marcar(s) }
        aviso(falla ?: "Key de ${s.nombre} guardada")
    }

    private fun marcar(s: Servicio) { cual = s; cuales.check(cuales.findViewWithTag<RadioButton>(s.id).id); pintar() }
    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()

    private fun ver(si: Boolean) {
        campo.transformationMethod = if (si) HideReturnsTransformationMethod.getInstance() else PasswordTransformationMethod.getInstance()
        campo.setSelection(campo.text.length)
        ojito.text = if (si) "🙈" else "👁"
        ojito.contentDescription = if (si) "Ocultar key" else "Ver key"
    }

    private fun pintar() {
        for (s in servicios) { val k = Llaves.de(s.id); cuales.findViewWithTag<RadioButton>(s.id).text = "${s.nombre} · " + if (k.isEmpty()) s.que else "✓ guardada (…${k.takeLast(4)})" }
        donde.text = cual.donde
        val cf = cual.id == Cloudflare.id
        cuenta.visibility = if (cf) View.VISIBLE else View.GONE
        campo.hint = if (cf) "Pega aquí tu token" else "Pega aquí tu key"
        val pintores = SkillImagen.conKey()
        estadoImagen.text = when {
            !Ajustes.skillImagen -> "✗ apagada"
            pintores.isEmpty() -> "✓ lista, sin key"
            else -> "✓ lista con " + pintores.joinToString(", ") { it.nombre }
        }
        estadoDiseno.text = if (!Ajustes.skillDiseno) "✗ apagada" else if (GroqTurbo.prendido || Gemini.hay) "✓ lista" else "✗ le falta la key de Groq o de Gemini (están arriba)"
        val con = SkillVideo.conKey()
        estadoVideo.text = when {
            !Ajustes.skillVideo -> "✗ apagada"
            con.isEmpty() -> "✗ le falta una API Key"
            else -> "✓ lista con " + con.joinToString(", ") { it.nombre }
        }
    }
}
