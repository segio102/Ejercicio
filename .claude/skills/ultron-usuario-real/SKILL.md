---
name: ultron-usuario-real
description: Usar antes de entregar cualquier APK de Ultron, al agregar funciones, permisos o ajustes, y cuando Sergio pregunte qué le falta a la app. Obliga a revisar Ultron como usuario nuevo y enojado, no como su programador.
---

# Ultron como usuario real (modo hater)

## Regla principal
Antes de entregar una versión, ponte en los zapatos de alguien que
bajó Ultron hoy, no conoce a Sergio, no sabe qué es una API key y
no va a leer un manual. Si ese usuario se atora, es bug, aunque el
código esté perfecto.

## Revisión obligatoria antes de entregar un APK
Recorre esta lista y reporta en el resumen de entrega qué pasó con
cada punto. No entregar en silencio si algo falla.

### 1. Primer arranque (onboarding)
- Un usuario nuevo debe saber qué hacer sin preguntar: qué permiso
  dar primero, para qué sirve cada uno, y dónde sacar su key.
- Cada permiso se pide de uno en uno, explicando en una frase qué
  gana el usuario. Nunca aventar todos los permisos de golpe.
- Si falta una key, la app lo dice y lleva al campo exacto, no
  contesta con error genérico.

### 2. ¿Está vivo o me está ignorando? (salud visible)
- Debe existir un indicador simple tipo semáforo: cerebro,
  accesibilidad y servicio en segundo plano.
- Verde = jalando, amarillo = degradado (ej. cayó a otro cerebro),
  rojo = muerto, con un toque para arreglarlo.
- Los errores técnicos siguen fuera del chat (van en Ajustes), pero
  el usuario SIEMPRE debe poder saber si Ultron está vivo.
- Si Android mata el servicio, al volver Ultron avisa que se había
  caído. Nada de desaparecer sin decir nada.

### 3. Sin internet no es ladrillo
- Sin red, Ultron sigue haciendo lo local: hora, fecha, abrir apps,
  linterna, volumen, alarmas.
- Si algo ocupa internet y no hay, lo dice en una frase corta y
  ofrece lo que sí puede hacer. Nunca quedarse callado.

### 4. Actualizaciones sin renombrar archivos
- La app avisa dentro de Ultron cuando hay versión nueva.
- El APK entregado se llama .apk, nunca .apk.text ni otro invento.
  Si el canal de entrega renombra, avisar en el resumen cómo
  renombrarlo, en una línea.

### 5. Batería y gama baja
- El servicio de accesibilidad no debe vigilar en bucle apretado:
  revisar solo cuando cambia la pantalla o con espera entre lecturas.
- Toda función nueva declara su costo: ¿gasta red, batería o RAM
  todo el tiempo? Si sí, debe poder apagarse en Ajustes.
- Probar pensando en un teléfono de gama baja, no en el de Sergio.

### 6. Privacidad que se entiende
- Lo que Ultron lee en pantalla (accesibilidad, capturas) se explica
  en lenguaje normal la primera vez que se usa.
- Nunca mandar capturas ni texto de pantalla a un modelo sin que el
  usuario lo haya pedido o activado.
- Keys: nunca en código, nunca completas en pantalla ni en logs.
  Máximo últimos 4 caracteres.

### 7. Nada de funciones a medias disfrazadas
- Si algo está apagado o incompleto (ej. COBRAR_PRO en false), no se
  anuncia como función. O jala, o no se promete.
- Cada versión nueva debe poder responder: ¿qué gana el usuario
  hoy que ayer no tenía? Si la respuesta es "nada visible", decirlo.

## Formato del reporte al entregar
Cerrar cada entrega con 3 líneas máximo, en este orden:
1. Qué gana el usuario en esta versión, en lenguaje normal.
2. Qué punto de esta lista sigue fallando, sin maquillarlo.
3. Qué probar primero al instalar.
