# Resumen de ULTRON Voz (versiones 4.0 a 4.4)

Todo está en la rama `claude/beautiful-clarke-v3lkiw` del repo `segio102/ejercicio`.

- **Carpeta:** `ultron-voz/`
- **APK:** `ultron-voz/ULTRON-Voz.apk`, versión 4.4

## Cómo está hoy (4.4)

### Voz
- **Una sola voz:** Fish Audio, con Gojo por defecto. Ya no hay Gemini ni ElevenLabs.
- **Otra voz:** en Ajustes hay un campo "Código de voz Fish" para pegar otro código.
- **Texto limpio:** antes de hablar le quita markdown, asteriscos, emojis y corchetes. A Fish solo le llega lo que va a sonar.
- **Si Fish da 402 o 429:** reintenta una vez con el modelo `s3-pro`.
- **Si Fish falla:** muestra el error completo en el chat y habla con la voz del celular.
- **Audio nuevo cada vez:** cada respuesta crea un mp3 nuevo (`ultron_<hora>.mp3`) y un reproductor nuevo. El mp3 se borra al terminar.
- **Caché:** solo para "A sus órdenes".
- **PROBAR VOZ** dice "A sus órdenes".

### Escucha
- **Solo "Ultron":** contesta "A sus órdenes" y espera el comando 6 segundos.
- **"Ultron, abre Spotify":** lo hace directo y dice "Abriendo Spotify".
- **Dormir y despertar:** "duérmete" lo duerme y "despierta" lo prende.
- **El micrófono** solo se usa mientras el modo segundo plano está prendido.

### Modo segundo plano
- **Dónde se prende:** en Ajustes > SEGUNDO PLANO, en el botón 👂 de la pantalla principal, o se apaga con APAGAR en la notificación.
- **Notificación chiquita "ULTRON activo":** sigue con la pantalla apagada o la app cerrada.
- **Inicio al prender el cel:** reprograma alarmas y recordatorios. En Android 14 o más nuevo te deja una notificación para tocarla y prender el micrófono.

### Qué hace sin abrir apps
- **Alarmas, timers y recordatorios propios:** suenan con notificación y voz.
  - Ejemplos: "alarma a las 7", "temporizador 10 minutos", "recuérdame tomar agua en 20 minutos".
  - También: "qué alarmas tengo" y "cancela las alarmas".
- **Linterna:** prender y apagar.
- **Música:** pausa, sigue, siguiente, anterior y "qué canción es". "Pon música" reanuda lo último que sonaba. "Pon Bad Bunny" lo pide a Spotify si ya está abierto.
- **"Busca …":** busca con Groq y, si falla, en Wikipedia. Te lo lee en voz alta.
- **Notificaciones:**
  - "qué notificaciones tengo" lee tus últimas notificaciones.
  - Te avisa quién te escribió por WhatsApp. "Léelo" lee el mensaje y "contéstale que…" responde sin abrir WhatsApp.

### WhatsApp que se manda solo
- **"Mándale a mamá que ya voy":** pregunta "¿Se lo mando a mamá?" y, si dices que sí:
  - **Si mamá ya te había escrito:** lo manda desde la notificación, sin abrir WhatsApp.
  - **Si no:** abre el chat con el mensaje escrito. La Accesibilidad pica Enviar y dice "Ya se lo mandé a mamá".
- **La Accesibilidad** solo mira WhatsApp y solo actúa cuando dices "mándale".
- **Switch "Auto-enviar WhatsApp":** está en Ajustes. Si la Accesibilidad está apagada, deja el mensaje escrito y dice "Prende el auto-enviar en Ajustes".

### Lo que sí ocupa abrir otra app
- **Pregunta primero:** Maps ("llévame a…"), YouTube, llamadas, Spotify cerrado y el panel de WiFi o Bluetooth preguntan "Esto ocupa abrir …, ¿lo abro?".
- **"Abre X"** la abre directo, porque ya lo pediste.

### Ajustes
- **KEYS:** Groq y Fish Audio, con un solo botón GUARDAR KEYS. Campo vacío = no cambiar.
- **VOZ DE ULTRON:** código de voz Fish y PROBAR VOZ.
- **SEGUNDO PLANO:** modo segundo plano, auto-enviar WhatsApp e iniciar al prender el cel.
- **PERMISOS:** cada uno con para qué sirve y su botón:
  - micrófono
  - notificaciones
  - alarmas exactas
  - batería sin restricciones
  - inicio al prender
  - lectura de notificaciones
  - Accesibilidad (auto-enviar WhatsApp)
  - mostrar sobre otras apps
  - llamadas
- **CONTACTOS:** uno por línea, `nombre=5512345678`.

## Historial de versiones

| Versión | Qué cambió |
|---|---|
| 4.0 | Voces personalizadas con ElevenLabs, escucha permanente, "A sus órdenes", comandos manos libres y confirmación por voz |
| 4.1 | Se quitó ElevenLabs y entró Fish Audio con la voz de Gojo |
| 4.2 | Modo segundo plano sin Accesibilidad. Alarmas y recordatorios propios, linterna, búsqueda en internet y permisos explicados |
| 4.3 | Se quitó todo lo de Gemini, incluida la instrucción "Di esto en español mexicano" que estaba en `Voz.kt`. Fish quedó como única voz, con la del celular de respaldo |
| 4.4 | Audio nuevo en cada respuesta (ya no repite la anterior) y auto-enviar WhatsApp con Accesibilidad |

## Archivos borrados en el camino
- `Eleven.kt`: era todo lo de ElevenLabs.
- `UltronService.kt` y `res/xml/accessibility_service_config.xml`: la Accesibilidad vieja, que picaba botones, leía la pantalla y escribía.

## Límites de Android
- **WiFi y Bluetooth:** ninguna app puede prenderlos sola. Solo se abre su panel.
- **Micrófono al prender el cel:** Android 14 o más nuevo no deja prenderlo solo. Hay que tocar la notificación.
- **WorkManager:** no se usó, porque no se puede agregar sin Gradle y no suena al minuto exacto. Se usan alarmas exactas que se reprograman al prender el cel.
- **Abrir apps con ULTRON en segundo plano:** necesita la Accesibilidad o "Mostrar sobre otras apps". Sin ninguna de las dos, deja una notificación para tocarla.

## Qué no está probado
- **En celular:** nada se probó en un teléfono real ni con tus keys. Solo se comprobó que compila y que entiende las frases de los comandos.
- **Modelos sin confirmar:** que Fish acepte `s3-pro-free` y `s3-pro`, y que Groq tenga `groq/compound` para las búsquedas.
- **Actualizar:** la 4.4 se instala encima de la 4.1 a 4.3. Si vienes de la 4.0 o de antes, desinstala primero, porque cambió la firma.

## Skills guardadas
Están en `.claude/skills/`:
- `ultron-manos-libres`
- `ultron-voz-fish`
- `ultron-segundo-plano`
- `ultron-apk-fish-fondo`
- `ultron-fix-completo`
