# Resumen ULTRON Voz: de la 4.5 a la 6.9.2

Lo de la 4.0 a la 4.4 está en `RESUMEN_ULTRON_VOZ.md`.

- **Versión actual:** 6.9.3 (versionCode 45), la "V4" con cerebro en el cel, Groq con rescate de Gemini y Tavily, y skills de imagen, video, diseño y gama baja
- **APK:** `ultron-voz/ULTRON-Voz.apk`, firmada siempre con la misma llave, así que se instala encima de la anterior.
- **Cambios de la última versión:** `ultron-voz/index.txt`, como parche (`+` agregar, `-` quitar).
- **Pruebas:** todo compila. Algunas partes se probaron en la compu (contactos, huella de voz, sin internet, fechas, frases de voz). **Nada se ha probado en un cel de verdad.**

---

## Versiones

| Versión | Qué se hizo |
|---|---|
| 4.5 | Groq con `openai/gpt-oss-20b` y respaldo `gpt-oss-120b`. Ya no salen errores en JSON. En WhatsApp puedes corregir el nombre ("a Sergio") antes de mandar. |
| 4.6 | **Contactos reales** del cel (pregunta "¿Cuál?" si hay dos iguales y nunca inventa números). **Spotify** con tu cuenta (qué suena, playlists, pausa, siguiente). **Ver mi pantalla**, apagado por default. |
| 4.7 | **YouTube, Instagram y TikTok** por voz. "Mis redes" guarda el @ de cada persona. En Instagram solo deja el mensaje escrito, no lo manda. |
| 4.8 | Sin internet avisa y habla con la voz del cel. "Dile que…" ya no manda solo. YouTube Shorts. |
| 4.9 | **Modo sin internet** ligero, sin IA local (no se pudo bajar MediaPipe). |
| 5.0 | **Ver y usar el cel** con Accesibilidad: lee la pantalla, pica, escribe, hace scroll, regresa y abre cualquier app. |
| 5.1 | **Palabra clave configurable** ("Oye ULTRON"). **Solo mi voz**: tu huella de voz se queda en el cel y no le hace caso a otras voces. |
| 5.2 | `OfflineEngine` sin internet: saludos, chistes, hora, fecha y cuentas. Se quitó "Se me fue el cerebro" de todos lados. |
| 5.3 | **Anti-Robo**: PIN guardado cifrado, pantalla de PIN + tu voz, bloqueo si cambian la SIM, "ULTRON BLOQUEAR + PIN" por SMS o WhatsApp, alarma, ubicación a tu contacto de confianza y registro de intentos. Sin internet pregunta "¿A quién?" si no encuentra al contacto. |
| 5.4 | **Manual de instalación** de 5 pasos la primera vez (no se puede saltar), botón **"?"** y ejemplos con botón "Probar". |
| 5.5 | **Leer mensajes de WhatsApp completos**: "léeme mis mensajes", "¿qué me dijo Pedro?". Se guardan solo en memoria (20 máx, 30 min) y nunca inventa. Burbuja 📩 con "Leer en voz alta". |
| 5.6 | **Calendario del cel** (CalendarContract, sin Google ni internet): agregar, "¿qué tengo hoy/mañana/el viernes?", "¿cuándo tengo…?", borrar. "Recuérdame…" usa la alarma de ULTRON y lo pone en el calendario. |
| 5.6.1 | **Solo pregunta "sí/no" para llamar y WhatsApp**. Lo demás lo hace solo. |
| 5.7 | **Notas** por voz, **Modo foco** (No molestar, solo pasan tu mamá y tu contacto de confianza), **recordatorio por lugar** (GPS del cel), **cuestionario** de 5 preguntas con Groq, **despertador con resumen** (calendario + notas + mensajes) y **ahorro de batería** (pregunta en 15/10/5%). |
| 5.8 | **Anti-Robo con tus frases** (solo desde tu número de confianza), **tu propia alarma** en bucle (o sirena de ULTRON), aviso 🚨 con ubicación, aviso tras 3 PIN malos y **no poder salir del bloqueo** con Inicio, Recientes o la barra. "Probar alarma" y "probar bloqueo". |
| 5.9 | **Apagado programado**: abre el menú de encendido y le pica "Apagar", con aviso 5 min antes. Puede ser hoy, todos los días o de lunes a viernes. |
| 5.9.1 | **Pantalla de bloqueo nueva**: fondo negro con rojo, "ULTRON" transparente atrás, OK completo (antes salía cortado), teclas que se prenden en rojo y vibran, y botón "Escribir mi código con teclado". |
| 5.10 | **Desbloquear con tu cara o huella** en la pantalla de bloqueo (la biometría de Android, ULTRON no guarda tu cara). Solo sale si el cel tiene una registrada. 3 fallos = cara bloqueada 30 s y PIN sí o sí. "Probar cara". |
| 5.11 | **Gráficos de ULTRON** en vector (`res/drawable/`, y en SVG en `ultron-voz/graficos/`): logo con ojos de robot, logo transparente, fondo negro con rojo, teclas con borde rojo, icono de cara + huella e **icono nuevo de la app** (cara de robot roja). |
| 5.12 | **El ojo de ULTRON late como corazón** (`OjoView.kt`, ObjectAnimator + AnimatorSet) en la pantalla principal, en Ajustes y en la de bloqueo, donde cambia al candado. Bum-bum… pausa, en bucle. PIN malo: 3 latidos en rojo fuerte y vibra. Al desbloquear: 2 latidos rápidos y se apaga. |
| 5.13 | **Widget 2x2 del reactor** (`Reactor.kt`, `ReactorWidget.kt`): se enciende y late con tu voz, brilla según tu volumen, a los 5 s sin voz se pone pálido y a los 15 s se apaga. Vibra con ondas rojas cuando ULTRON habla. Si está muerto y lo picas, despierta ("Sistemas en línea"); si está encendido, abre la app. Usa el mismo micrófono de "ULTRON activo". |
| 5.14 | **Widget V2 animado** (`ReactorDibujo.kt`): 3 capas con glow, humo, reflejo, anillo, 12 partículas y chispazo. Prende en 1.2 s parpadeando, late más rápido si hablas fuerte, muere poco a poco y dormido respira cada 10 s. Un toque despierta o abre; doble toque lo duerme (`ClicActivity.kt`). **Apps permitidas** (`UltronAppPermissions.kt`, Ajustes > APPS PERMITIDAS): lo que no está en la lista no se abre; bancos y Configuración nunca. |
| 5.15 | **Spotify sin cuenta** (`UltronSpotify.kt`): ya no usa la API, ni login, ni token. "Pon la playlist forzaken" abre Spotify con esa búsqueda y tú le das play; "pon música" lo abre en Inicio. En Ajustes, un switch "ULTRON puede abrir Spotify". Pausa y siguiente siguen, con los controles de música de Android. |
| 6.0 | **Cerebro en el cel** (V4): piensa sin internet, sin key y sin cuenta (`UltronBrainLocal.kt`, motor LiteRT-LM de Google). Se descarga una vez por WiFi: LISTO (Gemma 4 E2B, 2.5 GB, el recomendado) o LIGERO (LFM2.5 1.2B, 1.2 GB, solo si falta espacio: gasta más RAM). Groq y su key, borrados. Fish queda opcional, solo para la voz. Ajustes > 🧠 CEREBRO: estado, borrar y creatividad. **Avisos**: "avísame a las 8 que tome agua" manda la notificación aunque ULTRON esté cerrado y te lo repite al abrirlo. Ajustes > AVISOS: switch y "Probar aviso". |
| 6.1 | **Cerebro híbrido**: LOCAL de siempre (default) y **Turbo Groq** opcional con tu key. Ajustes > Cerebro Turbo Groq: key con ojito, Guardar, Probar, Borrar e interruptor (apagado de fábrica). La key va cifrada (EncryptedSharedPreferences), nunca en el código ni en el log. Usa `openai/gpt-oss-120b` y luego `gpt-oss-20b`, porque Groq apagó `llama-3.3-70b-versatile` y `llama-3.1-8b-instant` el 16 de agosto de 2026. Si falla, no hay internet o se acaba la cuota, avisa una vez y el local contesta la misma pregunta. Puntito verde TURBO GROQ o azul CEREBRO LOCAL arriba del chat. "Usa Groq", "usa cerebro local", "¿con qué cerebro estás hablando?". A Groq solo le llega lo que platicas con el turbo prendido, nunca lo que le dijiste al local. |
| 6.2 | **Icono, foto y entrada nuevos** con la foto de ULTRON de Sergio. Icono adaptativo sobre negro #000000 (`ic_launcher` e `ic_launcher_round` en todas las densidades; se rehace con `graficos/hacer_icono.py`). En el chat y en Ajustes > Perfil, la foto redonda (`AvatarView`): no se mueve, solo brilla el ojo, y más fuerte cuando habla. [Cambiar foto] abre la galería sin pedir permiso, la foto se queda en el cel y se puede volver a la original. `SplashActivity` + `EntradaView`: 3 s con Canvas, anillos dorados, loto de fuego de 6 pétalos y ULTRON; un toque la salta y no se repite al regresar. El ojo que late sigue igual en la pantalla de bloqueo. |
| 6.3 | **Skills de imagen y video** (`ultron-voz/skills/imagen/SKILL.md` y `skills/video/SKILL.md` dicen qué hace cada una). **Imagen:** "hazme una imagen de…" con Pollinations gratis y sin key; sale en grande en el chat, se guarda en Galería > ULTRON y pregunta "¿Te la hago otra vez o te la cambio, jefe?". Botón 🖼 para mandar una foto: "hazla estilo ULTRON" se hace en el cel (`EstiloUltron`), o con IA si hay key de Pollinations. **Video:** "hazme un video de…" y "anímame esto" con la key de Pollinations, Runway, Replicate o Pika; 5 s, o 10 si pide más; loto en llamas mientras se hace, Play y Guardar, y se guarda en ULTRON > Videos. Si se cierra la app a la mitad, al abrirla lo sigue esperando y no se paga doble. **Ajustes > Skills:** interruptor para cada una y las API Keys cifradas (`Llaves`). Los servicios no se pudieron probar en vivo desde la compu: solo con servidores de mentiras hechos según su documentación. |
| 6.4 | **Keys gratis para imagen y video.** **Imagen:** Cloudflare primero (token y Account ID; gratis hasta 10,000 neuronas al día, unas 95 imágenes con `flux-2-klein-4b`), luego Pollinations sin key y al final Pollinations con key. Cloudflare también rehace tus fotos estilo ULTRON; si ninguna IA puede, se hace en el cel. **Video:** Zhipu primero (`cogvideox-flash`), con o sin foto; si falla, aunque sea a la mitad, pasa solo al siguiente que tenga key. **Ajustes > Skills:** seis servicios, cuáles son gratis y cuáles cobran, dónde se saca cada key, y con qué quedó lista cada skill. Código nuevo en `Pintores.kt`. También la skill para Claude `.claude/skills/generar-media/SKILL.md`, con las keys en variables de entorno. Igual que en la 6.3, los servicios solo se probaron con servidores de mentiras. |
| 6.5 | **Cerebro local Qwen 7B** dentro del cel, con llama.cpp (skill `.claude/skills/cerebro-local-ultron`). Botón "Descargar Cerebro Local" en la pantalla principal: baja 4.68 GB a la carpeta interna, con % y MB, pausa, y sigue donde iba si se corta. Switch entre "ULTRON Online (Groq)" y "ULTRON Local (Qwen 7B)". El chat local no usa internet y guarda su historial en el cel. 4 hilos, 4096 tokens, temperatura 0.2, máximo 6 GB de RAM; avisa a 42° y para a 46°. |
| 6.6 | **Rescate de cerebros** (`Rescate.kt`, `Gemini.kt`, `Tavily.kt`): si Groq no sabe, falla, se traba o se le acaba la cuota, la pregunta pasa sola: GROQ → GEMINI → TAVILY → ULTRON CODE. Avisa ("Compa, Groq no supo, se la pasé a Gemini...") y se brinca al que no tenga key. Gemini usa los modelos con versión gratis: `gemini-helium`, `gemini-4-hydrogen` y `gemini-3.5-flash-lite`. Lo de Tavily lo escribe en español Groq o Gemini, y dice de qué páginas salió. Si nadie sabe, dice qué pasó con cada uno. Con el turbo apagado no sale nada del cel. **Ajustes > Keys:** Gemini, Groq y Tavily juntas; cada una se pega, se cambia, se prueba y se borra. Van cifradas. **Nombres:** el switch dice "ULTRON" y "ULTRON CODE", y el botón "Descargar ULTRON CODE". **Skill `ultron-gama-baja`:** mira la RAM y ofrece CEREBRO LIGERO (Qwen 1.5B o 3B) o CEREBRO COMPLETO (7B); con 4 GB o menos no deja bajar el 7B. Trae otro motor para procesadores viejos. **Skill `disenador-ultron`:** "modo diseñador" hace páginas, logos SVG, tarjetas, pantallas de Compose y prompts de fondos, revisa capturas y se ve en el chat. Usa Groq. |
| 6.7 | **ULTRON CODE con 3 cerebros y archivos.** **Cerebros** (`ElegirCerebro.kt`): LIGERO 1.5B (1.1 GB), MEDIANO Qwen3 4B Instruct 2507 (2.5 GB, el de fábrica) y COMPLETO 7B (4.7 GB). Con 4 GB de RAM o menos recomienda el ligero. El 3B se quitó de la lista, pero jala si ya estaba. Se cambian con el botón ⚙️ de ULTRON CODE. **Archivos** (`Archivos.kt`): abajo de cada código, "Guardar como archivo" pregunta el nombre y lo guarda en Descargas/ULTRON; si ya hay uno igual, pregunta antes de cambiarlo. "Abre mi archivo juego.py y arréglalo" lo lee y lo devuelve completo. Los archivos de otras apps se escogen en el selector de Android, sin pedir permiso. **Modo Negocio / Modo Ahorro** (`Negocio.kt`, `NegocioActivity.kt`): botón en la pantalla principal con el % de la meta. Hace 4 preguntas (ingreso, gasto, meta y fecha) y luego lleva la cuenta: ingreso, gasto, ahorro, progreso y días que faltan. Anota lo que le dices ("hoy gasté 150 en comida"), alerta si te pasas y a las 9 de la noche manda un recordatorio (la hora se cambia). Un día sin registrar no suma ahorro. Todo se queda en el cel. **Tono profesional en toda la app** (`Tono.kt`): directo, claro, sin bromas ni slang. Solo con la Creatividad al máximo contesta relajado. |
| 6.8 | **Control de TV Vios por WiFi** (Android TV / Google TV, protocolo Android TV Remote v2, sin infrarrojo). `TvRed.kt`: mensajes, certificado propio y emparejamiento. `ControlTv.kt`: buscar, conexión, Wake-on-LAN y voz. `TvActivity.kt`: la pantalla del control. En Ajustes > TV, "Buscar TV": se elige la TV, se ingresa el código que muestra y queda guardada. |
| 6.9 | **Canva y Diseños** (skill `.claude/skills/canva-ultron`; `Canva.kt` y `CanvaActivity.kt`). "Hazme un post para vender tacos a $25": prepara título, texto, llamado, colores e idea de imagen, copia el texto y abre Canva (la app, o canva.com si no está). Pregunta solo lo que falte. Nunca pone un precio ni una oferta que no se dijo. Botón "Canva / Diseños" en la pantalla principal: nuevo diseño, mis diseños y 3 colores del negocio. **El APK se armó sobre la 6.8 de Sergio que trae Bocinas, Alarmas e Internet, cuyo código no está en este repo** (`ultron-voz/parche/canva.sh`): no compilar un APK nuevo solo con este código, porque se perderían. |
| 6.9 (42) | **Key vieja, NVIDIA y Modo Negocio con gráficas.** **Key vieja** (`KeyVieja.kt`): al instalar encima de una versión vieja, la key de Groq se pasa cifrada y se prueba. **NVIDIA** (`Nvidia.kt`): campo en Ajustes > Keys, solo pegar la key; contesta primero y si falla sigue Groq, Gemini, Tavily y ULTRON CODE. Nemotron 3.5 Lightning para platicar y Kimi K3.1 Pro para código y textos largos. **Modo Negocio** (`Jornada.kt`, `GraficaView.kt`): pregunta días, horas, ingreso y si es fijo; gráfica de barras de la semana, línea del mes y de todo; "voy a ganar" por semana y mes. La meta de ahorro y los gastos siguen abajo. |
| 6.9.1 | **NVIDIA solo para código** y router: ULTRON decide solo a quién le toca. "Hazme el código y explícame" usa dos cerebros. Con una key puesta ya no salen los botones de descarga. "Probar mis keys" hace una llamada real. Sin internet, la pregunta queda en pausa y se contesta sola al regresar, aunque se cierre ULTRON. |
| 6.9.2 | **Links clicables y cambio de cerebro en silencio** (`Enlaces.kt`). `[Ver set en Cults](https://…)` se ve como "Ver set en Cults" en azul y abre la página; cualquier `https://` suelto también. La voz dice el nombre, no la dirección. Las fuentes de Tavily son links reales de la búsqueda. Si un cerebro falla, el que sigue contesta sin avisar: solo se ve "Pensando…" y la respuesta. Si se va el internet: "Sin internet, en pausa. Guardé tu pregunta." |
| 6.9.3 | **Todas las keys iguales y sin ULTRON CODE** (skill `.claude/skills/ultron-v9`). **Keys** (`Keys.kt`): NVIDIA, Groq, Gemini, Tavily y Fish Audio en una sola tarjeta hasta arriba de Ajustes, con el mismo diseño y un solo GUARDAR KEYS, que además las prueba. Se quitó el servicio que contestaba lo general en 6.9.1 y 6.9.2, y su key se borra del cel: ahora contesta Groq → Gemini → Tavily. Sin key de Groq contestan Gemini y Tavily. **ULTRON CODE** (`SinCode.kt`): fuera el botón, el switch, las descargas y sus comandos; si ya estaba descargado pregunta una vez si se borra. |

