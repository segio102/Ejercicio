---
name: cerebro-local-ultron
description: Cerebro local de ULTRON dentro del cel, sin internet, con Qwen2.5-Coder 7B y llama.cpp, para el Motorola G34. Usar cuando el usuario pida algo del "cerebro local", "ULTRON Local", "Qwen", "descargar cerebro", "chat sin internet" o "ULTRON offline".
---

# CEREBRO LOCAL ULTRON (Qwen 7B dentro del cel)

ULTRON trae su propio cerebro: sin internet, sin key, sin PocketPal y sin compu.

## El cel
Motorola G34, Snapdragon 695, 8 GB de RAM real. Solo aguanta modelos de 7B para abajo.

## El modelo
| | |
|---|---|
| Archivo | `qwen2.5-coder-7b-instruct-q4_k_m.gguf` |
| Fuente | Hugging Face, `Qwen/Qwen2.5-Coder-7B-Instruct-GGUF` |
| Tamaño | 4,683,073,536 bytes (4.68 GB) |
| sha256 | `509287f78cb4d4cf6b3843734733b914b2c158e43e22a7f4bf5e963800894d3c` |

## Dónde está cada cosa
Todo en `ultron-voz/`; el Kotlin, en `app/src/main/java/mx/ultron/voz/`.

| Archivo | Qué hace |
|---|---|
| `Panel7B.kt` | Pantalla principal: botón "Descargar Cerebro Local", barra con % y MB, y el switch |
| `Descarga7B.kt` | Descarga con pausa, sigue donde iba, revisa la huella |
| `Cerebro7B.kt` | Prende el modelo, contesta, cuida la RAM y decide qué es muy pesado |
| `ChatLocal.kt`, `ChatLocalActivity.kt` | El chat local y los comandos de voz |
| `HistorialLocal.kt` | El historial, guardado en el cel (`chat_local.json`) |
| `Calor.kt` | Qué tan caliente está el cel |
| `nativo/` | El puente a llama.cpp. Si cambias `cerebro7b.cpp`, corre `nativo/compila.sh` |

## Ajustes para el G34
- 4 hilos de CPU, contexto de 4096 tokens, temperatura 0.2.
- Máximo 6 GB de RAM. Si se pasa, para solo. Medido en Linux con el modelo real: 4.9 GB.
- `use_extra_bufts = false` y mmap: no los cambies. Sin eso hace otra copia del modelo en la RAM y Android cierra ULTRON.
- El cerebro chico (el que contesta por voz) y el 7B nunca se prenden juntos.
- A 42° avisa; a 46° deja de pensar.

## Reglas
- NUNCA bajes el de 32B: el cel no lo aguanta. Tampoco agregues otros modelos sin que el usuario lo pida.
- Sin el modelo no se entra al chat: "Primero descarga el cerebro, compa".
- Si piden algo muy pesado: "Compa, eso mejor lo hacemos con el cerebro online, tu 7b no aguanta eso".
- El chat local nunca abre una conexión. Solo la descarga usa internet, y pregunta antes de gastar datos.
- Sirve para código chiquito, ideas, prompts cortos y cuando no haya internet.
- Arriba siempre dice: "CEREBRO LOCAL - Qwen 7B - Sin Internet - Ilimitado".
- El switch cambia entre "ULTRON Online (Groq)" y "ULTRON Local (Qwen 7B)". ULTRON no tiene Claude adentro: el online es Groq con la key del usuario.

## Con la voz
"descarga el cerebro local", "usa el cerebro local", "usa Qwen", "usa ULTRON online", "hazme un código de…"
