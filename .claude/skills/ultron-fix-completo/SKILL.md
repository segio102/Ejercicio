---
name: ultron-fix-completo
description: Corregir APK ULTRON: Fish como única voz, no repetir audio viejo, y mandar WhatsApp solo con Accessibility
---

# Corrige el proyecto Android, NO el APK

## 1. Solo Fish
- Sin TTS de Gemini ni instrucciones de voz. Ajustes: solo Groq y Fish.
- POST https://api.fish.audio/v1/tts (Bearer key Fish, model s3-pro-free; 402/429 → s3-pro una vez).
- Body: {"text": "<texto limpio>", "reference_id": "<codigoFish o 4659ee01c0be46dfa77e4148a7c3607d>", "format": "mp3", "language": "es-MX"}
- Limpiar texto (sin markdown, *, emojis, corchetes). PROBAR VOZ: "A sus órdenes". Si Fish falla: error real + TTS del sistema.

## 2. No repetir la voz anterior
- Cada respuesta: mp3 nuevo `ultron_<currentTimeMillis>.mp3`, MediaPlayer nuevo (stop/reset/release del anterior), borrar el mp3 al terminar.
- Caché solo para "A sus órdenes". Silencio mientras llega el audio nuevo. Log "Hablando: <texto>".

## 3. WhatsApp auto-enviar con Accessibility
- "Mándale a [nombre] que [mensaje]": abre el chat con el mensaje, la Accesibilidad pica Enviar, avisa "Ya se lo mandé a [nombre]".
- Switch "Auto-enviar WhatsApp" en Ajustes. Permiso explicado: "Se usa solo para darle enviar a WhatsApp cuando tú lo pides".
- Sin Accesibilidad: deja el mensaje escrito y avisa "Prende el auto-enviar en Ajustes". Nunca mandar sin que lo pida.

## 4. Segundo plano
- swSegundoPlano → ForegroundService "ULTRON activo"; timers y recordatorios con AlarmManager.
