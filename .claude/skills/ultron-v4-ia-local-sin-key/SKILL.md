---
name: ultron-v4-ia-local-sin-key
description: ULTRON V4 con IA local on-device, sin API KEY, sin internet, sin Ollama, sin PC. Usa MediaPipe LLM Inference + Gemma 2B / Llama 3.2 1B. Para Sergio.
---

# ULTRON V4 - IA LOCAL SIN KEY - OPCIÓN 1

## REGLA #1 QUE NO ROMPES NUNCA
- PROHIBIDO usar OpenAI, Gemini API, Claude API, Groq, o cualquier URL con key.
- PROHIBIDO pedir API KEY en Ajustes.
- PROHIBIDO mandar lo que dice Sergio a internet.
- Todo funciona OFFLINE. Si no hay internet, ULTRON sigue hablando.

## 1. QUÉ MODELO VAMOS A USAR

Usa **Gemma 2B IT** en formato .bin para MediaPipe, o si el cel es gama media, usa **Llama 3.2 1B**.

- Gemma 2B: más inteligente, pesa ~1.6GB, necesita 4GB RAM mínimo.
- Llama 3.2 1B: más ligero, pesa ~800MB, corre en casi cualquier cel, es el que usamos por defecto.

El modelo se descarga 1 sola vez y se guarda en:
`Android/data/com.sergio.ultron/files/modelo_ultron.bin`
Nunca en assets, porque la APK pesaría demasiado.

## 2. DEPENDENCIAS - build.gradle (app)

dependencies {
    implementation "com.google.mediapipe:tasks-genai:0.10.14"
    implementation "androidx.datastore:datastore-preferences:1.0.0"
}
Y en `AndroidManifest.xml`:
- NO agregues permiso de INTERNET para la IA. La IA no lo necesita.
- Solo deja INTERNET para abrir Spotify / WhatsApp si Sergio lo pide, no para pensar.

## 3. ARCHIVOS QUE ME ENTREGAS

### A) UltronBrainLocal.kt - EL CEREBRO, ESTE ES EL IMPORTANTE
object UltronBrainLocal {
    private var llm: LlmInference? = null
    private var estaListo = false

    fun iniciar(context: Context, onListo: () -> Unit, onError: (String) -> Unit) {
        val modeloFile = File(context.getExternalFilesDir(null), "modelo_ultron.bin")
        if (!modeloFile.exists()) {
            onError("MODELO_NO_DESCARGADO")
            return
        }
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modeloFile.absolutePath)
            .setMaxTokens(512)
            .setTemperature(0.7f) // 0.7 = sarcástico pero no loco
            .setTopK(40)
            .build()
        llm = LlmInference.createFromOptions(context, options)
        estaListo = true
        onListo()
    }

    fun responder(mensajeSergio: String): String {
        if (!estaListo) return "Todavía estoy despertando mi cerebro, Sergio. Espérame 2 segundos."
        
        // Si es un comando, NO uses la IA, usa reglas rápidas
        val comando = UltronComandos.detectar(mensajeSergio)
        if (comando != null) return comando

        val prompt = """
        Eres ULTRON, asistente de Sergio. Eres sarcástico, corto, divertido, leal.
        No eres ChatGPT. No eres Meta AI. Eres ULTRON de Sergio.
        Responde en español, en máximo 2 frases. Si no sabes algo, di "No sé eso, Sergio" no inventes.
        Sergio dice: $mensajeSergio
        ULTRON responde:
        """.trimIndent()
        
        return llm?.generateResponse(prompt) ?: "Me trabé, Sergio. Repíteme eso."
    }

    fun estaListo(): Boolean = estaListo
}
### B) UltronComandos.kt - REGLAS RÁPIDAS, SIN IA

La IA local es lenta para comandos. Por eso, si Sergio dice un comando, NO lo mandes al modelo, hazlo directo. Esto hace que ULTRON se sienta rápido:
object UltronComandos {
    fun detectar(mensaje: String): String? {
        val m = mensaje.lowercase()
        return when {
            m.contains("abre spotify") -> { UltronAppOpener.abrir("spotify"); "Listo Sergio, abrí Spotify." }
            m.contains("abre whatsapp") -> { UltronAppOpener.abrir("whatsapp"); "Listo, abrí WhatsApp." }
            m.contains("pon") && m.contains("spotify") -> { UltronSpotify.buscar(m); "Buscando eso en Spotify, Sergio." }
            m.contains("hola") -> "Hola Sergio, te estaba esperando."
            m.contains("quien eres") -> "Soy ULTRON, tu asistente. No necesito internet ni key para pensar."
            m.contains("dile a garzon") -> { UltronWhatsAppSender.preparar(m); "¿Le mando esto a Garzón?" }
            else -> null // Si no es comando, sí lo mandas a la IA
        }
    }
}
### C) Pantalla de Descarga del Cerebro

En MainActivity, si `modelo_ultron.bin` NO existe, muestra esta pantalla, no el chat:

