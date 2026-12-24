# Resumen ULTRON Voz: de la 4.5 a la 7.7

Lo de la 4.0 a la 4.4 está en `RESUMEN_ULTRON_VOZ.md`.

- **Versión actual:** 7.7 (versionCode 54): fotos de apuntes en Escuela, protección contra robo, 6 cerebros sin internet de gama baja a alta, instalación por módulos, planes GRATIS y PRO, auto-router con NVIDIA, Groq, Gemini y Tavily, voz de Fish Audio, Modo Entrenador, y skills de imagen, video y diseño
- **APK:** `ultron-voz/ULTRON-Voz.apk`, firmada siempre con la misma llave, así que se instala encima de la anterior.
- **Cambios de la última versión:** `ultron-voz/index.txt`, como parche (`+` agregar, `-` quitar).
- **Pruebas:** todo compila. Algunas partes se probaron en la compu (contactos, huella de voz, sin internet, fechas, frases de voz, router, pantallas en un Android de mentiras). **Nada se ha probado en un cel de verdad.**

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
| 6.1 | **Key de Groq.** Ajustes: la key se pega, se guarda cifrada (EncryptedSharedPreferences), nunca en el código ni en el log. Usa `openai/gpt-oss-120b` y luego `gpt-oss-20b`. |
| 6.2 | **Icono, foto y entrada nuevos** con la foto de ULTRON de Sergio. Icono adaptativo sobre negro #000000 (`ic_launcher` e `ic_launcher_round` en todas las densidades; se rehace con `graficos/hacer_icono.py`). En el chat y en Ajustes > Perfil, la foto redonda (`AvatarView`): no se mueve, solo brilla el ojo, y más fuerte cuando habla. [Cambiar foto] abre la galería sin pedir permiso, la foto se queda en el cel y se puede volver a la original. `SplashActivity` + `EntradaView`: 3 s con Canvas, anillos dorados, loto de fuego de 6 pétalos y ULTRON; un toque la salta y no se repite al regresar. El ojo que late sigue igual en la pantalla de bloqueo. |
| 6.3 | **Skills de imagen y video** (`ultron-voz/skills/imagen/SKILL.md` y `skills/video/SKILL.md` dicen qué hace cada una). **Imagen:** "hazme una imagen de…" con Pollinations gratis y sin key; sale en grande en el chat, se guarda en Galería > ULTRON y pregunta "¿Te la hago otra vez o te la cambio, jefe?". Botón 🖼 para mandar una foto: "hazla estilo ULTRON" se hace en el cel (`EstiloUltron`), o con IA si hay key de Pollinations. **Video:** "hazme un video de…" y "anímame esto" con la key de Pollinations, Runway, Replicate o Pika; 5 s, o 10 si pide más; loto en llamas mientras se hace, Play y Guardar, y se guarda en ULTRON > Videos. Si se cierra la app a la mitad, al abrirla lo sigue esperando y no se paga doble. **Ajustes > Skills:** interruptor para cada una y las API Keys cifradas (`Llaves`). Los servicios no se pudieron probar en vivo desde la compu: solo con servidores de mentiras hechos según su documentación. |
| 6.4 | **Keys gratis para imagen y video.** **Imagen:** Cloudflare primero (token y Account ID; gratis hasta 10,000 neuronas al día, unas 95 imágenes con `flux-2-klein-4b`), luego Pollinations sin key y al final Pollinations con key. Cloudflare también rehace tus fotos estilo ULTRON; si ninguna IA puede, se hace en el cel. **Video:** Zhipu primero (`cogvideox-flash`), con o sin foto; si falla, aunque sea a la mitad, pasa solo al siguiente que tenga key. **Ajustes > Skills:** seis servicios, cuáles son gratis y cuáles cobran, dónde se saca cada key, y con qué quedó lista cada skill. Código nuevo en `Pintores.kt`. También la skill para Claude `.claude/skills/generar-media/SKILL.md`, con las keys en variables de entorno. Igual que en la 6.3, los servicios solo se probaron con servidores de mentiras. |
| 6.6 | **Rescate** (`Rescate.kt`, `Gemini.kt`, `Tavily.kt`): si Groq no sabe, falla o se le acaba la cuota, la pregunta pasa sola a Gemini y luego a Tavily, que busca en internet y dice de qué páginas salió. Van cifradas. **Skill `disenador-ultron`:** "modo diseñador" hace páginas, logos SVG, tarjetas, pantallas de Compose y prompts de fondos, revisa capturas y se ve en el chat. |
| 6.7 | **Archivos** (`Archivos.kt`): abajo de cada código, "Guardar como archivo" pregunta el nombre y lo guarda en Descargas/ULTRON; si ya hay uno igual, pregunta antes de cambiarlo. "Abre mi archivo juego.py y arréglalo" lo lee y lo devuelve completo. Los archivos de otras apps se escogen en el selector de Android, sin pedir permiso. **Modo Negocio / Modo Ahorro** (`Negocio.kt`, `NegocioActivity.kt`): botón en la pantalla principal con el % de la meta. Hace 4 preguntas (ingreso, gasto, meta y fecha) y luego lleva la cuenta: ingreso, gasto, ahorro, progreso y días que faltan. Anota lo que le dices ("hoy gasté 150 en comida"), alerta si te pasas y a las 9 de la noche manda un recordatorio (la hora se cambia). Un día sin registrar no suma ahorro. Todo se queda en el cel. **Tono profesional en toda la app** (`Tono.kt`): directo, claro, sin bromas ni slang. Solo con la Creatividad al máximo contesta relajado. |
| 6.8 | **Control de TV Vios por WiFi** (Android TV / Google TV, protocolo Android TV Remote v2, sin infrarrojo). `TvRed.kt`: mensajes, certificado propio y emparejamiento. `ControlTv.kt`: buscar, conexión, Wake-on-LAN y voz. `TvActivity.kt`: la pantalla del control. En Ajustes > TV, "Buscar TV": se elige la TV, se ingresa el código que muestra y queda guardada. |
| 6.9 | **Canva y Diseños** (skill `.claude/skills/canva-ultron`; `Canva.kt` y `CanvaActivity.kt`). "Hazme un post para vender tacos a $25": prepara título, texto, llamado, colores e idea de imagen, copia el texto y abre Canva (la app, o canva.com si no está). Pregunta solo lo que falte. Nunca pone un precio ni una oferta que no se dijo. Botón "Canva / Diseños" en la pantalla principal: nuevo diseño, mis diseños y 3 colores del negocio. |
| 6.9 (42) | **Key vieja, NVIDIA y Modo Negocio con gráficas.** **Key vieja** (`KeyVieja.kt`): al instalar encima de una versión vieja, la key de Groq se pasa cifrada y se prueba. **NVIDIA** (`Nvidia.kt`): campo en Ajustes > Keys, solo pegar la key; contesta primero y si falla sigue Groq, Gemini y Tavily. Nemotron 3.5 Lightning para platicar y Kimi K3.1 Pro para código y textos largos. **Modo Negocio** (`Jornada.kt`, `GraficaView.kt`): pregunta días, horas, ingreso y si es fijo; gráfica de barras de la semana, línea del mes y de todo; "voy a ganar" por semana y mes. La meta de ahorro y los gastos siguen abajo. |
| 6.9.1 | **NVIDIA solo para código** y router: ULTRON decide solo a quién le toca. "Hazme el código y explícame" usa dos cerebros. "Probar mis keys" hace una llamada real. Sin internet, la pregunta queda en pausa y se contesta sola al regresar, aunque se cierre ULTRON. |
| 6.9.2 | **Links clicables y cambio de cerebro en silencio** (`Enlaces.kt`). `[Ver set en Cults](https://…)` se ve como "Ver set en Cults" en azul y abre la página; cualquier `https://` suelto también. La voz dice el nombre, no la dirección. Las fuentes de Tavily son links reales de la búsqueda. Si un cerebro falla, el que sigue contesta sin avisar: solo se ve "Pensando…" y la respuesta. Si se va el internet: "Sin internet, en pausa. Guardé tu pregunta." |
| 6.9.3 | **Todas las keys iguales** (`Keys.kt`): NVIDIA, Groq, Gemini, Tavily y Fish Audio en una sola tarjeta hasta arriba de Ajustes, con el mismo diseño y un solo GUARDAR KEYS, que además las prueba. |
| 7.1 (47) | **Auto-router** (skill `.claude/skills/ultron-v11`; `Cerebro.kt`). ULTRON lee el mensaje y elige la key solo, sin preguntar ni avisar: código → NVIDIA, Groq, Gemini; buscar → Tavily, Groq, Gemini; lo demás → Groq, Gemini, Tavily. Sin key dice solo "Te falta pegar la key de Groq en Ajustes.". **"Dame el archivo"** (`Entrega.kt`): código completo, guardado en Descargas/ULTRON, con link para abrirlo. **Modo Entrenador** (`EntrenadorActivity.kt`, `assets/ritmo/`): Ritmo completo sin internet, con ULTRON de mascota y colores negro, rojo y metal. **Fondo del chat** (`FondoChat.kt`): circuitos rojos como la imagen del usuario, animados (pulsos, luces, anillos, código y escaneo; quietos con ahorro de batería), con globos negros de orilla neón roja; lo suyo a la izquierda y ULTRON a la derecha. Se rehace con `graficos/fondo-chat/`. Ya no hay nada que descargar para contestar: el APK bajó a 8.7 MB. TV, Bocinas, Alarmas e Internet ahora vienen en `app/hogar/hogar.dex`, así que el APK ya se compila limpio con `build-local.sh`. |
| 7.2 (48) | **Cerebro local** (skill `.claude/skills/ultron-models`): el modelo Normal, `Qwen2.5-7B-Instruct` Q4_K_M, 4.68 GB. Pantalla CEREBRO con su descarga (`CerebroActivity.kt`, `BajaCerebro.kt`): solo con WiFi, sigue donde iba y revisa el archivo antes de usarlo. Contesta en el mismo chat cuando no hay internet, no hay keys o todas fallaron (`CerebroLocal.kt`, `Cerebro.local`); se ve mientras escribe. Lo que hay que buscar en internet sigue en pausa. Fish Audio: el link va directo a la página de las keys y el código de voz acepta el link `fish.audio/m/…`. |
| 7.3 (49) | **Gráficos 3D** hechos en Blender (`ultron-voz/graficos/modelos/2-cuerpo`): Modo Entrenador con gimnasio, camino de metal con neón, candados 3D, 44 ejercicios con el mismo ULTRON y **Pulso Final ULTRON vs JARVIS**, que ya es un juego. Toda la app con botones, barras y tarjetas de metal (`Metal.kt`). **GRATIS y PRO** (skill `.claude/skills/ultron-models`): `Plan.kt`, `PlanActivity.kt`; el código de PRO va solo como huella. **2 servidores** en `ultron-voz/servidor/` (Cloudflare), todavía sin subir: faltan sus cuentas. Cerebro **Coder** solo para PRO. Voz principal: Ultron en español latino. |
| 7.4 (50) | **6 cerebros, de gama baja a alta** (skill `.claude/skills/ultron-6-cerebros`). Normales, en GRATIS y PRO: **Ligero** 1,117 MB, **Medio** 2,104 MB y **7B** 4,683 MB. De código, solo PRO: **Coder Ligero** 1,117 MB, **Coder Medio** 2,104 MB y **Coder 7B** 4,683 MB. Ninguno se descarga solo, uno en uso a la vez, y ULTRON dice cuál le conviene al cel según su RAM. Sin WiFi pregunta antes de gastar datos. Lo que ya estaba descargado se queda. **Módulos** (`Modulos.kt`, `ModulosActivity.kt`): "¿Qué quieres instalar?" la primera vez y en Ajustes. El Modo Entrenador con Pulso Final ahora es el módulo **Fuercitas** (8 MB, `ultron-voz/modulos/`) y el APK bajó de 15.4 a 7.5 MB. **Página de descarga** para Netlify (`ultron-descarga/`, se arma con `ultron-voz/netlify/arma.py`; skill `.claude/skills/ultron-netlify-descarga`) y aviso de versión nueva (`Actualiza.kt`), que nunca actualiza solo. A quien lo instala desde cero ya no le dice Sergio. |
| 7.4.1 (51) | Arreglos de la 7.4: bajar otro cerebro ya no cambia el que está en uso; uno a medias de la 7.3 se puede seguir en un cel de 6 GB; si una descarga falla se puede borrar lo que llevas; botón Seguir en Módulos; "abre Fuercitas" y "usa el ligero" por voz. |
| 7.5 (52) | **Modo Escuela** como módulo (Matemáticas de 1° y 2°): lecciones y ejercicios GRATIS; examen, refuerzo y resúmenes PRO. Resúmenes con Gemini, o con el cerebro local sin internet. **PRO gratis con tu propia key de Gemini.** No se cobra nada (`COBRAR_PRO = false`). |
| 7.7 (54) | **Fotos de apuntes en Escuela** (skill `ultron-escuela-fotos`): hasta 8 páginas, resumen con Gemini, o con el lector del cel (ML Kit) y el cerebro local sin internet; se escucha, se copia y se guarda en "Mis apuntes". **Protección contra robo** (skill `ultron-proteccion-robo`): keys con Android Keystore, APK con R8 y ofuscado, una sola firma, módulos con huella firmada, y PRO solo con key. La 7.6 no se publicó: todo salió junto en la 7.7. |

