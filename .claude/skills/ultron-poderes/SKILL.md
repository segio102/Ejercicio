---
name: ultron-poderes
description: Usar al implementar o tocar en Ultron: sacar texto de pantalla o fotos, traducir lo que se ve, comandos personalizados de Sergio, aviso de mensajes de estafa, y diario por voz. Define cómo debe comportarse cada función y qué no debe hacer nunca.
---

# Ultron: cinco poderes

Reglas que aplican a los cinco:
- Todo se activa por orden clara de Sergio en ese momento. Nada corre
  solo en segundo plano salvo el aviso de estafa, que solo avisa.
- Si algo falla, Ultron dice qué falló en una frase. Nunca silencio.
- Lo que salga del teléfono a un servidor (NVIDIA, Gemini) se le
  dice a Sergio la primera vez que se usa la función.
- Cada función se entrega con su prueba: un comando de ejemplo que
  Sergio pueda decir y el resultado esperado.

## 2. Sacar texto de lo que sea
Comandos: "cópiame ese texto", "cópiame ese número", "qué dice ahí",
"léeme lo que se ve".
- Primero intentar con el texto que ya da accesibilidad, es gratis
  y rápido. Solo si no hay texto (foto, letrero, captura) usar OCR
  o visión con la captura.
- "Cópiame" deja el texto en el portapapeles y confirma en voz:
  "Copiado, son 10 dígitos" o las primeras palabras. Nunca leer un
  número completo en voz alta si parece contraseña, código o tarjeta.
- Si hay varios textos posibles, preguntar cuál: "Veo un número y
  una dirección, ¿cuál te copio?".
- Códigos de verificación: copiarlos sí, leerlos en voz alta no,
  y nunca mandarlos a un servidor si se pueden sacar local.

## 3. Traductor de pantalla
Comandos: "tradúceme esto", "qué dice en español", "traduce la pantalla".
- Traducir solo lo visible, en voz, en orden de lectura. No abrir
  otra app ni salir de donde está Sergio.
- Frases cortas primero: si la pantalla trae mucho texto, traducir
  títulos y botones, y preguntar "¿te leo todo?".
- Recordar el idioma destino que Sergio pida; por defecto español.
  "Tradúceme al inglés" cambia solo esa vez, salvo que diga
  "de ahora en adelante".
- Nombres propios, precios y números se dicen tal cual, sin traducir.

## 4. Comandos que Sergio inventa
Comandos: "crea un comando", "cuando diga X, haz Y", "borra el
comando X", "qué comandos tengo".
- Flujo de creación por voz, paso a paso: Ultron pregunta la frase,
  luego la acción, repite las dos y espera el "sí" de Sergio.
- Acciones permitidas: abrir una app, abrir app con búsqueda lista,
  temporizador, alarma, leer notificaciones, decir una frase,
  encender linterna, volumen. Nada de enviar mensajes, publicar,
  comprar o borrar sin confirmación en el momento, aunque el
  comando lo pida.
- Guardar los comandos en el teléfono, editables y borrables desde
  una lista visible en la app, no solo por voz.
- Si una frase nueva se parece a un comando que ya existe o a uno
  de fábrica, avisar antes de guardarla: "Esa frase ya hace otra cosa".
- Un comando personalizado nunca puede apagar permisos, el aviso de
  estafa ni las confirmaciones de seguridad.

## 6. Detector de estafa
Sin comando: revisa las notificaciones que ya lee Ultron y avisa.
- Señales: urgencia ("tu cuenta será bloqueada"), enlaces raros o
  acortados, pedir códigos, contraseñas o datos de tarjeta, premios
  que no pidió, remitente que se hace pasar por banco, paquetería
  o gobierno, errores de ortografía en mensajes supuestamente
  oficiales.
- Al detectar: aviso corto en voz y en pantalla, "Ojo, ese mensaje
  huele a estafa: te pide un código y el enlace no es del banco".
  Decir la señal concreta, no solo "es peligroso".
- Nunca picar el enlace, nunca contestar, nunca borrar el mensaje
  por su cuenta. Sergio decide.
- No alarmar de más: mensajes de contactos conocidos sin enlaces ni
  peticiones raras no se marcan. Si duda, decir "no estoy seguro"
  en vez de afirmar.
- El análisis se hace en el teléfono con reglas simples siempre que
  se pueda. Mandar el mensaje completo a un servidor solo si Sergio
  pregunta "¿esto es estafa?" de forma explícita.
- Se puede apagar en Ajustes, pero al apagarlo Ultron avisa una vez
  qué deja de cuidar.

## 8. Diario por voz
Comandos: "anota que...", "guarda esto", "qué anoté hoy",
"qué anoté el martes", "borra la última nota".
- Guardar cada nota con fecha y hora, en el teléfono. Nada sube a
  un servidor sin que Sergio lo pida.
- Al anotar, confirmar con las primeras palabras: "Anotado: hoy
  entrené pierna...". Si no entendió bien, repetir y preguntar
  antes de guardar.
- Al consultar, leer las notas de ese día en orden, cortas. Si son
  muchas, decir cuántas y preguntar si lee todas.
- Borrar pide confirmación y dice qué va a borrar. Una nota borrada
  no se puede recuperar, decirlo.
- Las notas se pueden ver y editar en una pantalla de la app, y
  exportar a un archivo de texto cuando Sergio quiera.
- El diario no se mezcla con la memoria de conversación: lo que
  Sergio anota es suyo, no se usa para responder otras cosas salvo
  que él pregunte por sus notas.

## Orden sugerido de implementación
1. Diario por voz (no ocupa permisos nuevos).
2. Sacar texto con accesibilidad, luego OCR.
3. Traductor de pantalla (reusa lo anterior).
4. Comandos personalizados.
5. Detector de estafa (reusa el historial de notificaciones).
Entregar de una en una, compilando y probando cada una, no las
cinco de golpe.