- Título: "ULTRON no tiene cerebro todavía"
- Texto: "Descarga su cerebro una sola vez. Pesa ∼800MB. Después ya no necesita internet."
- Botón grande rojo: [DESCARGAR CEREBRO]
- Barra de progreso: 0% - 100%
- Texto abajo: "No necesita key. No se conecta a internet. Todo se queda en tu cel."
- Botón: [USAR MODO SIN CEREBRO] -> usa solo UltronComandos, sin IA, pero sí abre apps y contesta cosas básicas.

Link de descarga del modelo (usa este, es oficial de Google):
`https://huggingface.co/google/gemma-2b-it-gpu-int4` o el de Llama 3.2 1B que ya convertiste a .bin para MediaPipe. Pon el link real en el código, no un link falso.

### D) Ajustes - Cambios

Borra por completo:
- Campo "API Key"
- Botón "Conectar a OpenAI / Gemini"
- Texto "Conectar Spotify con cuenta"

Pon en su lugar:
- [🧠 CEREBRO] Estado: Descargado / No descargado / Cargando...
- Botón: [BORRAR CEREBRO] -> borra el .bin
- Slider: Creatividad: Serio (0.2) / Normal (0.7) / Loco (1.0)
- Toggle: "ULTRON piensa en el cel, sin internet" -> siempre ON, no se puede apagar.

### E) MainActivity.kt - Cómo inicia

1. Al abrir, revisa si existe modelo_ultron.bin
2. Si NO existe -> muestra pantalla de descarga
3. Si SÍ existe -> inicia UltronBrainLocal.iniciar() en segundo plano, mientras muestra la animación de prendido de 2.8s que ya tienes.
4. Cuando esté listo, el reactor pasa de pálido a encendido y dice: "Listo Sergio, ya tengo cerebro. Y no necesito key."

## 4. CÓMO PROBARLO

Dime paso a paso:
- Cómo probar que funciona en modo avión (sin internet) y sigue contestando.
- Cómo probar que "Abre Spotify" responde en menos de 1 segundo (porque usa reglas, no IA).
- Cómo probar que "Cuéntame un chiste" sí usa la IA local y tarda 2-3 segundos.
- Cómo probar que borrando el .bin, vuelve a pedir descargar cerebro.

## CÓMO QUEDÓ HECHO EN LA 6.0 (no cambiar sin razón)
- Motor: LiteRT-LM (`com.google.ai.edge.litertlm`), el reemplazo de Google para MediaPipe `tasks-genai`. Solo CPU. Pide Kotlin 2.4 y D8: con dx no compila.
- Modelos: LISTO = Gemma 4 E2B (2.5 GB), LIGERO = LFM2.5 1.2B (1.2 GB). LISTO es el recomendado aunque pese más: su pico de RAM medido fue 1.3 GB contra 2.5 GB de LIGERO. LIGERO es solo para cuando falta espacio. Gemma 2B y Llama 3.2 piden cuenta y token de Hugging Face para bajarse, por eso no. Los links van fijos a un commit y se revisa la huella sha256 (`ModeloCerebro.kt`).
- El motor SOLO abre archivos que terminan en `.litertlm`. El archivo se llama `modelo_ultron.bin` y `UltronBrainLocal.puente` hace un acceso directo con el otro nombre. Si lo quitas, no prende.
- `UltronBrainLocal.kt`: un solo hilo, la plática sigue viva entre preguntas, se duerme a los 10 min o si falta memoria y despierta solo. Si el cel mata a ULTRON 2 veces prendiéndolo, ya no insiste.
- `DescargaCerebro.kt`: DownloadManager de Android, solo WiFi, sigue aunque cierres ULTRON.
- Orden: comandos de siempre > `UltronComandos.detectar` > cerebro. Sin cerebro: `UltronComandos.sinCerebro`.
- Fish se quedó SOLO para la voz (decisión de Sergio): le llega lo que ULTRON contesta, nunca lo que Sergio dice. Lo único que sale es "busca X en internet" (Wikipedia, sin key).
- El cuestionario pide LISTO: LIGERO no respeta el formato.
- En cel de 32 bits no hay cerebro, pero la app sí se instala.
- Avisos (`Avisos.kt`, `Tareas.kt`): AlarmManager exacto, no WorkManager, porque WorkManager no es puntual. El toggle de Ajustes no apaga alarmas ni timers.
- **6.1, Turbo Groq OPCIONAL (Sergio lo pidió después; para Groq manda esto sobre el "PROHIBIDO" de arriba).** El default sigue siendo LOCAL. OpenAI, Gemini y Claude API siguen prohibidos.
  - `Cerebro.kt` escoge: Groq solo si el interruptor está prendido, hay key y hay internet; si no, `UltronBrainLocal`. Si Groq falla, avisa UNA vez y el local contesta la misma pregunta.
  - `GroqTurbo.kt`: la key va en EncryptedSharedPreferences (`ultron_groq`). Nunca en el código, en `ultron.xml` ni en el log.
  - Modelos: `openai/gpt-oss-120b` y luego `openai/gpt-oss-20b`. NO regresar a `llama-3.3-70b-versatile` ni `llama-3.1-8b-instant`: Groq los apagó el 16 de agosto de 2026.
  - A Groq solo le llega la plática hecha con el turbo (RAM, últimas 3). Lo que se le dijo al local, los comandos y los WhatsApp no.
