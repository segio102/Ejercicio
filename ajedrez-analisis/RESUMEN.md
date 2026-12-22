# Mi Ajedrez: resumen

App de ajedrez para celular. Es una página web que no necesita instalar nada, con análisis de Stockfish, bots, puzzles y ejercicios de visión.

- **Abrir:** https://claude.ai/artifact/M6eE4nztmADB1GL8Uy18Kh
- **Código:** carpeta `ajedrez-analisis/`, rama `ccr-ab6cd68a-3n56kp`
- **Correr en tu compu:** `cd ajedrez-analisis && npx serve .` y abrir `http://localhost:3000`

> Abrir `index.html` con doble clic no funciona, porque el navegador bloquea Stockfish y los puzzles. Hay que abrirlo con un servidor, como `npx serve`.

---

## Archivos

| Archivo | Qué hace |
|---|---|
| `index.html` | Estructura de todas las pantallas |
| `style.css` | Diseño: tablero, menú y colores |
| `app.js` | Tablero, reglas, análisis con Stockfish, bots y tarjetas de pros y contras |
| `views.js` | Menú lateral, estadísticas, historial, variantes, entrenador, puzzles, ajustes y perfil |
| `vision.js` | Modo Visión del tablero (4 ejercicios) |
| `puzzles/n1.json`, `n2.json`, `n3.json` | 1000 puzzles de Lichess, uno por nivel |
| `lib/chess.js` | Reglas del ajedrez (chess.js 0.10.3) |
| `lib/stockfish.js` | Stockfish 10 para analizar tus jugadas |
| `lib/sf17/` | Stockfish 17.1 Lite para los bots |

Todo corre en el celular, sin servidor propio.

---

## Qué tiene la app

### Tablero y análisis
- Tablero hecho con CSS Grid y piezas Unicode. Se mueve tocando o arrastrando.
- Stockfish revisa cada jugada a profundidad 15 y le pone etiqueta: Brillante, Genial, Mejor, Excelente, Buena, Inexactitud, Error o Error grave.
- Barra de evaluación, "Mejor era…" y resumen con tu precisión al final.
- Si Stockfish no carga en 5 segundos, se puede jugar igual, pero sin análisis.

### Jugar contra bots
- 12 bots con nombres propios, de 250 a 2300 de rating; por ejemplo Pepe (250) y Don Fermín (2300).
- El bot espera a que leas tu jugada, luego dice "está pensando…" y después mueve. Hay 3 velocidades: Lenta, Normal y Rápida.
- Tarjeta verde **TU JUGADA** y tarjeta gris **JUGADA DE BOT**, cada una con sus pros y contras.

### Menú lateral
- **Jugar:** contra bots, contra el entrenador o de 2 jugadores.
- **Entrenador (Profe Tomás, 800):** el botón 💡 Pista te dice la mejor jugada y por qué, sin mover por ti.
- **Estadísticas:** victorias, derrotas, precisión y etiquetas, con gráficas.
- **Historial:** cada partida guardada, con sus jugadas y etiquetas. Se puede buscar y borrar.
- **Variantes:** Normal, Ajedrez 960 (sin enroque) y Solo peones.
- **Ajustes:** velocidad del bot, sonido, mostrar análisis y color del tablero (café, verde o azul).
- **Mi perfil:** nombre, avatar y rating estimado.
- **Jugar online, Torneos y Premium:** aparecen en gris con "Próximamente".
- Abrir el menú no reinicia la partida, y mientras está abierto se pausa el tiempo de lectura del bot.

### Puzzles
- **Básicos:** 16 mates en 1.
- **1000 puzzles reales de Lichess**, de la base oficial con licencia CC0:

| Nivel | Rating | Puzzles |
|---|---|---|
| Nivel 1 | 600–1000 | 300 |
| Nivel 2 | 1000–1400 | 400 |
| Nivel 3 | 1400–1800 | 300 |

