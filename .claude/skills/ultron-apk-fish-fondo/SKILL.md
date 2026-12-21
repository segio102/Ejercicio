---
name: ultron-apk-fish-fondo
description: Corregir APK nativo ULTRON: Fish en vez de Gemini TTS, quitar instrucción hablada, segundo plano real
---

# Corrige el proyecto Android, NO el APK

## 1. Quitar Gemini TTS
- Borra el TTS con Gemini / generativelanguage y el campo de Gemini en Ajustes: solo Groq y Fish.
- NO debe quedar la frase "Di esto en español mexicano" ni ninguna instrucción de voz.

## 2. Fish como única voz
- POST https://api.fish.audio/v1/tts, Authorization: Bearer <key Fish>, model s3-pro-free (402/429 → s3-pro una vez).
- Body: {"text": "<solo texto limpio>", "reference_id": "<codigoFish o 4659ee01c0be46dfa77e4148a7c3607d>", "format": "mp3", "language": "es-MX"}
- Nunca instrucciones a Fish. Limpiar texto: sin markdown, *, emojis, corchetes.
- PROBAR VOZ: "A sus órdenes". Si Fish falla: error real + TTS del sistema de respaldo.

## 3. Segundo plano real
- swSegundoPlano → ForegroundService "ULTRON activo", no se cierra al minimizar o apagar pantalla.
- Timer y recordatorios siguen (AlarmManager exacto, reprograma al prender).
- Escucha "Ultron" solo con el servicio activo. Sin Accessibility, no abre apps solo.
- Abrir Spotify/WhatsApp/YouTube con Intent, avisando "Abriendo Spotify".
- Permisos: micrófono, notificaciones, alarmas exactas, batería sin restricciones, inicio al encender.

## Entrega
Solo el APK y el index.txt, sin texto.
