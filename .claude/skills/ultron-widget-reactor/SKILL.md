---
name: ultron-widget-reactor
description: Widget de ULTRON para APK Android que se enciende cuando hablas y se muere cuando no escucha nada. Usa imágenes del reactor, SpeechRecognizer, servicio en segundo plano. Usar cuando diga "widget ULTRON", "reactor widget", "que se encienda cuando hablo".
---

# WIDGET ULTRON - REACTOR QUE VIVE Y MUERE

## IDEA
Es un widget de 2x2 en la pantalla de inicio. No es un botón bonito, es el corazón de ULTRON.
- Si hablas -> SE ENCIENDE rojo fuerte, late
- Si dejas de hablar 5 segundos -> SE PONE PÁLIDO
- Si dejas de hablar 15 segundos -> SE MUERE, se apaga negro
- Si vuelves a hablar -> RESUCITA, de pálido a encendido

## IMÁGENES (ya están, NO generarlas otra vez)
En `ultron-voz/app/src/main/res/drawable-nodpi/`, con el disco del mismo tamaño y centrado en las 3:
- `reactor_apagado.webp` = negro total, sin luz
- `reactor_palido.webp` = rojo pálido, apenas prendiendo
- `reactor_encendido.webp` = rojo fuerte, con rayos y fuego

## ESTADOS - OBLIGATORIO (5 exactos)
1. **MUERTO / APAGADO** `IDLE_OFF`: reactor_apagado, "ULTRON DORMIDO", gris #888888, sin animación
2. **DESPERTANDO / PÁLIDO** `WAKEUP`: reactor_palido, "DESPERTANDO...", 800 ms, luego ENCENDIDO si sigo hablando
3. **ENCENDIDO / ESCUCHANDO** `LISTENING`: reactor_encendido, "ESCUCHANDO...", late 1.0 -> 1.08 cada 1.2 s, brillo según el volumen de mi voz
4. **HABLANDO / RESPONDIENDO** `SPEAKING`: reactor_encendido al 150%, "ULTRON HABLA...", vibra rápido con ondas rojas mientras hable
5. **MURIENDO** `DYING`:
   - 0-5 s sin voz: de ENCENDIDO a PÁLIDO
   - 5-15 s: PÁLIDO, late cada vez más lento
   - 15 s: APAGADO, brillo a 0 en 500 ms y "ULTRON SE DURMIÓ..."
   - Si hablo en cualquier momento, vuelve a ENCENDIDO al instante

## CLICK
- MUERTO -> lo despierta y dice "Sistemas en línea, Sergio"
- ENCENDIDO -> abre la app completa

## CÓMO QUEDÓ HECHO (no cambiar sin razón)
- `Reactor.kt` = estados y dibujo. `ReactorWidget.kt` = AppWidgetProvider.
- NO hay un segundo servicio ni otro SpeechRecognizer: `EscuchaService` le avisa a `Reactor` (voz, volumen, silencio). Dos micrófonos se pelean y "Oye ULTRON" deja de jalar.
- Revive con `onBeginningOfSpeech`, no con `onReadyForSpeech`: ese sale en cada reinicio de la escucha y nunca se moriría.
- Android no deja usar ObjectAnimator en un widget: se dibuja cuadro por cuadro, solo con la pantalla prendida.
