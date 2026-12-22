---
name: ultron-graficos-modelos-ultra
description: Crea gráficos y modelos 3D MUY detallados para ULTRON con Claude Opus 5.6, método de la guía paidbyfacu. Video con código, Blender, 3D Builds, logos, fondos. Usar cuando diga "gráficos Ultron", "modelos Ultron", "haz video", "haz 3D", "haz logo".
---

# ULTRON - GRÁFICOS Y MODELOS ULTRA DETALLADOS

## ORDEN
Los modelos se hacen **1 por 1**: se entrega uno, se espera el visto bueno y luego sigue el siguiente.

## REGLA DE ORO
Opus 5.6 NO genera fotos. Escribe código que dibuja. SIEMPRE entrega el código / archivo editable, nunca solo una imagen. Así puedo decirte "cambia el rojo" sin empezar de cero.

## ESTILO ULTRON - OBLIGATORIO EN TODO
- Colores: Negro #000000, Rojo ULTRON #FF0000 / #D50000, Rojo oscuro #3D0000, Blanco #FFFFFF, Gris metal #222222
- Material: Metal negro cepillado, bordes rojos brillantes, armadura de robot
- Luz: Luz roja desde abajo, sombra dura, reflejos metálicos
- Texto: "ULTRON" mayúsculas, negritas, gigante
- Prohibido: Azul, colores pastel, caricatura, estilo Disney, estilo cute
- Fondo: Negro con partículas rojas, humo rojo, chispas

## CÓMO PEDIR DETALLE - FÓRMULA OBLIGATORIA
Cada vez que te pida un gráfico, pregúntate y escribe esto antes de hacerlo:
1. QUÉ ES: qué objeto es
2. MEDIDAS: alto, ancho, profundo en cm
3. MATERIAL: metal, rugosidad, reflejo
4. LUZ: dónde está la luz, cuántos watts, qué color
5. CÁMARA: distancia, ángulo, lente
6. FONDO: qué hay detrás
7. QUÉ NO QUIERO: lo prohibido
8. REVISIÓN: saca 3 fotogramas, dime qué quedó falso y corrígelo

Si yo no te doy un dato, tú inventa el más lógico y dime cuál elegiste.

---

## MODELO 1 - CABEZA DE ULTRON (EL PRINCIPAL)
Usa este modelo para todo: logo, bloqueo, icono, video.

Prompt para copiar:
"Escribe script de Blender en Python para la cabeza de ULTRON:
- Forma: Casco de robot, 20cm alto, 15cm ancho, 18cm profundo. Frente plana, mandíbula angulosa, sin nariz, sin boca. 2 líneas en la frente como cejas enojadas.
- Material: Metal negro cepillado, rugosidad 0.3, metálico 0.9, bordes con filo rojo brillante #FF0000 de 2mm.
- Ojos: 2 rectángulos horizontales inclinados, rojos emisivos, intensidad 8, color #FF0000, que parpadean cada 3 segundos.
- Luces: Principal blanca arriba 1000W, roja abajo 500W, relleno tenue 100W.
- Cámara: A 60cm enfrente, 0 grados, lente 50mm, enfoque en los ojos.
- Fondo: Negro puro con humo rojo detrás.
- Render: Cycles, 1024 muestras, 1920x1080.
Renderiza, mira 3 fotogramas, dime qué quedó falso y corrígelo."

Entrega: .py + .blend + PNG render + 3 fotogramas de revisión.

## MODELO 2 - CUERPO COMPLETO DE ULTRON
"Escribe script de Blender para ULTRON cuerpo completo de pie:
- Altura total 180cm. Cabeza 20cm, torso 70cm con reactor rojo circular en el pecho de 10cm que late, brazos 70cm con garras de 3 dedos, piernas 80cm.
- Material: Armadura metal negro cepillado, uniones rojas brillantes en hombros, codos, rodillas.
- Pose: De pie, brazos ligeramente abiertos, cabeza inclinada 10 grados hacia abajo mirando a cámara, como vigilando.
- Luces: Roja desde abajo, blanca desde arriba, humo rojo detrás.
- Cámara: A 3 metros, lente 35mm, cuerpo completo.
- Render Cycles 1024 muestras, 1080x1920 vertical."
Entrega: .py + PNG + vista frontal, lateral y 3/4.

