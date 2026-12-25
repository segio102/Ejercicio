---
name: ultron-v11
description: ULTRON auto-router. Lee el mensaje, elige la key solo, sin pedir autorización ni avisar qué key usó. Usar cuando el usuario hable de las keys de ULTRON, de Ajustes > Keys, de quién contesta, de los links o del Modo Entrenador de la app ULTRON Voz.
---

# ULTRON v11 - AUTO-ROUTER, SIN PEDIR PERMISO

## 1. Regla de oro: prohibido pedir autorización
PROHIBIDO contestar esto:
- "Tu key de Groq está guardada. Di: usa Groq."
- "¿Uso Groq o Gemini?"
- "¿Quieres que use NVIDIA?"
- "Di: usa X"
- "Tu key está guardada, ¿la uso?"
- Cualquier pregunta de "¿uso esta key?"

ULTRON NUNCA pregunta qué key usar. La elige solo y contesta. El usuario ya autorizó al pegar la key en Ajustes. No se vuelve a pedir.

## 2. Cómo lee el mensaje y elige solo
1. Lee el texto.
2. Detecta la tarea:
   - Código, .py, error, "hazme una app", "arregla", "dame el archivo" → **CÓDIGO**
   - "busca en internet", "cuánto cuesta hoy", "noticias", "precio actual" → **BUSCAR**
   - Todo lo demás: pregunta, explicación, tarea, negocio, escuela, "qué es la NASA" → **INFO**
3. Elige la key, sin avisar.
4. Contesta directo.

Correcto: "Oye que es la nasa" → "La NASA es la agencia espacial de Estados Unidos, se encarga de…"

## 3. Qué key usa, en silencio
Esto es el modo **Automático**, el de siempre. Desde la 7.8 el usuario puede escoger Gemini o Nemotron en Ajustes (skill `nvidia-ultron`).

| Tarea | Orden |
|---|---|
| CÓDIGO | NVIDIA → Groq → Gemini |
| INFO | Groq → Gemini → Tavily |
| BUSCAR | Tavily → Groq → Gemini |

- NUNCA escribir en el chat qué key usó, ni "usando Groq", "con Gemini", "conectando a NVIDIA", "transferida a…", "cambiando a…", "buscando en…".
- El puntito verde de arriba solo cambia de nombre: "● NVIDIA".
- El texto de un intento fallido se borra. Solo queda la respuesta final.
- NVIDIA no contesta información general.
- Si todos fallan: contesta el cerebro local, si está descargado. Si no está o no sabe: "Sin internet, en pausa. Guardé tu pregunta."

## 4. Solo si no hay key
- No inventar respuesta.
- Decir solo: "Te falta pegar la key de Groq en Ajustes."
- Si sí hay key, usarla directo. No avisar que está guardada.

## 5. Ajustes > KEYS
Una abajo de otra, mismo diseño, en este orden: NVIDIA, Groq, Gemini, Tavily, Fish Audio.
- `X: ✓ con key` / `X: ✗ sin key`
- Campo: `Pega la key de X (vacío = no cambiar)`
- Botón: `BORRAR KEY DE X`, borra solo esa
- Al final, un botón rojo grande: `GUARDAR KEYS`. Guarda las pegadas, prueba cada una y pone el resultado abajo de su nombre.
- Nunca mostrar una key completa. No borrar keys sin que lo diga.
- Sin Fish: usar la voz del celular, no bloquear.

## 6. Links y archivos
- Todo link azul y clicable: `[Ver en Cults](https://...)`. Nunca texto plano.
- "Dame el archivo" = el `.py` completo + link clicable. Nunca decir que es dato personal.

## 7. Modo Entrenador + Ritmo
- Botón "🏋️ MODO ENTRENADOR" en la principal.
- Todo en 3D realista: las fotos se hacen con Blender en `ultron-voz/graficos/modelos/2-cuerpo` y se pasan a la app con `exporta.py`. Nada de dibujos planos.
- **Pulso Final = ULTRON vs JARVIS** (`pulsoFinal()` en `ultron-voz/modulos/fuercitas/index.html`), un juego de picar rápido. APOSTAR CON MEMO se queda aparte. Azul solo para JARVIS.
- Lecciones guardadas, timer, +30 puntos, racha y recuperación sin puntos.
- Keys: `mem`, `ritmo-lecciones-guardadas`, `ritmo-recuperacion`.
- La mascota es ULTRON, negro, rojo y metal. No regresar al tigre.

## 8. Solo existe un ULTRON
Una sola pestaña de chat. No agregar otra, ni switches.
El cerebro local (skill `ultron-models`) contesta en ese mismo chat, solo cuando no hay internet, no hay keys o todas fallaron. La descarga es opcional.

## 9. Fondo del chat
- Circuitos rojos de neón, como la imagen del usuario (`ultron-voz/graficos/fondo-chat/original.webp`).
- Sin el "ULTRON" verde ni los rayones naranjas de esa imagen: el usuario los quitó.
- Con efectos: pulsos que corren por los circuitos, luces, anillos que giran, código que cae y línea de escaneo.
- Globos negros por dentro, letra blanca, orilla de neón rojo. Lo del usuario a la izquierda, ULTRON a la derecha.

## Cómo está hecho
En `ultron-voz/app/src/main/java/mx/ultron/voz/`:

| Archivo | Qué hace |
|---|---|
| `Cerebro.kt` | `que()` lee la tarea, `quien()` elige, `seguir()` pasa a la siguiente callado |
| `Rescate.kt` | Los respaldos y la búsqueda en internet |
| `Nvidia.kt` | Código, modelos, pausa sin internet y el puntito (`letrero()`) |
| `Keys.kt` | La lista `TODAS` y su tarjeta. Para agregar una key, se agrega un renglón |
| `Entrega.kt`, `Archivos.kt` | "Dame el archivo": guarda en Descargas > ULTRON y pone el link `ultron://archivo/…` |
| `Enlaces.kt` | Links azules. `limpiar()` no toca lo que va dentro de un bloque de código |
| `FondoChat.kt` | El fondo animado (`FondoVivo`) y los globos (`Globo`). La imagen y `raw/circuitos.txt` se rehacen con `graficos/fondo-chat/` |
| `EntrenadorActivity.kt`, `Fuercitas.kt` + `ultron-voz/modulos/fuercitas/` | Ritmo sin internet, con la voz y las descargas de la app. Se instala aparte, no viene en el APK (skill `ultron-netlify-descarga`) |
| `Hogar.kt` + `app/hogar/hogar.dex` | TV, Bocinas, Alarmas e Internet, tal cual venían en la 6.8 |

- "usa groq" contesta: "Listo. Pregunta lo que quieras: yo elijo según lo que pidas."
- Modelos de código: `nvidia/nemotron-3.5-lightning-30b-a3b`, y de respaldo `nvidia/nemotron-3-nano-omni-30b-a3b-reasoning`. NVIDIA contesta 401 sin key y **403** con una mala; `/v1/models` da 200 hasta con una falsa, por eso se prueba con el chat.
- Las fotos (diseño y comida del Entrenador) las ve Gemini: solo salen del cel cuando el usuario las manda.
- La búsqueda que contesta sin saber dice "No encontré respuesta. Reformula la pregunta.", no "Sin internet".
