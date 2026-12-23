---
name: ultron-v9
description: ULTRON con sus keys NVIDIA (código), Groq, Gemini, Tavily y Fish Audio, todas con el mismo formato en Ajustes. Sin Ultron Code. Sin internet, pausa. Links clicables y cambio de key en silencio. Usar cuando el usuario hable de las keys de ULTRON, de Ajustes > Keys, de probar o borrar keys, o de quién contesta.
---

# ULTRON v9 - TODAS LAS KEYS IGUAL

## 1. Ajustes > KEYS
Hasta arriba de Ajustes, y justo debajo VOZ DE ULTRON. Cada key se ve EXACTAMENTE así, una abajo de otra, mismo diseño:
- `Groq: ✗ sin key` (con key: `Groq: ✓ guardada (…1234)`)
- Campo: `Pega la key de Groq (vacío = no cambiar)`
- Botón rojo oscuro: `BORRAR KEY DE GROQ`

Al final, un solo botón rojo: `GUARDAR KEYS`. Orden: NVIDIA, Groq, Gemini, Tavily, Fish Audio.

## 2. Quién contesta
- **Código** → NVIDIA. Si falla, Groq → Gemini → Tavily.
- **Lo demás** → Groq → Gemini → Tavily → el cerebro local, si está descargado. NVIDIA no contesta info general.
- **Código + explicación** → el código NVIDIA, la explicación Groq o Gemini.
- **Voz** → Fish Audio.

## 3. Reglas
- Links siempre azules y clicables: `[Nombre](https://...)`.
- Cambio de key en silencio: PROHIBIDO "transferida a...", "buscando en...", "cambiando a...". En el chat solo queda la respuesta final.
- Sin internet: "Sin internet, en pausa. Guardé tu pregunta." No borrar la pregunta ni las keys, no reintentar en bucle, no pedir descargas.
- Nunca mostrar una key completa. No pedir SMS, teléfono ni verificación. No borrar keys sin que diga "BORRAR KEY".
- Sin Ultron Code: ni botón, ni switch, ni descargas.

## Cómo está hecho
- `Keys.kt`: la lista de keys (`TODAS`) y su tarjeta. Para agregar una, se agrega un renglón a `TODAS`. Se arma con código para que también corra en el APK 6.8, que trae sus propios recursos; las tarjetas viejas solo se esconden.
- GUARDAR KEYS prueba cada key y pone el resultado abajo de su nombre. Guardar la de Groq o la de NVIDIA también la prende.
- `Nvidia.kt`: router (`toca()`, `losDos()`), modelos y pausa. NVIDIA contesta 401 sin key y **403** con una mala; `/v1/models` da 200 hasta con una falsa, por eso se prueba con el chat y `max_tokens` 16.
- Con la key de Groq apagada ("usa cerebro local") no se manda nada a Gemini ni a Tavily.
- Todos fallan con internet: "No pude contestar en este momento" y qué hacer. No se dice "Sin internet" porque sería falso.
- `Enlaces.kt`: links. De Tavily solo se quedan los que sí salieron en la búsqueda.
- `SinCode.kt`: esconde ULTRON CODE y apaga sus comandos. Si ya había un cerebro de ULTRON CODE descargado, pregunta una vez si se borra. Sin él, "abre mi archivo juego.py y arréglalo" no funciona; crear y guardar archivos sí.
- Voz: "prueba mis keys", "borrar key de groq", "usa nvidia", "apaga nvidia", "borra ultron code".
- El servicio que contestaba lo general en la 6.9.1 y 6.9.2 se quitó por pedido del usuario: no volver a ponerlo, pedir su key ni mencionarlo.
- El mensaje original llegó cortado después de "mismo diseño:": falta confirmar la lista de keys que quedan.