### Falta probar en un cel de gama baja (3 a 4 GB de RAM)
- Que el Ligero y el Coder Ligero carguen sin que Android cierre ULTRON, y cuánto tardan en contestar.
- Que "Este te conviene, we" marque el Ligero.
- Cuánto se calienta y cuánta batería gasta.
- Pausar, cerrar la app y seguir la descarga donde iba.
- En uno de 6 GB: lo mismo con el Medio y el Coder Medio.
- **Los 2 de 3B (Medio y Coder Medio) tienen licencia no comercial.** Hay que cambiarlos antes de cobrar PRO.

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
- **Archivos:** "crea un archivo juego.py", "guárdalo como juego.py". "Dame el archivo" lo entrega completo con su link.
- **Mi trabajo:** "hoy sí trabajé", "hoy no trabajé", "ayer sí trabajé", "¿cuánto voy a ganar esta semana?", "¿cuánto voy a ganar este mes?", "muéstrame mi gráfica", "ahora solo trabajo de lunes a viernes", "cambia mi ingreso a 600"
- **Cerebros sin internet:** "abre los cerebros", "descarga el cerebro ligero", "usa el coder medio", "borra el cerebro"
- **Módulos:** "abre los módulos", "instala Fuercitas", "borra Fuercitas"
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
- Cerebro local: lo que contesta él no sale del cel. De internet solo baja el modelo, de Hugging Face, y no manda nada tuyo.
- Tu pregunta va a Groq, y si no supo, a Gemini y a Tavily, solo si pusiste su key. En la versión gratis, Google puede usar lo que preguntas para mejorar sus productos.
- Diseñador: una captura solo se manda a Gemini si pides revisarla o estás en modo diseñador.
- Lo de código va a NVIDIA y lo que pides buscar a Tavily. Las preguntas en pausa sin internet se guardan solo en el cel.
- Entrenador: tu progreso se queda en el cel. La foto de una comida va a Gemini solo cuando la tomas y si pusiste su key.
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
