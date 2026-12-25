---
name: ultron-escuela-materias-ia
description: Las lecciones que faltan en el MODO ESCUELA de ULTRON Voz (Biología, Física, Historia, Español y las demás) las crea la IA - primero Groq, luego Gemini, luego el cerebro local. Usar cuando Sergio pida más materias o lecciones, Biología, "que las haga Groq", quién creó una lección, lecciones guardadas, lecciones con respuestas mal, o el modelo de Groq para Escuela.
---

> **Desde la 7.8 (24 de diciembre de 2026):** las materias ya vienen hechas en el paquete (skill `ultron-modo-escuela`). Esto queda solo para **temas extra**, y está apagado en la página (`EXTRAS=false`). El cerebro local pide mínimo el Normal de 3B: el Ligero no logró ni una lección, y el 3B falló 4 de 28 preguntas.

# ULTRON - MATERIAS CREADAS POR IA

Matemáticas no cambia: sus lecciones ya vienen hechas. Las otras 10 materias tienen un temario fijo de 25 títulos por grado, escrito en la página. Un título se puede corregir, pero nunca mover ni quitar: su lugar es la clave de la lección guardada. Cada lección se crea la primera vez que se abre.

## Quién la crea, en este orden
1. **Groq**, con la key del usuario.
2. **Gemini**, con la key ya guardada, si Groq falla o da límite (429).
   - El plan gratis de Groq se acaba por minuto y una lección gasta más que eso. Si Groq pide esperar un minuto o menos, se espera y la acaba él. Si es más, sigue Gemini.
3. **Cerebro local**, sin internet o si los dos fallan. Si sí contestaron pero sus preguntas no pasaron la revisión, no se intenta con el local: saldrían peor.

Si no hay ninguno, se dice qué falta. Nunca se inventa una lección a medias.
En pantalla siempre dice quién la hizo: **"Hecha por Groq"**, **"Gemini"** o **"Cerebro local"**, y que puede tener errores.

**Las fotos de apuntes y los resúmenes no usan Groq:** siguen con Gemini y, sin internet, OCR + cerebro local (skill `ultron-escuela-fotos`).

## Se crea una vez, se revisa y se guarda
- **Dos revisiones, sin excepción.** Primero el código: 4 opciones distintas y nada repetido. Luego otra llamada a la IA contesta las preguntas sin saber cuál se marcó. Solo se queda la pregunta que tiene **una sola respuesta correcta** y es la marcada.
- Mínimo 12 preguntas buenas con Groq o Gemini, y 4 con el cerebro local. Máximo 20.
- Si no alcanzan las preguntas buenas, no se guarda nada y se avisa.
- Se guarda en el cel. Después se repasa sin internet, sin gastar key y sin PRO.
- No se borra al cambiar de materia o de grado, ni al volver a GRATIS. "Hacerla de nuevo" pregunta antes, y si la nueva no sale se queda la anterior.
- A la IA solo se le manda materia, grado y título. Ningún dato del alumno.

## La key de Groq
- Se pone en Ajustes > KEYS, junto a las demás. En Escuela solo hay un botón que lleva ahí: la página nunca la recibe.
- Cifrada con Android Keystore y amarrada a ese cel, igual que la de Gemini. Nunca en el código, GitHub, Netlify ni logs.
- Si sirve, da **PRO gratis**, igual que la de Gemini (skill `ultron-pro-por-key`). `COBRAR_PRO` sigue en `false`.

## El modelo de Groq no va fijo
- La app le pregunta a Groq qué modelos tiene (`/openai/v1/models`) y escoge de esa lista. Si Groq quita uno, toma otro sola.
- Preferidos en diciembre de 2026: `openai/gpt-oss-120b` y luego `openai/gpt-oss-20b`. Son los que Groq recomienda en lugar de los Llama que apagó en agosto.
- Antes de cambiar los preferidos, revisar la documentación oficial: [modelos](https://console.groq.com/docs/models) y [los que van a apagar](https://console.groq.com/docs/deprecations). Nunca escribir un nombre de memoria.
- Groq no publica una lista de idiomas. El español del 120b sale de la ficha de OpenAI: 85.9 en su examen de varios idiomas.

## Dónde está
| Qué | Archivo |
|---|---|
| Crear, revisar y guardar lecciones | `EscuelaLecciones.kt` |
| Groq, su key y sus modelos | `GroqTurbo.kt` |
| Gemini y cerebro local de respaldo | `EscuelaRespaldo.kt` |
| PRO por key | `Plan.kt` |
| Temarios y pantallas | `ultron-voz/modulos/escuela/index.html` |
| Las lecciones creadas | en el cel, carpeta privada `escuela_ia` |

Si cambia la página, se publica como dice la skill `ultron-modo-escuela`.

## Probar siempre
- Biología con Groq, con Groq caído (429 y sin respuesta) y sin internet.
- Pregunta con dos respuestas correctas o con la marcada equivocada: tiene que quedar fuera.
- Abrir una lección guardada sin internet y en GRATIS: abre y no gasta key.
- Groq quita un modelo. Cancelar a la mitad. Sin ninguna key ni cerebro.
- PRO con solo Groq, con las dos, y quitando una.

## La verdad
- Las dos revisiones quitan muchos errores, no todos: la IA que revisa también se puede equivocar. Por eso el aviso en pantalla.
- La explicación de la lección no pasa por la segunda revisión, solo las preguntas.
- El cerebro local hace lecciones más cortas, se equivoca más y puede tardar de 15 a 40 minutos por lección (calculado, no medido). Se avisa antes de empezar.
- Groq y Gemini piden 18 años para tener cuenta. Antes de repartirlo a alumnos hay que decidirlo con Sergio (skill `ultron-modo-escuela`).
