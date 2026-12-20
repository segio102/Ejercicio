---
name: ultron-manos-libres
description: ULTRON escucha siempre y usa las apps solo con voz
---

# ULTRON manos libres

## Escucha permanente
- ForegroundService con notificación fija "ULTRON escuchando" y botón para apagarlo.
- Escucha en ciclo con SpeechRecognizer en es-MX, reiniciándose solo al terminar.
- Solo reacciona si escucha "Ultron". Lo demás lo ignora, no lo guarda ni lo manda a ninguna API.
- Al oír solo "Ultron" contesta "A sus órdenes" con la voz elegida y espera el comando.
  Si el comando viene en la misma frase ("Ultron, abre Spotify"), lo hace directo
  sin decir "A sus órdenes" y confirma lo que hizo, ej. "Abriendo Spotify".
- Si no digo nada en 6 segundos, vuelve a esperar la palabra.
- Comando "Ultron, duérmete" apaga la escucha. "Ultron, despierta" la prende.
- Permisos: RECORD_AUDIO, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE,
  POST_NOTIFICATIONS. Pídelos al abrir la app la primera vez.

## Usar mis apps
1. Abrir por paquete: WhatsApp, YouTube, Spotify, Canva, Duolingo, Claude,
   Notas, Reloj, Call of Duty, Cámara, Maps, Teléfono.
2. Links directos:
   - WhatsApp: wa.me/NUMERO?text=MENSAJE, luego Accessibility pica Enviar
   - Spotify: spotify:search:ARTISTA, y "pon música" abre y da play
   - YouTube: búsqueda con el texto que diga
   - Maps: "llévame a [lugar]" abre la ruta
   - Llamar: "llama a [nombre]" marca directo
   - Alarma y temporizador: "alarma a las 7", "temporizador 10 minutos"
3. Música sin abrir la app, con MediaSession:
   "pausa", "sigue", "siguiente", "anterior", "qué canción es"
4. Notificaciones con NotificationListenerService:
   - "qué notificaciones tengo": me lee las últimas 5
   - Cuando llegue un WhatsApp, me avisa por voz quién es, sin leerlo
     hasta que yo diga "léelo"
   - "contéstale que [mensaje]": responde desde la notificación
5. AccessibilityService solo para picar Enviar y botones que yo nombre:
   "pica [botón]". Nada de picar solo sin que yo lo pida.

## Confirmación por voz
Antes de mandar un mensaje o llamar, pregunta "¿Se lo mando a mamá?"
y espera mi "sí" o "no". Si no contesto en 5 segundos, no lo manda.

## Permisos que activo yo a mano
Pon en Ajustes dos botones que abran la pantalla exacta:
- "Activar Accesibilidad" para ULTRON
- "Activar lectura de notificaciones" para ULTRON
Si falta alguno y lo necesito, ULTRON me lo dice por voz.

## Voces personalizadas (ElevenLabs)
- Ajustes > VOCES PERSONALIZADAS: CREAR VOZ con audio del cel (mp3, wav, m4a) o grabando 1 minuto.
- Aviso antes de subir: "Solo sube tu voz o una que tengas permiso de usar".
- POST /v1/voices/add (multipart: name, files), guarda voice_id + nombre + género.
- Lista: probar, usar, borrar (DELETE /v1/voices/{voice_id}).
- Habla con POST /v1/text-to-speech/{voice_id}, model_id eleven_flash_v2_5, language_code es,
  stability 0.5, similarity_boost 0.8. Caché de frases fijas por voz.
- Sin key de ElevenLabs: avisa y usa la voz de Gemini.

## Entrega
Solo archivos que cambian con su carpeta, el AndroidManifest completo
y los XML de accessibility y notification listener.