Aparte: **ULTRON Broma** (`ultron-broma/`), una app de broma inofensiva que dice la frase 3 veces y siempre deja cerrarla.

---

## Comandos de voz principales

- **WhatsApp:** "mándale a Pedro que…", "contéstale…", "léeme mis mensajes", "¿qué me dijo Pedro?"
- **Llamar:** "llama a mamá"
- **Música y videos:** "pon mi playlist de gym", "pon en YouTube shorts de gatos", "abre TikTok"
- **Pantalla:** "¿qué dice aquí?", "presiona Enviar", "escribe hola", "bájale", "regrésate"
- **Calendario:** "pon en mi calendario tarea mañana a las 5", "¿qué tengo hoy?", "borra tarea de mate"
- **Recordatorios:** "recuérdame llamar a Pedro en 10 minutos", "cuando llegue a la escuela recuérdame…"
- **Notas:** "apúntame…", "¿qué me apuntaste?"
- **Modos:** "ponme modo foco 1 hora", "quítame modo foco"
- **Escuela:** "hazme un cuestionario de historia"
- **Imágenes:** "hazme una imagen de un dragón rojo", "dibújame…", y luego "otra vez" o "ponle lentes"; con una foto del 🖼, "hazla estilo ULTRON"
- **Videos:** "hazme un video de un dragón volando de 10 segundos", "anímame esto", "cancela el video"
- **Archivos:** "crea un archivo juego.py", "guárdalo como juego.py". ULTRON CODE ya no está (6.9.3); "borra ULTRON CODE" libera el espacio si lo habías descargado.
- **Mi trabajo:** "hoy sí trabajé", "hoy no trabajé", "ayer sí trabajé", "¿cuánto voy a ganar esta semana?", "¿cuánto voy a ganar este mes?", "muéstrame mi gráfica", "ahora solo trabajo de lunes a viernes", "cambia mi ingreso a 600"
- **NVIDIA:** "usa NVIDIA", "usa Groq", "crea un archivo juego.py", "guárdalo como juego.py", "probar mis keys", "borrar key de groq", "cancela las preguntas en pausa"
- **Modo Negocio:** "activa el modo negocio", "hoy gasté 150 en comida", "ayer gasté 80", "hoy gané 500", "¿cuánto gasté hoy?", "¿cuánto llevo guardado?", "borra el último gasto", "cambia mi meta"
- **TV:** "enciende la TV", "apaga la TV", "sube el volumen", "silencio", "sube canal", "inicio", "atrás en la TV", "flecha arriba", "abre Netflix en la TV", "escribe en la TV: gatos", "abre el control de la TV". "Atrás", "OK", "arriba" y "abajo" solos son para la TV hasta un minuto después de usarla
- **Canva:** "hazme un post para vender tacos a $25", "hazme un flyer de oferta", "hazme un logo para Tacos Don Beto", "hazme un diseño para mi negocio", "abre Canva", "abre mis diseños"
- **Diseños:** "modo diseñador", "hazme un diseño de un login", "ponle más neon", "sal del modo diseñador"
- **Despertador:** "despiértame mañana a las 6 con mi resumen"
- **Apagado:** "apaga mi cel a las 11 de la noche", "cancela apagado"
- **Anti-Robo:** "probar alarma", "probar bloqueo", "probar cara", "cambiar frase", "cambiar alarma", "me robaron"

