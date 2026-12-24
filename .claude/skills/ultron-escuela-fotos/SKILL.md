---
name: ultron-escuela-fotos
description: Fotos de apuntes en el MODO ESCUELA de ULTRON Voz y su resumen para estudiar, con Gemini o con OCR y cerebro local. Usar cuando Sergio pida foto de mi apunte, cámara, galería, varias páginas, OCR, "no se lee", resumen de una foto o los apuntes guardados.
---

# ULTRON - FOTOS EN ESCUELA

Botón grande **"📷 Foto de mi apunte"**: tomar foto o elegir de la galería. Hasta 8 páginas juntas, en orden 1, 2, 3, y se pueden mover.

## Dónde está
| Qué | Archivo |
|---|---|
| Cámara, galería y achicar | `Fotos.kt` |
| Leer la foto sin internet | `Ocr.kt` (ML Kit, dentro del cel) |
| Quién hace el resumen | `EscuelaIA.kt`, función `fotos` |
| Mandar fotos a Gemini | `Gemini.kt` |
| Las pantallas | `ultron-voz/modulos/escuela/index.html` |

Si cambia la página, se publica como dice la skill `ultron-modo-escuela`.

## Quién lo hace
1. **Con internet:** Gemini ve las fotos, con la key que el usuario ya guardó.
2. **Sin internet, o si Gemini falla:** el cel saca el texto con OCR y el cerebro local hace el resumen.
3. **Sin internet ni cerebro:** se dice que no hay quién lo haga. No se inventa nada.

## El resumen
Para 1° o 2° de secundaria: idea principal, puntos importantes, palabras difíciles explicadas fácil y 5 preguntas para repasar. Se puede escuchar con la voz de Ultron, copiar y guardar en "Mis apuntes".

## Reglas
- Si no se lee: **"No se lee bien, tómala con más luz"**, y qué página. Nunca inventar.
- La foto se achica antes de mandarla, pero que se siga leyendo. Se le quitan la ubicación y los datos de la cámara.
- La foto solo va a Gemini con la key del usuario. Nunca a un servidor nuestro, a GitHub, a Netlify ni a la Galería. Se borra del cel al terminar.
- Es PRO, y PRO es gratis con tu propia key (skill `ultron-pro-por-key`). `COBRAR_PRO` sigue en `false`.
- Sin racha.
- Los apuntes guardados no se borran al cambiar de materia o de grado, ni al volver a GRATIS.

## Probar siempre
Foto borrosa, foto oscura, varias páginas en otro orden, sin internet, sin cerebro, cancelar, y cerrar la app con la cámara abierta.
