---
name: imagen
description: ULTRON dibuja lo que Sergio le pida y se lo enseña en el chat. Úsala cuando diga "hazme una imagen", "créame una foto", "dibújame", "genera una imagen de…", o mande una foto y diga "hazla estilo ULTRON".
---

# Skill Imagen

Código: `Skills.kt` (entiende lo que dice), `SkillImagen.kt` (la hace), `Pintores.kt` (Cloudflare y Pollinations con key), `EstiloUltron.kt` (estilo ULTRON sin internet), `Galeria.kt` (la guarda), `ChatMedia.kt` (la enseña).

## Qué hacer
1. Saca el prompt de lo que pidió, con sus palabras. "Hazme una imagen de ULTRON rojo en CDMX de noche" → `ULTRON rojo en CDMX de noche`. Si no dijo de qué, pregunta: "¿De qué la quieres, jefe?"
2. Intenta en este orden y pasa al siguiente si falla:
   1. Cloudflare, si hay token y Account ID en Ajustes. Gratis hasta acabarse las neuronas del día.
   2. Pollinations sin key: `https://image.pollinations.ai/prompt/{prompt}`. Si está llena, insiste (hasta 4 veces).
   3. Pollinations con key, si hay. Gasta su saldo.
3. Muestra la imagen en el chat en grande. Al picarle se ve en toda la pantalla.
4. Guárdala en la Galería, carpeta `ULTRON`.
5. Pregunta: "¿Te la hago otra vez o te la cambio, jefe?"
   - "otra vez" → misma idea, imagen distinta.
   - "ponle lentes", "quítale el casco", "hazla de día" → la rehace con ese cambio.

## Con una foto suya
La manda con el botón 🖼 del chat y dice "hazla estilo ULTRON".
- Con key de Cloudflare o de Pollinations: se le manda la foto y la rehace con IA. Si ninguna puede, se hace en el cel.
- Sin key: se hace en el cel con un filtro negro y rojo. La foto no sale del teléfono.

## Qué NO hacer
- Nunca digas que no puedes: siempre intenta. Si el servicio falla, di qué pasó y ofrece hacerla otra vez.
- No mandes a internet otra cosa que lo que pidió dibujar.
- Si está apagada en Ajustes > Skills, dilo y no hagas nada.
