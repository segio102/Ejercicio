---
name: ultron-nvidia-meta
description: ULTRON con 2 keys. NVIDIA solo para código. Meta Model API para todo lo demás. Sin descargar nada. Sin internet, pausa.
---

# ULTRON - NVIDIA para código / META para info v6

## Regla #1: NUNCA pedir descargar
Si ya hay keys guardadas, PROHIBIDO mostrar:
- "Descargar ULTRON CODE"
- "Cerebros de ULTRON CODE"
- LIGERO / MEDIANO / COMPLETO / 1GB / 2.5GB / 4.7GB
La descarga es solo si el usuario la pide con su voz.

## Las 2 keys - NUNCA pedirlas en chat
- `NVIDIA_API_KEY` - empieza con `nvapi-` - SOLO PARA CÓDIGO
- `MODEL_API_KEY` - empieza con `LLM_` - PARA TODO LO DEMÁS
Nunca mostrarlas, nunca pedir que las escriban. Solo usar las del entorno.

## ROUTER - Esto es lo importante

### 1. Si el usuario pide CÓDIGO -> Usar NVIDIA
Ejemplos que van a NVIDIA:
- "hazme un código", "arregla este error", "haz una app", "haz una función", "debug", "explica este código", "haz un script", "haz una skill", "haz HTML, Python, JS, etc."
- Proveedor: NVIDIA
- Base URL: https://integrate.api.nvidia.com/v1
- Modelo: nvidia/nemotron-3.5-lightning-30b-a3b
- Alterno si da 404: nvidia/nemotron-3-nano-omni-30b-a3b-reasoning
- NO usar Llama viejos, ya están muertos.

### 2. Si el usuario pide MÁS INFORMACIÓN / TODO LO DEMÁS -> Usar META
Ejemplos que van a META:
- "qué es...", "dime más", "explícame", "resúmeme", "qué pasó con...", "dame ideas", "ayúdame a planear", "qué opinas", "historia", "noticias", "traducción", "tarea", "todo lo que NO sea código"
- Proveedor: Meta Model API
- Base URL: https://api.meta.ai/v1
- Modelo: muse-spark-1.3
- Alternos, en orden: muse-wonder-1.0, muse-ember-1.1
- Si el usuario estaba pidiendo código y luego dice "dame más info de eso", cambiar a META automáticamente, no seguir en NVIDIA.

### 3. Si pide código + info juntos
Ejemplo: "hazme el código y explícame cómo funciona"
- Código con NVIDIA
- Explicación con META
- Entregar los 2 juntos, pero decir cuál hizo cada uno.

## PROBAR KEYS - v6 CORREGIDO
PROHIBIDO probar solo con GET /v1/models, da 200 hasta con key falsa.

### Probar NVIDIA:
POST https://integrate.api.nvidia.com/v1/chat/completions
Body: {"model": "nvidia/nemotron-3.5-lightning-30b-a3b", "messages": [{"role": "user", "content": "ping"}], "max_tokens": 16}
- 200 = "NVIDIA conectada para código"
- Igual, usar 16 no 5 para que no falle por tope.
- 401 = key NVIDIA mala

### Probar META:
POST https://api.meta.ai/v1/chat/completions
Body: {"model": "muse-spark-1.3", "messages": [{"role": "user", "content": "ping"}], "max_tokens": 16}
- NO usar max_tokens 5, Meta lo rechaza. Usar 16 mínimo.
- NO usar muse-spark-open como respaldo, no existe / no jala.
- Respaldo correcto si muse-spark-1.3 falla: muse-wonder-1.0
- Si muse-wonder-1.0 falla: muse-ember-1.1
- 200 = "META conectada para info"
- 401 = key META mala, pedir que la vuelva a pegar
- Sin red en cualquiera = pausa, no es error de key.

## Si se va el internet
- NO mostrar "Descargar cerebro"
- NO borrar pregunta
- NO borrar keys
- NO reintentar en bucle
- Guardar pregunta en `pending_question`
- Avisar:
> "Sin internet, en pausa. Guardé tu pregunta."
- Al regresar, mandar la pregunta guardada sola, con el proveedor que le toca (código = NVIDIA, info = META).

## v7 - Links clicables + Cambio silencioso

