package mx.ultron.voz

/** Perfil de voz: voz del celular + tono + velocidad */
data class Perfil(val nombre: String, val genero: String, val voz: String, val tono: Float, val velocidad: Float)

object Perfiles {
    const val PERSONALIZADO = "Personalizado"

    val TODOS = listOf(
        // MASCULINOS
        Perfil("ULTRON", "m", "es-us-x-esd-network", 0.6f, 0.9f),
        Perfil("Grave", "m", "es-us-x-esc-network", 0.75f, 0.95f),
        Perfil("Normal", "m", "es-us-x-ese-network", 1.0f, 1.0f),
        Perfil("Joven", "m", "es-us-x-esd-local", 1.15f, 1.05f),
        // FEMENINOS
        Perfil("Asistente", "f", "es-us-x-esf-network", 1.0f, 1.0f),
        Perfil("Suave", "f", "es-us-x-esa-network", 0.95f, 0.92f),
        Perfil("Aguda", "f", "es-us-x-esf-local", 1.25f, 1.05f),
        Perfil("Seria", "f", "es-us-x-esb-network", 0.85f, 0.95f)
    )

    fun deGenero(g: String) = TODOS.filter { it.genero == g }
    fun porNombre(nombre: String, g: String) = TODOS.firstOrNull { it.nombre == nombre && it.genero == g }

    /** Guarda el perfil en Ajustes (voz, tono y velocidad) para el género actual */
    fun aplicar(p: Perfil) {
        Ajustes.perfil = p.nombre
        Ajustes.vozCelular = p.voz
        Ajustes.tono = p.tono
        Ajustes.velocidad = p.velocidad
    }
}
