---
name: ultron-widget-v2-animado
description: Widget ULTRON V2 para APK Android. Solo reactor + efectos, con animaciones de latido, prendido, muriendo, y control de acceso a apps específicas personalizadas. Usar cuando diga "widget ULTRON V2", "mejorar widget", "dar acceso a apps".
---

# ULTRON WIDGET V2 - SOLO REACTOR + EFECTOS + ACCESO A APPS

## LO QUE YA TENGO EN MI CEL - NO LO ROMPAS
Ya tengo el widget 2x2 puesto en mi pantalla de inicio como en mi screenshot:
- Fondo negro, reactor centrado, texto abajo "ULTRON DORMIDO"
- Hoy se ve plano, sin animación, sin brillo.
Quiero que se vea VIVO, no que cambies el tamaño ni el lugar. Solo mejora gráficos y animaciones.

## 1. GRÁFICOS - MEJORADOS, OBLIGATORIO

No uses 1 imagen fija. Usa 3 capas por estado, para que se vea con profundidad:

**Capa 1 - Reactor base:**
- `reactor_apagado.png` / `reactor_palido.png` / `reactor_encendido.png` (ya las tengo)

**Capa 2 - Efectos encima (tú los creas con código, no con imagen):**
- Anillo de luz roja alrededor del reactor que brilla y se expande
- Partículas rojas flotando, 12 partículas que suben lento
- Humo rojo tenue detrás, con alpha 0.3
- Reflejo rojo abajo del reactor, como en el piso

**Capa 3 - Brillo:**
- Cuando está encendido: `glow` rojo con blur, que pulsa
- Cuando está pálido: `glow` muy tenue, casi no se ve
- Cuando está apagado: sin glow, 0% opacidad

En XML el widget debe ser:
`FrameLayout -> ImageView fondo_negro -> ImageView glow -> ImageView reactor -> ImageView particulas -> TextView estado`

## 2. ANIMACIONES - ESTAS SON OBLIGATORIAS

No quiero que solo cambie la foto. Quiero que se ANIME:

**A) PRENDIENDO (de apagado a encendido):**
Duración total 1.2s
- 0ms: apagado, scale 1.0
- 200ms: parpadea 2 veces en pálido (palido -> apagado -> palido)
- 600ms: pasa a pálido, scale 1.0 -> 1.05, glow sube a 40%
- 1200ms: pasa a encendido, scale 1.05 -> 1.0, glow a 100%, chispazo rojo
- Texto cambia: "ULTRON DORMIDO" -> "DESPERTANDO..." -> "ESCUCHANDO..."

**B) LATIDO - CUANDO ESTÁ ESCUCHANDO:**
Loop infinito mientras escuche voz:
- Bum 1: scale 1.0 -> 1.08 en 150ms
- Bum 2: scale 1.08 -> 1.03 en 150ms, pausa 100ms
- Bum 3: scale 1.03 -> 1.08 en 150ms
- Vuelve a 1.0 en 400ms, pausa 300ms
- El glow sigue al latido: brilla más en el bum, baja en la pausa
- Si hablo FUERTE: latido más rápido (cada 700ms) y glow 120%
- Si hablo BAJITO: latido más lento (cada 1.5s) y glow 60%

**C) HABLANDO - CUANDO ULTRON RESPONDE:**
- Vibración rápida: scale 1.0 -> 1.03 -> 1.0 en 100ms, loop
- Ondas de voz: 3 círculos rojos que salen del reactor y se expanden y desaparecen
- Texto: "ULTRON HABLA..."

**D) MURIENDO - CUANDO NO ESCUCHA NADA:**
- 0-5s sin voz: latido cada vez más lento, glow baja de 100% a 30%
- 5s: pasa a PÁLIDO, con animación de desvanecido 500ms
- 5-15s: late 1 vez cada 2.5s, muy débil, partículas se apagan una por una
- 15s: efecto de APAGADO: glow baja a 0% en 600ms, scale 1.0 -> 0.95 -> 1.0, como si se le fuera la luz, texto "ULTRON SE DURMIÓ..."
- Si hablo en cualquier momento: CANCELA la muerte al instante y hace animación de PRENDIENDO rápida (600ms)

**E) APAGADO:**
- Sin animación, pero cada 10 segundos hace un parpadeo muy tenue rojo, como si estuviera respirando dormido. Solo para que se vea que sigue vivo.

## 3. WIDGET SOLO REACTOR + EFECTOS - NADA MÁS
- NO pongas botones, NO pongas barra de búsqueda, NO pongas lista de apps en el widget.
- Solo: reactor + glow + partículas + texto de estado abajo.
- Tamaño: 2x2, como ya lo tengo. Que se vea completo, sin recortar el reactor.
- Click en el widget:
    - 1 click: si está dormido lo despierta, si está despierto abre la app completa
    - Doble click: lo apaga a la fuerza / lo manda a dormir

## 4. ACCESO A APPS - ESTO SÍ SE PUEDE, ASÍ LO HACES

Sí se puede. ULTRON no va a controlar todo el cel, solo las apps que YO le autorice en una lista. Si le pido abrir una app que NO está en la lista, debe decir "No tengo permiso para esa app, Sergio".

**Archivo de permisos:**
Crea `UltronAppPermissions.kt` con esto:

```kotlin
object UltronAppPermissions {
  // YO, SERGIO, ELIJO QUÉ APPS PUEDE ABRIR ULTRON.
  // true = puede, false = no puede. Si no está en la lista, NO puede.
  val allowedApps = mutableMapOf(
    "whatsapp" to true,      // com.whatsapp
    "spotify" to true,       // com.spotify.music
    "youtube" to true,       // com.google.android.youtube
    "chrome" to true,        // com.android.chrome
    "camara" to true,        // cámara
    "galeria" to true,
    "llamadas" to true,
    "mensajes" to true,
    "instagram" to false,    // EJEMPLO: lo puse en false, no puede abrirlo
    "tiktok" to false,
    "facebook" to false,
    "banco" to false,        // NUNCA abrir apps de banco
    "configuracion" to false // NUNCA abrir ajustes solo
  )

  fun canOpen(appName: String): Boolean {
    return allowedApps[appName.lowercase()] == true
  }
}
```

## CÓMO QUEDÓ HECHO EN LA 5.14 (no cambiar sin razón)
- `Reactor.kt` = estados y tiempos. `ReactorDibujo.kt` = las 3 capas (glow, reactor, partículas), cuadro por cuadro: Android no deja usar ObjectAnimator en un widget.
- Un solo micrófono: `EscuchaService` le avisa a `Reactor`. No crear otro SpeechRecognizer.
- `ClicActivity.kt` (transparente) distingue 1 toque de 2: el widget solo avisa "lo picaron".
- Los permisos van por paquete, no por nombre. Todo lo que ULTRON abre pasa por `Sistema.abrir`, que revisa `UltronAppPermissions`. Si agregas un comando que abra algo, revisa con `deja(...)` ANTES de decir "Abriendo".
- Bancos y Configuración: nunca, ni agregándolas en Ajustes. Los paneles de Android (WiFi, Accesibilidad, No molestar) se ofrecen con notificación (`Sistema.ofrecerAjustes`), no se abren solos.
- Lo que el usuario cambia en Ajustes > APPS PERMITIDAS se guarda en el cel y le gana a la lista del código.
