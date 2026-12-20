# Resumen de ULTRON

Hice dos apps de ULTRON. Todo está en la rama `ccr-7c647a34-39avrx` del repo `segio102/ejercicio`.

## 1. ULTRON web (carpeta `ultron/`)
Es una página HTML que se instala como app desde Chrome.
- **Diseño:** fondo negro y un ojo rojo que pulsa cuando escucha o habla.
- **Voz:** micrófono en es-MX y botones grandes.
- **Apps:** abre Spotify, YouTube, WhatsApp, cámara, Maps, Canva, Duolingo y Claude.
- **Temporizador:** también hace alarma, con tono fuerte.
- **Cerebro:** responde con la IA de Groq. La key se pega en Ajustes y se guarda solo en el cel.
- **Voz de Ultron:** usa Gemini y, si falla, la voz del celular.
- **Icono:** tu imagen del ojo.
- **Archivos:** `ULTRON.zip` (index.html + iconos), el `.txt` y un APK que la envuelve (`ultron/ULTRON.apk`).

## 2. ULTRON Voz nativa (carpeta `ultron-voz/`, Kotlin, versión 3.0)
Es una app Android de verdad.
- **Escucha:** "Ultron" + comando, todo el tiempo. "Apágate" la apaga y el botón 👂 o "enciéndete" la vuelve a prender.
- **Accesibilidad:** lee la pantalla, pica botones por su texto, escribe, va atrás o a inicio y desliza.
- **Apps:** abre las 10 de tu lista. Si no está instalada, dice "No tienes esa app".
- **WhatsApp:** "mándale un mensaje a [nombre] que diga [mensaje]" abre `wa.me` y pica Enviar sola. Si no lo encuentra en 3 segundos, dice "revísalo y pica enviar". Los contactos se escriben en Ajustes.
- **Chat:** burbujas, caja de texto y micrófono, con historial guardado.
- **Cerebro:** siempre en automático, Groq primero y Gemini (`gemini-3.5-flash-lite`) de respaldo. Los errores muestran el mensaje completo.
- **Voz:** solo Gemini TTS, con 15 voces masculinas y 15 femeninas a elegir por género. Si falla, el error aparece en el chat.
- **Ajustes:** una tarjeta KEYS con las dos keys juntas, la tarjeta VOZ DE ULTRON y la de contactos.
- **Archivos:** `ultron-voz/ULTRON-Voz.apk` y `ULTRON-Voz-proyecto.zip`.

Antes de la 3.0 pasé por la voz del celular, con perfiles, tono y velocidad, pero en la última versión la quitamos como pediste.

## Otros
- **Skill:** guardé tu skill `ultron` en `.claude/skills/ultron/`.

## Qué no está probado
- **En celular:** nada se ha probado en un teléfono real ni con tus keys. Solo comprobé que compila y que entiende los comandos.
- **Modelos de Gemini:** no confirmé que existan `gemini-3.8-flash-lite-tts` ni `gemini-3.5-flash-lite`.
- **Actualizar el APK:** la firma cambia en cada sesión, así que para actualizar tienes que desinstalar la versión anterior.