- Hay 100 de cada tema: Mate en 1, 2 y 3, Mate del pasillo, Mate ahogado, Ataque doble, Clavada, Rayos X, Ataque descubierto y Pieza colgada.
- Todos tienen popularidad mayor a 80 y al menos 200 partidas jugadas. Ninguno se repite.
- Están validados con chess.js: la posición es legal y cada jugada de la solución también.
- En los puzzles de varias jugadas, el rival contesta solo. Si encuentras otro mate distinto en la última jugada, también cuenta.
- **Aprender:** 5 lecciones (enroque, captura al paso, coronar, jaque y mate del pasillo).
- **Diario:** un puzzle distinto cada día.

### 👁️ Visión del tablero
Son 4 ejercicios cortos para dejar de colgar piezas:

1. **🎯 ¿Qué está colgado?** Tocas las piezas atacadas y sin defensor, de los dos colores. Al terminar se pintan: verde defendida, amarillo atacada pero defendida, rojo colgada.
2. **⚔️ Jaques, capturas, amenazas.** Contestas 3 preguntas tocando piezas, y no puedes mover hasta contestarlas. Luego resuelves el puzzle.
3. **👻 Tablero fantasma.** Ves la posición 5 segundos y luego dices dónde estaba cada pieza: 4, 6 u 8 piezas según el nivel.
4. **🧠 Calcula 2 jugadas.** Eliges tu jugada y la respuesta del rival antes de mover. La app te dice si viste las dos.

- Los atacantes y defensores salen de las reglas de movimiento, no de Stockfish. Se compararon con python-chess en las 1000 posiciones y no hubo ninguna diferencia.
- **Nivel:** subes con 8 de 10 bien y bajas si fallas 4 seguidas.
- **Sesión:** 10 ejercicios mezclados, unos 5 minutos. Al final ves tus aciertos y cuántas colgadas se te pasaron, comparado con la sesión anterior.

---

## Datos guardados en el celular (localStorage)

| Clave | Qué guarda |
|---|---|
| `juego-ajedrez-opciones` | Ajustes |
| `juego-ajedrez-perfil` | Tu nombre |
| `juego-ajedrez-partidas` | Historial de partidas (hasta 200) |
| `juego-ajedrez-puzzles` | Puzzles resueltos y días del puzzle diario |
| `juego-ajedrez-nivel` | Último nivel de puzzles elegido |
| `juego-ajedrez-variante` | Variante elegida |
| `juego-ajedrez-bot` | Último bot |
| `juego-ajedrez-vision` | Nivel, racha, aciertos y sesiones de Visión |

---

## Límites conocidos
- Ajedrez 960 no tiene enroque, porque chess.js 0.10 no lo soporta.
- En los puzzles de Lichess, la respuesta del rival tiene que ser exactamente la de Lichess. Otra defensa razonable cuenta como fallo en "Calcula 2 jugadas".
- Jugar online, Torneos y Premium todavía no existen.

## Historial de cambios
| Commit | Cambio |
|---|---|
| `f78d616` | Primer ajedrez con chess.js, chessboard.js y Stockfish |
| `0cf83f7` | El tablero siempre se ve y se puede jugar sin Stockfish |
| `2c3f015` | Tablero propio en CSS Grid, chess.js y Stockfish locales |
| `e98fc13` | Modo contra bots y pros y contras de cada jugada |
| `459955f` | Tiempo del bot y tarjetas separadas (tú / bot) |
| `b28cc9c` | Menú lateral "Mi Ajedrez" con todas sus secciones |
| `b508e64` | 1000 puzzles reales de Lichess en 3 niveles |
| `0282dc8` | Modo Visión del tablero con 4 ejercicios |

## App de Android (APK)
- El proyecto está en la carpeta `android/`. Para generar `MiAjedrez.apk`, corre `./build.sh`; no necesita Gradle.
- Mete la app web completa dentro del APK y funciona sin internet.
- Requiere Android 5.0 o más nuevo.
- Para instalarlo: pasa el APK al celular, ábrelo y acepta "instalar apps de fuentes desconocidas".
- El botón atrás cierra el menú, luego regresa a Jugar y desde ahí sale de la app.