---

## Privacidad y seguridad

- Nada de screenshots. La huella de voz y las notas se quedan en el cel; los mensajes también, y solo en memoria.
- Nunca inventa contactos, mensajes, eventos ni ubicación.
- Skills: a internet solo sale lo que pides dibujar o animar. Una foto tuya solo sale si pides animarla, o si pides el estilo ULTRON teniendo key de Cloudflare o de Pollinations (esta la sube a un link suyo). Las keys van cifradas y cada una solo a su servicio.
- Keys de Gemini, Groq y Tavily: cifradas en el cel, nunca en el código ni en el log, y cada una solo viaja a su servicio.
- Con el turbo prendido, tu pregunta va a Groq, y si no supo, a Gemini y a Tavily. En la versión gratis, Google puede usar lo que preguntas para mejorar sus productos.
- Diseñador: una captura solo se manda a Groq si pides revisarla o estás en modo diseñador.
- Lo de código va a NVIDIA y lo demás a Groq → Gemini → Tavily, cada uno solo si pusiste su key. Con la key de Groq apagada no sale nada a Gemini ni a Tavily. Las preguntas en pausa sin internet se guardan solo en el cel.
- Modo Negocio: tus días, tu ingreso, tus gastos y tu meta se quedan en el cel. Lo que anotas ahí no se manda a NVIDIA, Groq, Gemini ni Tavily.
- TV: todo va directo del cel a la TV por tu WiFi, cifrado y sin internet. La llave del emparejamiento se guarda cifrada en el cel.
- El Anti-Robo es solo para tu cel:
  - Todo se ve en pantalla.
  - No toma fotos, no borra datos (para eso está Encontrar mi dispositivo de Google) y no impide apagar.

---

## Lo que no se pudo (y por qué)

- **IA local, ML Kit, FusedLocation y EncryptedSharedPreferences:** se bajan de `dl.google.com`, que está bloqueado aquí. En su lugar se usó lo que ya trae Android: modo sin internet ligero, alertas de proximidad para los lugares y el PIN guardado con PBKDF2.
- **Bloqueo a prueba de todo:** Android no deja bloquear el botón de apagado ni el modo seguro. El respaldo de verdad es Encontrar mi dispositivo de Google.
- **Que no se pueda salir del bloqueo y el apagado programado** necesitan que prendas "ULTRON ver y usar el celular" en Accesibilidad.
- **Plan B del apagado:** sin la Accesibilidad solo puede poner No molestar. Android no deja bloquear la pantalla, poner modo avión ni bajar el brillo.
- **Modo foco:** las llamadas solo pasan de tus favoritos ⭐. Android no deja escoger personas sueltas.
- **Recordatorio por lugar:** "la escuela" sola no se puede buscar en el mapa. Hay que decir "este lugar es la escuela" estando ahí, o dar la dirección.
