---
name: ultron-graficos
description: Crea todos los gráficos de ULTRON para MI propia app: logo, fondo de bloqueo negro con rojo, ULTRON transparente, iconos. Usar cuando diga "haz gráficos", "haz logo", "haz fondo", "quiero gráficos de Ultron".
---

# ULTRON GRÁFICOS - MI APP

## REGLA DE DISEÑO - SIEMPRE IGUAL
- Colores: Negro puro #000000, Rojo ULTRON #FF0000 y #D50000, Rojo oscuro #3D0000, Blanco #FFFFFF, Gris #CCCCCC
- Estilo: Futurista, robot, limpio, sin caricaturas, sin neón azul.
- Fondo siempre negro con rojo, nunca azul grisáceo.

## 1. LO QUE TIENES QUE CREAR

### A) Logo principal ULTRON
- Archivo: `res/drawable/ultron_logo.xml` en VectorDrawable
- Texto "ULTRON" en negritas, con ojos rojos de robot arriba.
- Versión normal y versión transparente con `alpha = 0.15` para poner detrás del teclado en la pantalla de bloqueo.
- Tiene que verse bien en chico (icono) y en grande (pantalla de bloqueo).

### B) Fondo de bloqueo
- Archivo: `res/drawable/fondo_bloqueo.xml`
- GradientDrawable: Negro al centro #000000, rojo oscuro en esquinas #3D0000 y #7A0000
- Encima, el logo ULTRON transparente al centro, grande, que no tape el teclado.

### C) Iconos del teclado
- Botones del 0 al 9, OK y Borrar ⌫
- Normal: Fondo gris oscuro #222222, texto blanco, borde rojo delgado.
- Al pulsar: Fondo rojo #FF0000 por 150ms, texto blanco más grande.
- OK: Siempre rojo #D50000, texto blanco "OK" en negritas.

### D) Icono de la app
- Archivo: `res/mipmap-xxxhdpi/ic_launcher.png` descrito en vector
- Cara de robot ULTRON roja sobre fondo negro, con borde rojo.
- Que se vea bien chiquito en la pantalla del cel.

### E) Icono de cara / huella
- Botón "😀 Desbloquear con mi cara / huella"
- Fondo negro, borde rojo, icono de cara + huella en blanco.

## 2. CÓMO LOS ENTREGAS
- No me des solo imágenes sueltas. Dame el código XML / SVG listo para copiar en `res/drawable/`
- Dime exactamente dónde va cada archivo.
- Si es un PNG, dame el SVG para que yo lo convierta sin que se vea borroso.

## 3. PARA PROBAR
- Cuando aplique el parche, la pantalla de bloqueo debe verse: fondo negro con rojo, ULTRON transparente gigante en medio, teclado con botones rojos al pulsar, y el OK completo no cortado.
