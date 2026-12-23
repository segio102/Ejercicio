---
name: cerebro-local-ultron
description: ULTRON CODE, el cerebro local de ULTRON dentro del cel, sin internet, con Qwen y llama.cpp, para el Motorola G34. Tres cerebros: ligero 1.5B, mediano 4B (el de fábrica) y completo 7B. Crea, guarda y abre archivos. Usar cuando el usuario pida algo de "ULTRON CODE", el "cerebro local", "ULTRON Local", "Qwen", "descargar cerebro", "chat sin internet", "cerebro mediano", "guardar como archivo" o "ULTRON offline".
---

> Desde la 6.9.3 ULTRON CODE está apagado en la app (skill `ultron-v9`). Solo se vuelve a prender si el usuario lo pide.

# ULTRON CODE, EL CEREBRO LOCAL (Qwen dentro del cel)

En la app se llama **ULTRON CODE**: local, sin internet, para código. El de Groq se llama **ULTRON**. ULTRON trae su propio cerebro: sin internet, sin key, sin PocketPal y sin compu.

## El cel
Motorola G34, Snapdragon 695, 8 GB de RAM real. Solo aguanta modelos de 7B para abajo. De fábrica usa el MEDIANO 4B: es el bueno para el G34. Para celes con menos RAM usa la skill ultron-gama-baja.

## Los 3 cerebros
| | LIGERO 1.5B | MEDIANO 4B (de fábrica) | COMPLETO 7B |
|---|---|---|---|
| Para qué | Que vaya súper rápido | El bueno para el G34 | Celes con más RAM |
| Archivo | `qwen2.5-coder-1.5b-instruct-q4_k_m.gguf` | `Qwen3-4B-Instruct-2507-Q4_K_M.gguf` | `qwen2.5-coder-7b-instruct-q4_k_m.gguf` |
| Hugging Face | `Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF` | `unsloth/Qwen3-4B-Instruct-2507-GGUF` | `Qwen/Qwen2.5-Coder-7B-Instruct-GGUF` |
| Pesa | 1.1 GB | 2.5 GB | 4.7 GB |
| RAM medida en Linux | 1.2 GB | 3.2 GB | 4.9 GB |

El link exacto, los bytes y el sha256 de cada uno están en la tabla `Qwen` de `Cerebro7B.kt`. El 3B ya no se ofrece, pero sigue jalando si alguien ya lo tenía.
Del Qwen3 4B va el "Instruct 2507": contesta directo. El Qwen3 4B normal "piensa" antes, y en la prueba dejó dos códigos sin arreglar.

## Dónde está cada cosa
Todo en `ultron-voz/`; el Kotlin, en `app/src/main/java/mx/ultron/voz/`.

| Archivo | Qué hace |
|---|---|
| `ElegirCerebro.kt` | La lista de los 3 cerebros: usa el que ya tienes o lo baja |
| `Panel7B.kt` | Pantalla principal: botón "Descargar ULTRON CODE" o "Cambiar cerebro de ULTRON CODE", barra con % y MB, y el switch |
| `Archivos.kt` | Guardar en Descargas/ULTRON, abrir archivos y entender cuando los pides |
| `Descarga7B.kt` | Descarga con pausa, sigue donde iba, revisa la huella |
| `Cerebro7B.kt` | Prende el modelo, contesta, cuida la RAM y decide qué es muy pesado |
| `ChatLocal.kt`, `ChatLocalActivity.kt` | El chat local y los comandos de voz |
| `HistorialLocal.kt` | El historial, guardado en el cel (`chat_local.json`) |
| `Calor.kt` | Qué tan caliente está el cel |
| `Rescate.kt` | Si Groq no sabe: GROQ → GEMINI → TAVILY → ULTRON CODE (`ChatLocal.deUna`) |
| `nativo/` | El puente a llama.cpp. Si cambias `cerebro7b.cpp`, corre `nativo/compila.sh` |

## Ajustes para el G34
- 4B y 7B: 4 hilos de CPU, contexto de 4096 tokens, temperatura 0.2.
- Máximo de RAM: 4.5 GB con el 4B y 6 GB con el 7B. Si se pasa, para solo.
- `use_extra_bufts = false` y mmap: no los cambies. Sin eso hace otra copia del modelo en la RAM y Android cierra ULTRON.
- El cerebro chico (el que contesta por voz) y el Qwen nunca se prenden juntos.
- A 42° avisa; a 46° deja de pensar.

## Reglas
- ULTRON habla profesional: directo, claro, sin bromas ni slang. El "compa" solo sale con la Creatividad al máximo. Todo texto que cambie con eso va en `Tono.di(profesional, relajado)`.
- NUNCA bajes el de 32B: el cel no lo aguanta. Tampoco agregues otros modelos sin que el usuario lo pida: solo están el de 1.5B, el de 4B y el de 7B.
- Sin el modelo no se entra al chat: "Primero descarga ULTRON CODE".
- Si piden algo muy pesado: "Esa tarea supera la capacidad del cerebro 7B. Usa ULTRON con internet."
- El chat local nunca abre una conexión. Solo la descarga usa internet, y pregunta antes de gastar datos.
- Sirve para código chiquito, ideas, prompts cortos y cuando no haya internet.
- Arriba siempre dice: "ULTRON CODE - Qwen 4B - Sin Internet - Ilimitado", con el que esté usando.
- El switch dice solo "ULTRON" (izquierda) y "ULTRON CODE" (derecha). ULTRON no tiene Claude adentro: el online es Groq con la key del usuario.
- En el rescate, ULTRON CODE siempre va al último, y su respuesta sale en el chat de ULTRON.

## Archivos
- Abajo de cada código sale "Guardar como archivo". Pregunta "¿Cómo se llama?", con juego.py, juego.html y pagina.html a un toque.
- Va a Descargas/ULTRON y avisa: "Archivo juego.py guardado en Descargas". Si ya hay uno con ese nombre, pregunta antes de cambiarlo.
- "Crea un archivo juego.py", "guárdalo como juego.py", "abre mi archivo juego.py y arréglalo", "ponle colores a mi archivo juego.py".
- Android solo le deja ver los que guardó ULTRON. Los de otras apps los escoge el usuario en el selector: no pidas permiso para ver todos los archivos.
- Nunca le digas al cerebro "tú no guardas archivos": contesta que no puede hacerlos. Las palabras que sí jalan están en `Archivos.paraElCerebro`.
- El archivo se lee y se vuelve a escribir completo, así que caben unos 5,900 caracteres (2,900 con el ligero). Si es más largo, pide solo el pedazo que falla.

## Con la voz
"descarga ULTRON CODE" (baja el que le toca a tu RAM), "usa ULTRON CODE", "usa ULTRON", "baja el cerebro mediano", "usa el cerebro mediano". También jalan los de antes: "usa el cerebro local", "usa Qwen", "usa ULTRON online", "hazme un código de…"
