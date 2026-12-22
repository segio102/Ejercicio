# Resumen completo de ULTRON: del inicio a la 5.10

Armado con el historial del repo `segio102/ejercicio`, rama `claude/beautiful-clarke-v3lkiw`. Llega hasta la **5.10** (22 de diciembre). La 5.11 y los modelos 3D no van aquí.

- **App:** ULTRON Voz 5.10 (versionCode 26), carpeta `ultron-voz/`
- **Probado:** compila, y algunas partes se revisaron en la compu. **Nada se ha probado en un cel de verdad.**

---

## 1. Antes de ULTRON

| Fecha | Qué se hizo |
|---|---|
| 28-29 nov | Se guardaron las primeras skills en `.claude/skills/` |
| 4 dic | Periódico antiguo *El Siglo XIX* (1841) de 10 hojas, en HTML, PNG y PDF |
| 5 dic | Juego de la nave: mapa propio, pasillos, sabotaje de O2 y votación |
| 6-8 dic | App **Reto de Estudio** para 1° y 2° de secundaria, con ejercicios fijos y examen final |

---

## 2. Cómo nació ULTRON (19 y 20 de diciembre)

| Versión | Qué se hizo |
|---|---|
| ULTRON web | Página que se instala desde Chrome: ojo rojo, voz, abre apps, temporizador y respuestas con Groq |
| Voz 1.0 | Primera app Android: palabra clave, Accesibilidad y voz del cel |
| Voz 2.0 | Rehecha en Kotlin: chat, Groq y Gemini, WhatsApp y "apágate" |
| Voz 3.0 | Ajustes con las keys juntas y voz solo de Gemini, a elegir por género |

---

## 3. Voz y manos libres (4.0 a 4.9)

| Versión | Qué se hizo |
|---|---|
| 4.0 | Voces de ElevenLabs, escucha permanente y "A sus órdenes" |
| 4.1 | Fuera ElevenLabs, entra **Fish Audio** con la voz de Gojo |
| 4.2 | **Segundo plano**: alarmas, recordatorios, linterna y búsquedas sin abrir apps |
| 4.3 | Fuera Gemini. Fish queda como única voz y la del cel de respaldo |
| 4.4 | Audio nuevo en cada respuesta (ya no repite el anterior) y WhatsApp se manda solo |
| 4.5 | Groq con `gpt-oss` y corrección del nombre antes de mandar un WhatsApp |
| 4.6 | **Contactos reales**, **Spotify** con tu cuenta y "ver mi pantalla" |
| 4.7 | **YouTube, Instagram y TikTok** por voz, y "Mis redes" |
| 4.8 | Sin internet avisa y habla con la voz del cel. "Dile que…" ya no manda solo |
| 4.9 | **Modo sin internet** ligero |

---

## 4. ULTRON usa tu cel y lo protege (5.0 a 5.10)

| Versión | Qué se hizo |
|---|---|
| 5.0 | **Ver y usar el cel**: lee la pantalla, pica, escribe, baja y regresa |
| 5.1 | **Palabra clave** a tu gusto y **solo mi voz** |
| 5.2 | Saludos, chistes, hora, fecha y cuentas sin internet |
| 5.3 | **Anti-Robo**: PIN + tu voz, aviso si cambian la SIM, alarma, ubicación y registro de intentos |
| 5.4 | **Manual** de 5 pasos la primera vez y botón "?" |
| 5.5 | **Lee tus WhatsApp completos**, solo si se lo pides |
| 5.6 | **Calendario del cel** por voz |
| 5.6.1 | Solo pregunta "sí o no" para llamar y para WhatsApp |
| 5.7 | Notas, modo foco, recordatorio por lugar, cuestionarios, despertador con resumen y ahorro de batería |
| 5.8 | Anti-Robo con **tus frases** y **tu alarma**, y bloqueo de pantalla completa |
| 5.9 | **Apagado programado** |
| 5.9.1 | Pantalla de bloqueo nueva, negra con rojo, con el OK completo |
| 5.10 | **Desbloqueo con cara o huella** |

---

## 5. La 5.10 a detalle

- **Botón "😀 Desbloquear con mi cara / huella"** debajo del teclado, negro con borde rojo y completo.
- **Usa la biometría de Android.** ULTRON no guarda fotos de tu cara.
- **Solo sale si tu cel tiene cara o huella segura registrada.** Si no, queda el PIN.
- **Si te reconoce:** para la alarma, desbloquea y entras. No te pide la voz.
- **Si falla 3 veces:** sale "Cara no reconocida, pon tu PIN" y la cara se bloquea 30 segundos.
- **Para probarlo:** di "ULTRON probar cara". Se quita solo en 20 segundos.
- **Ojo:** necesita Android 11 o más nuevo. En muchos cels la cara no cuenta como segura, y ahí solo funciona la huella.

---

## 6. Comandos principales

- **WhatsApp:** "mándale a Pedro que…", "contéstale…", "léeme mis mensajes"
- **Llamar:** "llama a mamá"
- **Música y videos:** "pon mi playlist de gym", "pon en YouTube shorts de gatos"
- **Pantalla:** "¿qué dice aquí?", "pícale a Enviar", "bájale", "regrésate"
- **Calendario:** "pon en mi calendario tarea mañana a las 5", "¿qué tengo hoy?"
- **Recordatorios y notas:** "recuérdame llamar a Pedro en 10 minutos", "apúntame…"
- **Modos:** "ponme modo foco 1 hora", "apaga mi cel a las 11 de la noche"
- **Escuela:** "hazme un cuestionario de historia"
- **Anti-Robo:** "probar alarma", "probar bloqueo", "probar cara", "me robaron"

---

## 7. Lo que Android no deja

- **Bloquear el botón de apagado o el modo seguro.** El respaldo de verdad es Encontrar mi dispositivo, de Google.
- **Prender WiFi o Bluetooth solo.** Únicamente se abre su panel.
- **Prender el micrófono solo al encender el cel** (Android 14 o más nuevo). Hay que tocar la notificación.
- **Impedir que salgan del bloqueo, o apagar el cel a cierta hora, sin permiso.** Las dos cosas necesitan que prendas "ULTRON ver y usar el cel" en Accesibilidad.

---

## 8. Falta probar en tu cel

1. Instalar la APK encima de la que tienes.
2. "ULTRON probar bloqueo" y "ULTRON probar cara".
3. La voz de Fish y las respuestas de Groq con tus keys.
4. Un WhatsApp de prueba y "léeme mis mensajes".
5. "Probar alarma", con el volumen que usas siempre.

---

## 9. Dónde está cada cosa

| Archivo | Qué es |
|---|---|
| `ultron-voz/ULTRON-Voz.apk` | La app (en la rama ya va en una versión más nueva que la 5.10) |
| `ultron-voz/app/src/main/java/mx/ultron/voz/` | El código |
| `ultron-voz/index.txt` | Cambios de la última versión, como parche |
| `RESUMEN_ULTRON.md` | Detalle del inicio a la 3.0 |
| `RESUMEN_ULTRON_VOZ.md` | Detalle de la 4.0 a la 4.4 |
| `RESUMEN_ULTRON_VOZ_5.md` | Detalle de la 4.5 en adelante |
