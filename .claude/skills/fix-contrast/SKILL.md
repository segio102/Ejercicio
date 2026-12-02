---
name: fix-contrast
description: Arregla pantallas con bajo contraste donde el texto blanco sobre fondo beige o claro casi no se ve. Úsala cuando el usuario mande una captura de una app con texto invisible, que no se distingue el fondo, o que pida mejorar legibilidad / accesibilidad.
---

# Fix Contrast - Arreglar Bajo Contraste

## Cuándo usarme
Cuando el usuario diga cosas como:
- "Casi no se ve la diferencia entre el fondo y lo demás"
- "Lo puedes arreglar?"
- "No se lee el texto"
- Mande una screenshot con texto blanco sobre fondo claro

## Qué haces

1.  **Analiza la captura:**
    - Identifica fondo claro (beige, crema, gris claro, blanco roto)
    - Identifica textos, números, botones y círculos en blanco o gris claro que se pierden

2.  **Diagnóstico:**
    - Dile al usuario que es un problema de contraste
    - El contraste blanco sobre beige es < 2:1, cuando WCAG pide mínimo 4.5:1 para texto normal

3.  **Arreglo:**
    - Cambia TODO el texto blanco sobre fondo claro a **#111111 o #000000**
    - Botones `Salir`, `Saltar`, `Pausar`: texto negro sobre blanco con borde negro de 2px
    - Números grandes (ej: timer `29`): negro, bold
    - Círculos de progreso: borde negro de 3px, no blanco
    - Títulos (`Cuello`, `Sigue: Hombros`): negro, bold
    - Descripciones (`Gira lento, 5 para cada lado`): negro #222222
    - NO cambies el layout, NO muevas botones, NO cambies al personaje, NO cambies los textos
    - Mantén el mismo fondo beige, solo un poco más oscuro si hace falta: `#F5EFE6` -> `#EDE4D3`

4.  **Entrega:**
    - Genera la imagen arreglada con el mismo layout
    - Explica en lista qué cambiaste
    - Aclara: "No puedo cambiar la app real, esto es un mockup para mandarle a los devs"

## Ejemplo de salida
"Arreglado: Cuello en negro, 29 en negro con círculo negro, Salir/Saltar en negro sobre blanco..."

## Prohibido
- No decir "ya quedó arreglada la app" - solo es un mockup
- No cambiar colores a neón o a otros colores raros
- No inventar botones nuevos
