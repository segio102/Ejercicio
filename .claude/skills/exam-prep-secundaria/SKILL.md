---
name: exam-prep-secundaria
description: App de estudio "Reto de Estudio" (index.html) para 1° y 2° de SECUNDARIA, nunca prepa. Úsala cuando pidan agregar, arreglar o extender esa app o sus materias. Los ejercicios YA VIENEN HECHOS (fijos), NO los crea la IA; la IA de Google Gemini solo hace resúmenes. 11 materias × 25 lecciones × 8 retos, examen final de 20 (15 texto + 5 con imagen), refuerzo solo con lo fallado. Sin vidas, sin XP, sin pista.
version: 14.1.0
---

# Reto de Estudio V14.1 — 1° y 2° de secundaria: ejercicios fijos, la IA solo resume

## Idea
- Nivel OBLIGATORIO: 1° y 2° de secundaria (12–14 años).
- PROHIBIDO: cálculo, integrales, derivadas, límites, logaritmos, matrices, trigonometría/física/química de prepa.
- Los ejercicios NO los crea la IA: ya vienen hechos y fijos dentro del HTML.
- La IA (Gemini, con la llave del usuario) SOLO hace resúmenes.

## Reglas de oro
1. Todo en UN solo HTML (`index.html`; `escuela.html` e `index.txt` son copias idénticas). Mobile-first, fondo blanco, max-width 520px, padding 16px.
2. Sin vidas, sin XP, sin racha.
3. Páginas editables −10/+10 y presets 10, 15, 30, 50, 100, 180, 300, 500 (nunca 180 fijo).
4. Nunca cortar texto.
5. Solo botón +. Prohibido foquito, pista, hints.
6. Nunca genérico: todo con tema real + 1 dato + 1 ejemplo. Prohibido "Lee despacio, subraya, haz esquema, Tema 1".
7. Nunca repetir preguntas: los 200 ejercicios por materia son distintos; refuerzo y examen usan ejercicios que no salieron en las lecciones.
8. Reinicio obligatorio al cambiar de materia o de grado: borra progreso, examen, refuerzo, chat y apuntes. NO borra la llave.
9. En el examen la IA se bloquea: "En examen no te puedo ayudar, tú puedes 💪".
10. Sin llave / sin internet / si Gemini falla, la app sigue funcionando con ejercicios + resúmenes ya hechos. Nunca pantalla en blanco.

## Setup
Llave Gemini opcional (guardar/borrar, enlace a aistudio.google.com) → 🎓 grado 1° / 2° → 📚 materia (11) → 📖 tema opcional → 📄 apuntes opcionales (foto/PDF/texto) → páginas → 🚀 EMPEZAR.
- Ciencias cambia por grado: 1° = Ciencias (Biología), 2° = Ciencias (Física).
- Materias que todavía no tienen banco se muestran con 🔜 y un aviso, no se pueden iniciar.

## Cómo están hechos los ejercicios (en el código)
- `BANKS = {"1°": {"Matemáticas": M1, …}, "2°": {"Matemáticas": M2, …}}`.
- Cada lección: `L(nombre, X, [queEs, analogia, ejemplo, enExamen, errorComun, detail], g, im)`.
  - `X`: resumen ya hecho de 2 renglones con 1 dato.
  - `g(j, im)`: generador FIJO; el mismo `j` da siempre el mismo ejercicio `{q, o[4], a, e, w, img}`.
    `e` = por qué la correcta es correcta; `w[i]` = por qué la opción i está mal.
  - `im: true` si la lección puede dar pregunta con imagen (SVG). Cada materia necesita al menos 5 lecciones con imagen.
- Reparto de `j`: lección 0–7 · refuerzo 8–23 · examen 24–35 (un intento por valor) · "ejemplo parecido" j+40.
- En materias de texto (Historia, Español…) `g` puede ser una lista de 36 preguntas escritas a mano: `j => Q(...lista[j])`.
- `Q(q, correcta, [[mal, porQué]…], explicación, img)` acomoda las 4 opciones y sus explicaciones.
- Antes de entregar, probar con node: para cada lección y j de 0 a 35, 4 opciones distintas, sin `undefined/NaN`, y sin preguntas repetidas.

