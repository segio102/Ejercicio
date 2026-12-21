---
name: ultron-segundo-plano
description: ULTRON hace tareas en segundo plano sin usar la pantalla
---

# ULTRON en segundo plano

## Regla principal
ULTRON NO debe abrir apps ni tocar la pantalla para hacer tareas.
Todo lo hace por servicio en segundo plano, API o intent.
Nada de Accessibility, nada de tocar botones en otras apps.

## Lo que debe hacer en segundo plano
1. Servicio en primer plano con notificación chiquita que diga "ULTRON activo".
   Que no se cierre cuando se apague la pantalla o se cierre la app.
2. Escuchar "Ultron" aunque la app esté en segundo plano.
3. Cuando le pido algo, lo hace y solo me avisa con voz o notificación.
   NO abre la app si no le digo "abre ULTRON".
4. Tareas permitidas en segundo plano:
   - Alarma, timer, recordatorio
   - Mandar WhatsApp con intent, sin que yo escriba
   - Prender/apagar linterna, WiFi, Bluetooth
   - Poner música
   - Buscar en internet y leerme el resultado
   - Recordatorios programados con WorkManager aunque reinicie el cel
5. Si una tarea SÍ ocupa abrir otra app, que me avise antes:
   "Esto ocupa abrir WhatsApp, ¿lo abro?"
   Y solo la abre si digo que sí.

## Permisos
Pedir y explicar para qué es cada uno:
- Micrófono en segundo plano
- Notificaciones
- Alarmas exactas
- Batería sin restricciones
- Inicio al prender el celular

## Prohibido
- No usar Accessibility para controlar otras apps.
- No leer pantalla de otras apps.
- No hacer cosas sin avisarme con voz o notificación.
- No dejar el micrófono grabando todo el tiempo sin el servicio activo.

## Excepción (skill ultron-fix-completo)
- Accesibilidad SOLO para darle enviar a WhatsApp cuando digo "mándale" (switch Auto-enviar WhatsApp).

## Cómo quedó (límites de Android)
- WiFi y Bluetooth: Android 10+/13+ no deja a las apps cambiarlos; pregunta y abre el panel.
- WhatsApp: en segundo plano solo contestando desde la notificación de esa persona;
  a un chat nuevo pregunta si abre WhatsApp con el mensaje listo.
- Recordatorios: AlarmManager exacto + reprogramar al prender (no WorkManager: no es puntual).
- Al prender el cel, Android 14+ no deja prender el micrófono solo: notificación para tocar.

## Entrega
Solo los archivos que cambian, con su carpeta.
Dime qué permisos nuevos agregaste y dónde se prende el modo segundo plano.