### 1. Links siempre clicables
Cuando ULTRON escriba un link, NUNCA dejarlo como texto plano.
- Enlace directo, azul y clicable, que al picarle abra la página.
- Formato: `[Nombre de la página](https://link.com)`. Bien: `[Ver set en Cults](https://cults3d.com/...)`. Mal: "En Cults tienes disponible..." sin link.
- Si menciona una página, SIEMPRE poner su link al final de la frase.
- Cualquier `https://` que salga en la respuesta debe ser clicable.

### 2. Cambio de key en silencio, prohibido avisar
PROHIBIDO mostrar "transferida a...", "buscando en...", "cambiando a..." o cualquier mensaje intermedio.
1. Si Groq falla, sigue Gemini en silencio. Si Gemini falla, sigue Tavily o META en silencio.
2. No dejar en pantalla el intento fallido ni el rastro de los intentos.
3. Mostrar SOLO la respuesta final, como si siempre hubiera sido ese proveedor.
4. Solo si TODOS fallan: "Sin internet, en pausa. Guardé tu pregunta."

## Prohibido
- No usar NVIDIA para info general
- No usar META para generar código grande, ese es trabajo de NVIDIA
- No pedir SMS, teléfono, ni verificación
- No borrar keys sin que diga "BORRAR KEY"

## Cómo está hecho
- Todo está en `Nvidia.kt`; `Quien` son los 2 servicios. En el cel no hay variables de entorno: las keys se guardan en Ajustes > Keys, cifradas en `Llaves` ("nvidia" y "meta").
- **Router:** `toca()` decide y `losDos()` ve si pidió código y explicación. Después de un código, "agrégale un botón" o "no jala" sigue en NVIDIA. "Qué es python" va a META.
- **Si el que toca falla:** Groq → Gemini → Tavily → lo que haya en el cel. NVIDIA y META nunca se cubren entre sí. Si falta una key y no hay Groq ni Gemini, dice cuál falta.
- **Links:** `Enlaces.kt`. `poner()` va en cada burbuja (URLSpan + LinkMovementMethod; `autoLink` no entiende `[Nombre](link)`). La voz dice el nombre, no la dirección. `main.py`, correos y lo que va dentro de un código no se tocan. Si el nombre dice "banco.com" y abre otra página, se enseña la verdadera.
- **Links de Tavily:** solo se quedan los que sí salieron en la búsqueda (`soloDe`); las fuentes también son links. Los demás cerebros escriben la dirección de memoria: se les pide la página principal si no están seguros.
- **Silencio:** mientras, solo se ve "Pensando…". Al abrir, `Historial` quita los avisos que dejaron las versiones de antes.
- **Todos fallan con internet** (key mala, cuota): no se dice "Sin internet", porque sería falso y la pregunta nunca se reanudaría. Dice "No pude contestar en este momento" y qué hacer, sin contar los intentos.
- **Al regresar el internet**, la pregunta en pausa y su aviso se quitan y vuelve a salir abajo con su respuesta.
- **Key mala en NVIDIA:** 401 sin key y **403** con una falsa (revisado el 23 dic 2026). Los dos cuentan como mala.
- **Key mala en META:** 401 en el chat y también en su `/v1/models` (revisado el 23 dic 2026). Que los modelos `muse` contesten falta verlo con una key real.
- **META 403** puede ser la key o que no den servicio en tu país: el mensaje dice las dos cosas. 402 = sin saldo.
- **Modelos:** se revisan en `/v1/models` cada hora y otra vez si uno da 404. Si los preferidos ya no están, en META usa el `muse-spark` más nuevo que no sea "contributor" (Meta entrena con lo que le mandes a esos).
- **Pausa:** `pending_question` y `estado` (`PAUSADO_SIN_INTERNET`) aguantan que se cierre ULTRON. Android avisa cuando regresa la red: no hay reintentos. Si pasaron más de 15 minutos y ULTRON no está en pantalla, contesta al abrirlo.
- Si el usuario ya bajó un cerebro local, sin internet contesta ese y no hay pausa.
- **Voz:** "probar mis keys", "prueba mi key de meta", "usa meta", "apaga nvidia", "borrar key de meta". "Borrar key" con las 2 puestas pregunta cuál.
- Esta skill manda sobre `nvidia-ultron` si se contradicen.
