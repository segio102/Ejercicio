---
name: nemotron-nvidia
description: Usar cuando Ultron use el cerebro Nemotron con la API key de NVIDIA, cuando dé error 404, 401 o 429, o cuando haya que cambiar, agregar o probar un modelo de NVIDIA.
---

# Cerebro Nemotron (NVIDIA) para Ultron

## Regla principal
La API key de NVIDIA NO define el modelo. El modelo lo define el campo `model` que se manda en cada petición. Nunca asumir que un model ID sigue existiendo: NVIDIA retira modelos y eso causa error 404.

## Endpoint
POST https://integrate.api.nvidia.com/v1/chat/completions
Headers:
- Authorization: Bearer <NVIDIA_API_KEY>
- Content-Type: application/json

Es compatible con el formato de OpenAI: messages con roles system, user, assistant.

## Modelos vigentes (verificados diciembre 2026)
- Texto rápido, default para voz y chat: nvidia/nemotron-3.5-lightning-30b-a3b
- Texto más capaz, razonamiento y tareas largas: nvidia/nemotron-3-ultra-550b-a55b
- Visión, cuando Ultron manda imagen o captura de pantalla: nvidia/nemotron-3.5-super-vl-120b-a12b

No usar modelos viejos tipo llama-3.1-nemotron-70b-instruct sin verificar primero que sigan vivos en build.nvidia.com.

Lista viva, sin key: `curl https://integrate.api.nvidia.com/v1/models`. Ojo: que un modelo salga en la lista no asegura que la cuenta lo pueda usar. El 26 dic 2026 los 3 salían en la lista, y aun así Ultra le daba 404 a la cuenta de Sergio.

## Implementación obligatoria en Ultron
1. En Ajustes, campo de texto editable "Modelo NVIDIA" con el valor default de arriba. Guardarlo en preferencias.
2. Campo editable también para el modelo de visión.
3. Nunca dejar el model ID fijo solo en código: si NVIDIA lo retira, el usuario debe poder cambiarlo sin recompilar el APK.
4. Si la petición incluye imagen, usar el modelo de visión. Si es solo texto, usar el modelo de texto.
5. Nunca imprimir, guardar en logs ni mostrar la API key completa. Máximo últimos 4 caracteres.

## Manejo de errores
- 404: el model ID no existe o fue retirado. Ultron debe decir en pantalla qué model ID intentó usar y sugerir revisarlo en Ajustes. No reintentar en bucle.
- 401: la key está mal, vencida o incompleta. Avisar que revise la key.
- 429: límite de peticiones. Esperar y reintentar máximo 2 veces con espera creciente.
- Timeout o sin internet: avisar y ofrecer cambiar a Gemini, no quedarse callado.

### Dónde se ve cada cosa
Sergio pidió antes que en el chat no salgan modelos, códigos ni botones de "Cambiar a Gemini". Por eso:
- En el chat, si un modelo falla, contesta otro en silencio (Gemini incluido). Si fallan todos: "No pude conectarme, inténtalo en un momento."
- El model ID y el número del error se ven en Ajustes > KEYS.

## Antes de entregar un APK
1. Probar una petición real de texto con la key del usuario si está disponible.
2. Probar que el error se vea en pantalla con el model ID usado.
3. Confirmar en el resumen de entrega qué model ID quedó como default.
4. Si un modelo dejó de funcionar, actualizar esta skill con el reemplazo y la fecha.
