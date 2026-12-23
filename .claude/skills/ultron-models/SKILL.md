---
name: ultron-models
description: Acceso a modelos de ULTRON. Usar cuando el usuario pida descargar, cambiar o usar el cerebro local, el modelo normal o el de código, o la voz de Fish Audio. Incluye descarga del cerebro local sin internet, selección de modelos y acceso a Fish Audio para voz de Gojo.
---

# ULTRON - ACCESO A MODELOS

## 1. Cerebro local (sin internet)
**Reglas**
- Siempre verificar que haya WiFi antes de descargar. Sin WiFi no se descarga; con datos móviles tampoco.
- El cerebro NO se descarga picándole al título "CEREBRO". Se descarga solo cuando hay WiFi.
- No cerrar la app mientras descarga. Mantener la pantalla prendida y el cargador conectado.

**Pasos**
1. Conectar el celular al WiFi.
2. En ULTRON, tocar el botón CEREBRO.
3. Si dice "Buscando WiFi", pulsar "Reconexión de WiFi y datos".
4. Esperar a que cambie de "No descargado" a "Descargando... %".
5. Al terminar, pulsar "Cargar".

**Cuándo contesta:** sin internet, sin keys, o si todas las keys fallaron. Con internet contestan las keys (skill `ultron-v11`). No se pregunta quién contesta.

## 2. Modelos
| Modelo | Archivo | Para qué |
|---|---|---|
| **NORMAL**, el único que trae la app | `Qwen2.5-7B-Instruct-Q4_K_M.gguf`, 4.68 GB | Platicar, preguntas, explicar, ideas. Sin internet también hace el código |

- El usuario escogió "solo el Normal". El de código (`Qwen2.5-Coder-7B`) no va en la app: no agregarlo sin que lo pida.
- "El normal, no el de código" = NORMAL. Nunca confundirlos.
- El celular del usuario aguanta 7B o menos.

## 3. Voz: Fish Audio, Gojo
- NUNCA pedir que el usuario pegue su key en el chat. Va en Ajustes > Keys > Fish Audio.
- Sacar la key: [fish.audio/app/api-keys](https://fish.audio/app/api-keys) > "Create API Key". Se muestra una sola vez.
- Cambiar de voz: buscar "Gojo" en [fish.audio](https://fish.audio), abrirla y copiar el link `fish.audio/m/<id>`. Se pega completo, o solo el id, en Ajustes > "Código de voz Fish". La de Gojo ya viene puesta.
- Sin key: usar la voz del celular, no bloquear.
- En una compu la key va en la variable de entorno, nunca en el código:

```bash
export FISH_API_KEY=tu_key_aqui
```

## Cómo está hecho
En `ultron-voz/app/src/main/java/mx/ultron/voz/`:

| Archivo | Qué hace |
|---|---|
| `CerebroLocal.kt` | El Normal: cargar, contestar, soltar la memoria a los 5 minutos, y los comandos de voz. Link, tamaño y huella del modelo |
| `BajaCerebro.kt` | La descarga: solo WiFi, sigue donde iba, revisa la huella SHA-256 |
| `CerebroActivity.kt` | La pantalla CEREBRO |
| `Llama.kt` + `ultron-voz/nativo/` | llama.cpp. Los motores ya hechos están en `app/src/main/jniLibs/`; se rehacen con `nativo/compila.sh` |
| `Cerebro.local()` | Cuándo le toca. Lo que hay que buscar en internet no se lo pide: queda en pausa |

- Si el Normal no sabe, dice `NO_SE` y la pregunta queda en pausa, sin mostrarlo.
- Con la batería a 46° deja de pensar.
