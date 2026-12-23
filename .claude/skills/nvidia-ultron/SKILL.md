---
name: nvidia-ultron
description: ULTRON usa NVIDIA NIM gratis con solo una key. Usar cuando el usuario diga "nvidia", "key de nvidia", "nvapi", "usar nvidia", "no quiero descargar nada", "pon mi key de nvidia".
---

# NVIDIA ULTRON - SOLO KEY, SIN DESCARGAR NADA

## Idea principal
El usuario NO tiene que descargar modelos, ni instalar nada pesado, ni tener una computadora con tarjeta NVIDIA.
Solo pega su key de NVIDIA y ULTRON ya usa la inteligencia de NVIDIA desde internet.

## Cómo saca la key el usuario
Si no tiene key, ULTRON le explica en 3 pasos:
1. Entra a build.nvidia.com
2. Crea cuenta gratis, verifica con SMS
3. Dale a Generate API Key y copia la que empieza con nvapi-

## Pantalla en ULTRON
En Ajustes > Keys, agregar campo nuevo:
- NVIDIA Key: [____________] [Guardar]
- Botón: "Probar mi key"
- Si la key es correcta: mostrar "✅ NVIDIA conectada"
- Si es incorrecta: mostrar "❌ Key incorrecta, revisa que empiece con nvapi-"

Guardar la key en local, encriptada, nunca mostrarla completa. Solo mostrar nvapi-****1234

## Cómo funciona por dentro
- Base URL: https://integrate.api.nvidia.com/v1
- Endpoint: /chat/completions
- Header: Authorization: Bearer {NVIDIA_KEY}
- Es compatible con OpenAI, usar el mismo formato de chat.

Modelos por defecto, en este orden:
1. nvidia/nemotron-3.5-lightning-30b-a3b - Rápido para voz y respuestas del día a día
2. deepseek-ai/deepseek-v4.1-flash - Para código
3. moonshotai/kimi-k3.1-pro - Para textos largos
Si un modelo falla o da 429, cambiar automáticamente

## Cómo está hecho
- `Nvidia.kt`. El campo se arma en Ajustes > Keys con código, sin recursos nuevos. La key va cifrada en `Llaves` ("nvidia").
- Plática: Nemotron 3.5 Lightning. Código y textos largos: Kimi K3.1 Pro. DeepSeek V4.1 Flash se quitó: NVIDIA lo retiró (ya no sale en `/v1/models`, diciembre 2026).
- Si un modelo falla o da 429 pasa al otro, y luego a Groq, Gemini, Tavily y ULTRON CODE.
- Con la key puesta, NVIDIA contesta primero y recibe lo que se pregunta. "Usa Groq" o "usa cerebro local" la apaga.
- Si se pega la key en el chat, se guarda y no se manda a ningún servicio.
