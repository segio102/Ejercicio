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

## Nemotron como cerebro (7.8)
En Ajustes > KEYS se escoge **Automático / Gemini / Nemotron** (`Cerebro.elegido`), o por voz: "usa Nemotron", "modo automático". Con Nemotron contesta `nvidia/nemotron-3-ultra-550b-a55b` (`Nemotron.kt`), plática y código. Si falla, sale el error con su número y **no** se pasa a otro cerebro. Buscar en internet y las fotos siguen igual. La key de NVIDIA sola no da PRO.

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
Manda la skill `ultron-v11`: NVIDIA solo hace código, su campo es igual a los de las otras keys, y los modelos de arriba ya no se usan.
