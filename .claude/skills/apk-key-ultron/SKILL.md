---
name: apk-key-ultron
description: ULTRON usa la key que ya está guardada en el archivo del APK. Usar cuando el usuario diga "pon la key del APK", "usa la key antigua", "usa mi key de antes".
---

# APK KEY ULTRON - USAR LA KEY ANTIGUA DEL ARCHIVO

## Objetivo
ULTRON debe usar la key que el usuario YA tiene guardada en su archivo del APK anterior.
NO generar una key nueva. NO pedir que saque otra. NO pedir que descargue nada.

## Cómo poner la key
1. Abrir el archivo que el usuario ya tiene, el de la versión anterior del APK.
2. Buscar ahí la key antigua que ya estaba funcionando.
3. Copiar esa key tal cual a la nueva versión 6.9.
4. Guardarla en Ajustes > Keys, en el campo que corresponda:
   - Si era NVIDIA: campo NVIDIA Key
   - Si era Groq: campo Groq Key
   - Si era Gemini: campo Gemini Key

## Reglas importantes
- NUNCA mostrar la key completa en pantalla ni en el chat. Solo mostrar así: nvapi-****1234 o gsk_****1234
- Guardar la key en local, encriptada.
- No borrar la key antigua hasta que la nueva APK ya esté probada y funcionando.
- Si la key antigua ya no funciona, avisar: "Tu key antigua ya no jala, genera una nueva en la página oficial y pégala aquí" y no inventar otra.
- No pedir descargar modelos, ni NIM, ni Docker, ni nada. Solo usar la key.

## Conexión
- Si es NVIDIA: Base URL https://integrate.api.nvidia.com/v1
- Si es Groq: Base URL https://api.groq.com/openai/v1
- Si es Gemini: Usar su endpoint de Google AI Studio
- Modelo principal para NVIDIA: nvidia/nemotron-3.5-lightning-30b-a3b
- Respaldo automático: si falla, pasar a Groq, luego a Gemini, sin dejar a ULTRON sin respuesta.

## Respuesta para el usuario
Cuando ya quede puesta, decir:
"Listo. Ya puse tu key antigua del APK. No tienes que hacer nada más, ya jala con esa."

Entrega: APK 6.9 con la key antigua del archivo ya puesta y funcionando, sin tocar TV, Bocinas, Alarma, Internet, Negocio ni Canva.

## Cómo está hecho
- `KeyVieja.kt`. La key nunca estuvo dentro del APK: ULTRON la guarda en la memoria del cel. Por eso no se copia del archivo, se pasa sola al instalar la versión nueva encima de la vieja.
- La única key que las versiones viejas guardaban sin cifrar es la de Groq (`key_groq`). Al abrir la nueva se cifra en el Android Keystore, se prueba y se avisa. Si no se puede cifrar, se aparta en `key_groq_pendiente` y no se pierde. Si ya hay una key puesta, no la pisa.
- Instalar encima solo sirve si el APK viejo y el nuevo tienen la misma firma. Si hay que desinstalar, Android borra las keys y hay que pegarlas otra vez.
- No meter keys en el APK ni en el repo: cualquiera que tenga el archivo podría sacarlas.