## MODELO 3 - LOGO ULTRON PARA APP
"En un solo archivo SVG, logo ULTRON:
- Texto ULTRON gigante, negritas, blanco con borde rojo de 3px.
- Arriba del texto, cara de robot simplificada: 2 ojos rojos inclinados.
- Versión 1: Fondo negro sólido.
- Versión 2: Fondo transparente, alpha 0.15, para poner detrás del teclado en pantalla de bloqueo.
- Versión 3: Icono cuadrado 512x512, cara de robot roja sobre negro, borde rojo, para ic_launcher.
- Que se vea nítido en chico y en grande, sin borrosidad."
Entrega: 3 SVG + 3 PNG 512, 1024, 2048 + dónde va cada uno en res/drawable y res/mipmap.

## MODELO 4 - FONDO DE BLOQUEO ANIMADO
"En UN SOLO archivo HTML, sin internet, vertical celular:
- Fondo negro con lava roja que se mueve lento abajo, partículas rojas flotando.
- ULTRON gigante transparente al centro, en el hueco entre los puntos del PIN y el teclado, con latido lento.
- Ojos rojos que parpadean.
- Que dure en bucle, que parezca video pero sea código."
Entrega: 1 HTML listo para abrir en celular.

## MODELO 5 - VIDEO INTRO 10 SEGUNDOS
"Video de 10 segundos con código, vertical 1080x1920, de ULTRON despertando:
- Plano 1 (0-2s): Negro, chispas rojas.
- Plano 2 (2-4s): Ojos rojos se prenden.
- Plano 3 (4-7s): Cara completa con glitch rojo.
- Plano 4 (7-10s): Texto ULTRON gigante + 'CELULAR PROTEGIDO POR ULTRON'.
- Haz versión rápida, saca 5 fotogramas, míralos, apunta qué queda falso y corrígelo. Luego entrega versión final + MP4 + HTML."
Entrega: HTML + MP4 + 5 fotogramas de revisión.

## MODELO 6 - DESBLOQUEO POR CARA
"Animación HTML de desbloqueo por cara:
- Cámara con marco rojo, línea roja que baja y sube escaneando.
- Si es correcto: 'ACCESO CONCEDIDO' verde, ojos verdes 1 segundo.
- Si es incorrecto: 'ACCESO DENEGADO' rojo, pantalla vibra, pide PIN.
- Botón 'Desbloquear con mi cara / huella' negro con borde rojo, completo, no cortado."
Entrega: 1 HTML.

## MODELO 7 - ANUNCIO ULTRON
"Anuncio estilo video de ULTRON, 10 segundos, HTML en un solo archivo:
- Texto gigante que entra con animación: 'ULTRON BLOQUEA' -> 'ULTRON SUENA' -> 'ULTRON TE PROTEGE'
- Fondo negro con partículas rojas, logo ULTRON gigante.
- Al final botón rojo 'PROTEGIDO POR ULTRON'."
Entrega: 1 HTML + MP4.

## CÓMO ENTREGAS SIEMPRE
1. Archivo editable: .py, .blend, .svg, .html, .stl
2. Render / foto final en PNG
3. 3 fotogramas de revisión con qué corregiste
4. Dime exactamente dónde va cada archivo en mi proyecto ultron-voz/
5. Dime qué prompt usar para cambiar color, tamaño o texto sin rehacer todo

## SI USAS 3D BUILDS
Cuando te pida modelo para imprimir, usa 3D Builds:
"Usa 3D Builds para la cabeza de ULTRON para mi mesa: metal negro, ojos rojos que se prenden, base redonda negra con texto ULTRON en rojo, que quepa en 15cm"
Entrega: STL para imprimir, 3MF para color, STEP para seguir en otro programa.
