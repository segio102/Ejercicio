---
name: ultron-modo-escuela
description: El MODO ESCUELA de ULTRON Voz, 1°, 2° y 3° de secundaria con lecciones, ejercicios, refuerzo, examen y resúmenes. Usar cuando Sergio pida modo escuela, lecciones, examen, refuerzo, materias nuevas, o quién hace los resúmenes, Gemini o cerebro local.
---

# ULTRON - MODO ESCUELA

Sale de Escuela V14.1 (`index.html` de la raíz, skill `exam-prep-secundaria`). **No se reescribe:** se reutilizan sus lecciones, ejercicios, refuerzo y examen.

## Dónde está
| Qué | Archivo |
|---|---|
| La página | `ultron-voz/modulos/escuela/index.html` |
| Hacer el zip | `python3 ultron-voz/modulos/arma.py` |
| Bajarla, link, peso y huella | `Escuela.kt` |
| La pantalla y el puente | `EscuelaActivity.kt` |
| Quién hace los resúmenes | `EscuelaIA.kt` |
| Lecciones ya hechas, por materia | `modulos/escuela/datos/*.json` y su lista en `indice.json` |
| Crear temas extra con IA (apagado: `EXTRAS=false`) | `EscuelaLecciones.kt` |

Es un módulo de "¿Qué quieres instalar?". No va dentro del APK.

## Para publicar un cambio de la página
Los pasos están en la skill `ultron-proteccion-robo`, en "Publicar uno": subir la versión, firmar, push, y poner commit y huella.

## GRATIS y PRO
- **GRATIS:** lecciones y ejercicios, sin internet. También las que ya creó la IA.
- **PRO:** crear lecciones nuevas, examen, refuerzo, y resúmenes y explicaciones con IA. PRO se da con la key propia (skill `ultron-pro-por-key`).

## Quién hace los resúmenes
1. Con internet: Gemini, con la key que ULTRON ya tiene guardada.
2. Sin internet, o si Gemini falla: el cerebro local instalado, automático.
3. Sin ninguno: lecciones, ejercicios, refuerzo y examen funcionan igual, sin resumen de IA.

Un letrerito chiquito dice "Gemini" o "Cerebro local"; en las lecciones creadas, también "Groq". Es la única parte de ULTRON que lo dice.

## Reglas
- **Nada de racha**, días seguidos ni castigos por no entrar.
- No se pide la key aquí ni hay otro lugar para guardarla. La página nunca la recibe.
- Guarda grado, materia, avance, errores y última calificación.
- Lee la pregunta en voz alta y explica por qué fallaste. Nunca da la respuesta antes de que contestes.
- En el examen no hay ayuda.
- Rojo ULTRON y azul Jarvis, texto y botones grandes, nada cortado a 320 px.
- Matemáticas de 1° y 2° va dentro de la página y no se toca. La IA queda solo para temas extra (skill `ultron-escuela-materias-ia`).

## Materias ya hechas (desde la 7.8)
Cada materia es un JSON en `datos/` más su línea en `indice.json`. Agregar una no toca `index.html`.
- **Temario:** solo el Programa Sintético de la Fase 6 de la SEP (2024). Ciencias es Biología en 1°, Física en 2° y Química en 3°. Geografía solo va en 1°. Taller y Tecnología van juntas: "Tecnología / Taller".
- **Cada lección:** `id` fijo para siempre (con él se guarda el avance), 3 a 6 párrafos, un ejemplo, 3 o 4 ideas clave y 5 preguntas de 4 opciones, con `a` = la correcta y `e` = por qué. Se aprueba con 4 de 5.
- **Original:** nada copiado de libros. Texto plano, sin HTML.
- **Revisión obligatoria:** alguien que no la escribió contesta el examen a ciegas, y luego revisa datos y temario. Las cifras que caducan se escriben con su año.
- Sergio aprueba la calidad de Biología de 1° antes de hacer las demás.

## Ojo con los menores
Los [términos de Gemini](https://ai.google.dev/gemini-api/terms) piden 18 años y no permiten usarlo en apps para menores. En la versión gratis, Google puede usar y leer lo que se manda. Antes de repartir el modo escuela a alumnos hay que decidir esto con Sergio; el cerebro local no tiene ese problema.