## La IA en la app — solo resúmenes
`llamarGemini(prompt, partes)` con `responseMimeType: application/json`, limpia ```json, `JSON.parse`, y si falla regresa `null` → se usa lo ya hecho.
Prompt base: estudiante de 1°/2° de secundaria, materia, grado y tema; nunca dar la respuesta del ejercicio; nunca temas de prepa; solo JSON; nunca genérico.
1. Resumen de la lección (5 puntos + 3 que no olvides + analogía + ejemplo; botón "+ más detallado").
2. Resumen de tus apuntes (5 puntos de SUS apuntes + lo más importante + 3 preguntas que te pueden hacer). La foto/PDF va como `inline_data`.
3. Por qué fallaste (sin dar la respuesta: qué confundió, 3 puntos, ejemplo parecido, pregunta para ti).
4. Resumen final antes del examen (10 puntos + 3 trampas), y resumen de lo que fallaste tras reprobar.
- IA tutora: botón flotante 🤖; responde resumen de 4 renglones + ejemplo parecido + pregunta de regreso. Sin llave, usa el resumen ya hecho de la lección que coincide con lo que preguntó.

## Flujo
Setup → por lección: resumen (ya hecho + IA) → 8 retos fijos → si fallas, "💛 por qué fallaste" → al terminar las 25: resumen final → examen de 20 (15 texto + 5 imagen, sin ayuda) → ≥14 🎉 / <14: resumen de lo fallado + refuerzo (8 ejercicios nuevos por lección fallada) → examen otra vez con preguntas nuevas, hasta pasar.

## Diseño
Fondo #fff, cards #f3f5fb borde #dde2ef. Resumen IA #E8F0FE borde #1A73E8. Learn #e8eefe borde #2f5bea. Why #fff4d6 borde #d9a800. Detalle + #FFF8E1 borde #E8A800. Examen #F3E8FF borde #7C3AED. Refuerzo #FFF4E5 borde #FF8A00. Emojis: 🧠 ➕ ❌ ✅ 💛 📖 🔄 🎯 📚 🎉 😅 🖼️ 🤖 🔑 🚀 📄 📝 🎓

## Temas por materia (25 cada una)
Estado: ✅ Matemáticas 1° y 2° hechas. 🔜 las demás (se agregan una por una).

MATEMÁTICAS 1°: Números naturales y enteros · Suma y resta con signo · Multiplicación y división con signo · Fracciones: qué son · Suma y resta de fracciones · Multiplicación de fracciones · Decimales · Porcentajes fáciles · Proporcionalidad · Regla de tres · Potencias sencillas · Raíz cuadrada sencilla · Álgebra: qué es x · Expresiones algebraicas · Ecuaciones 1er grado 1 · Ecuaciones 1er grado 2 · Problemas con ecuaciones · Plano cartesiano · Ángulos · Triángulos · Cuadriláteros · Perímetro · Área · Volumen de prismas · Probabilidad y gráficas

MATEMÁTICAS 2°: Repaso: enteros y fracciones · Números decimales y porcentaje · Proporcionalidad directa · Proporcionalidad inversa · Regla de tres compuesta · Potencias y raíz · Expresiones algebraicas 2 · Ecuaciones 1er grado · Problemas con ecuaciones · Sistema de ecuaciones (suma y resta) · Plano cartesiano y gráficas · Función lineal · Ángulos y rectas · Triángulos y Pitágoras sencillo · Cuadriláteros · Círculo: perímetro y área · Prismas y pirámides · Volumen · Medidas y conversión · Estadística: media, mediana, moda · Probabilidad · Sucesiones · Jerarquía de operaciones · Problemas de la vida real · Repaso final 2°

CIENCIAS 1° (BIOLOGÍA): Qué es la Biología · La célula: qué es · Partes de la célula · Célula animal y vegetal · Los 5 reinos · Plantas · Animales · Hongos y bacterias · Ecosistemas · Cadena alimenticia · Fotosíntesis · Respiración · Digestión · Circulación · El cuerpo humano: sistemas · Huesos y músculos · La salud · Alimentación sana · Reproducción · Pubertad y cambios · Cuidado del medio ambiente · Contaminación · El agua · Experimento sencillo · Biología en tu vida

CIENCIAS 2° (FÍSICA): Qué es la Física · Magnitudes y unidades · Movimiento y reposo · Velocidad y rapidez · Aceleración · Gráficas de movimiento · Fuerza · Leyes de Newton 1 · Leyes de Newton 2 y 3 · Fricción · Gravedad y peso · Trabajo mecánico · Energía cinética · Energía potencial · Conservación de energía · Temperatura y calor · Dilatación térmica · Propagación del calor · Ondas y sonido · Luz y reflexión · Refracción y lentes · Electricidad y carga · Circuitos eléctricos · Magnetismo · La Física en tu vida

ESPAÑOL 1° y 2° (misma base, 2° más difícil): Idea principal · Ideas secundarias · Resumen · Síntesis y paráfrasis · Tipos de texto · Texto narrativo · Texto descriptivo · Texto argumentativo · Texto expositivo · El cuento · La novela · La poesía y rima · La noticia · La entrevista · La carta formal · Signos de puntuación · Acentuación · Homófonos · Sinónimos y antónimos · Prefijos y sufijos · Sujeto y predicado · Verbos y tiempos · Adjetivos y adverbios · Ortografía b/v, s/c/z, h · Exposición oral

HISTORIA 1°: Qué es la Historia · Línea del tiempo · Primeros humanos · Mesopotamia · Egipto · Grecia · Roma · Edad Media · Mayas · Aztecas / Mexicas · Incas · Conquista · Virreinato · Independencia · Reforma · Porfiriato · Revolución · Constitución 1917 · Segunda Guerra Mundial · Guerra Fría · Globalización · Derechos humanos · Migración · Patrimonio · Historia de mi comunidad

HISTORIA 2°: Repaso: Historia y fuentes · México prehispánico · Mayas · Aztecas · Conquista · Virreinato · Independencia: inicio · Independencia: consumación · Primer Imperio y República · Reforma · Porfiriato · Revolución: inicio · Revolución: líderes · Revolución: Constitución 1917 · México contemporáneo · Segunda Guerra Mundial · Guerra Fría · Globalización · Derechos humanos · Migración · Cultura y patrimonio · Personajes clave · Causa y consecuencia · Historia y presente · Mi comunidad

GEOGRAFÍA 1° y 2°: Qué es la Geografía · Mapas y sus elementos · Escala y coordenadas · Latitud y longitud · Relieve · Ríos, lagos y mares · Clima y tiempo · Climas de México · Vegetación y ecosistemas · Población y densidad · Migración · Ciudades y campo · Recursos naturales · Agricultura y ganadería · Industria y servicios · Comercio · Contaminación · Cambio climático · Desastres naturales · México: estados y capitales · América: países · Europa, Asia, África y Oceanía · Zonas horarias · Cuidar el planeta · Geografía de mi comunidad

INGLÉS 1°: Greetings · Verb To Be · Pronombres · Artículos a/an/the · Plurales · Presente Simple · Rutinas · Presente Continuo · There is / There are · Preposiciones de lugar · Preposiciones de tiempo · Can / Can't · Vocabulario: escuela · Vocabulario: casa y familia · Vocabulario: comida · Vocabulario: cuerpo · Describir personas · Describir mi día · Reading corto · Writing: oración · Listening: números · Preguntas con What/Where/Who · Mi ciudad · Mi familia · Mi presentación

INGLÉS 2°: Repaso: To Be y Presente Simple · Presente Continuo · Pasado Simple: was/were · Pasado Simple: regulares · Pasado Simple: irregulares · Futuro: going to · Futuro: will · Must / Should · Comparativos · Superlativos · There is / There are · Preposiciones · Vocabulario: escuela · Vocabulario: casa · Vocabulario: comida · Vocabulario: ropa y clima · Describir lugares · Contar una historia en pasado · Reading: idea principal · Writing: párrafo corto · Mi fin de semana · Mis vacaciones · Mis planes · Entrevista corta · Mi proyecto en inglés

ARTES 1° y 2°: Qué es el arte · Punto y línea · Color: primarios · Color: secundarios y cálidos/fríos · Formas y figuras · Textura · Composición · Perspectiva · Dibujo y sombreado · Pintura · Escultura · Fotografía · Música: ritmo · Música: melodía · Danza · Teatro · Arte prehispánico · Muralismo mexicano · Frida Kahlo y Diego Rivera · Arte popular · Arte y emociones · Collage · Arte digital · Exposición de arte · Mi proyecto artístico

EDUCACIÓN FÍSICA 1° y 2°: Calentamiento · Frecuencia cardiaca · Resistencia · Fuerza · Flexibilidad · Velocidad · Coordinación · Equilibrio · Juegos de equipo · Fútbol · Basquetbol · Voleibol · Atletismo: carreras · Atletismo: saltos · Atletismo: lanzamientos · Higiene y deporte · Hidratación · Alimentación y energía · Lesiones y prevención · Estiramiento · Deportes y valores · Juego limpio · Mi rutina · Deporte y salud mental · Mi reto físico

FCyE 1° y 2°: Qué es ser ciudadano · Derechos de niños · Deberes · Igualdad y equidad · Respeto y tolerancia · Empatía · Honestidad · Justicia · Libertad · Democracia · Voto y participación · Constitución Mexicana · Gobierno: poderes · Leyes y normas · Bullying · Acoso en redes · Diversidad cultural · Género e igualdad · Medio ambiente · Prevención de adicciones · Toma de decisiones · Resolución de conflictos · Proyecto de vida · Mi comunidad · Mi compromiso cívico

TALLER 1° y 2°: Seguridad en el taller · Herramientas básicas · Medición · Materiales: madera · Materiales: metal · Materiales: reciclados · Dibujo técnico · Corte y pegado · Armado de un proyecto · Electricidad básica · Circuito simple · Soldadura (teoría) · Computación en taller · Diseño de un producto · Presupuesto · Trabajo en equipo · Calidad y acabado · Cuidado de herramientas · Emprendimiento · Mi primer producto · Presentar mi proyecto · Errores comunes · Mejora de mi proyecto · Taller y medio ambiente · Mi proyecto final

TECNOLOGÍA / COMPUTACIÓN 1° y 2°: Qué es la tecnología · Partes de la computadora · Hardware y software · Sistema operativo · Teclado y atajos · Internet · Buscadores · Correo electrónico · Documentos en la nube · Presentaciones · Hojas de cálculo · Seguridad en internet · Contraseñas seguras · Fake news · Ciberbullying y cuidado · Redes sociales con responsabilidad · Programación: qué es · Algoritmos · Scratch / bloques · Robots y sensores · Inteligencia Artificial: qué es · Cómo usar la IA para estudiar · Crear un proyecto digital · Presentar mi proyecto · Mi proyecto tecnológico
