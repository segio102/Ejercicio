---
name: ultron-voz-fish
description: Quitar ElevenLabs de ULTRON y poner Fish Audio con la voz de Gojo
---

# ULTRON: voz con Fish, fuera ElevenLabs

## Quitar ElevenLabs por completo
- Campo de key de ElevenLabs en Ajustes > KEYS.
- Botón CREAR VOZ, subir audio, grabar audio y lista de voces personalizadas.
- Todo el código que llame a api.elevenlabs.io.
- La key guardada de ElevenLabs en SharedPreferences, bórrala.
- Si la voz elegida era personalizada, cambia sola a Gojo (Fish).

## KEYS queda así, en una sola tarjeta
- Groq
- Gemini
- Fish Audio
Mismo botón GUARDAR KEYS para las tres. Campo vacío = no cambiar esa key.
Muestra solo los últimos 4 de cada una.

## Voz
En VOZ DE ULTRON deja estas opciones:
1. Gojo (Fish) — por defecto
2. Voces de Gemini, masculinas y femeninas como ya están

Campo opcional "Código de voz Fish" para pegar otro reference_id
si quiero cambiar de voz sin recompilar. Por defecto:
4659ee01c0be46dfa77e4148a7c3607d

## Cómo habla con Fish
POST https://api.fish.audio/v1/tts
Headers:
  Authorization: Bearer <key de Fish>
  Content-Type: application/json
  model: s3-pro-free
Body JSON:
  {"text": "<respuesta>", "reference_id": "<código de voz>",
   "format": "mp3", "language": "es-MX"}

- La respuesta son bytes de mp3, sin JSON. Reprodúcelos con MediaPlayer.
- Si responde 402 o 429 con s3-pro-free, reintenta una vez con model: s3-pro.
- Si Fish falla o no hay key, cae a la voz de Gemini sin quedarse callado
  y muestra el error en el chat con el mensaje completo.
- Caché de frases fijas igual que antes: "A sus órdenes" se genera una vez.
  Si cambio el código de voz, regenera la caché.
- PROBAR VOZ dice solo "A sus órdenes".
- Al decir solo "Ultron" contesta "A sus órdenes" y espera el comando.
  Comando completo lo hace directo, sin decir la frase.

## Entrega
Solo los archivos que cambian, con su carpeta.
Dime qué archivos borraste de ElevenLabs.
