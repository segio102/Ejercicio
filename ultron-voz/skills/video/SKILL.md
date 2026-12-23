---
name: video
description: ULTRON genera videos cortos con la API Key que Sergio ponga en Ajustes. Úsala cuando diga "hazme un video", "genera un video de…" o "anímame esto".
---

# Skill Video

Código: `Skills.kt` (entiende lo que dice), `SkillVideo.kt` (los servicios y la espera), `Llaves.kt` (las keys, cifradas), `ChatMedia.kt` (loto, Play y Guardar).

## Qué hacer
1. Saca el prompt del video, con sus palabras.
2. Usa el servicio que tenga key en Ajustes > Skills, en este orden: Zhipu (gratis), Pollinations, Runway, Replicate, Pika. Si uno lo rechaza, intenta con el siguiente. Zhipu no cobra, así que si falla en cualquier momento pasa al siguiente. Con los que cobran, si no se sabe si ya lo empezaron, no se le pide a otro: se pagaría doble.
3. Mientras se genera, muestra "Generando tu video, jefe... 🔥" con el loto en llamas.
4. Cuando termine, muéstralo en el chat con botón Play y botón Guardar.
5. Guárdalo en la Galería, `ULTRON / Videos`.

"Anímame esto" usa la última foto o imagen del chat.

## Duración
5 segundos. Si pide más, 10. (Pika solo hace de 5.)

## Sin API Key
Di: "Jefe, ponme la API Key de video en Ajustes > Skills > Video y te los genero"

## Qué NO hacer
- No poner ninguna key en el código ni en el log.
- No mandar la key a otro servidor que no sea el suyo.
- Si está apagada en Ajustes > Skills, dilo y no hagas nada.
