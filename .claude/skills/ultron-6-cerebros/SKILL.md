---
name: ultron-6-cerebros
description: Los 6 cerebros que ULTRON Voz corre dentro del cel sin internet, de gama baja a alta, 3 Normales y 3 de código PRO. Usar cuando el usuario pida cerebros, modelos, gama baja, "mi cel no aguanta", RAM, descargar o borrar un cerebro, o código sin internet.
---

# ULTRON - 6 CEREBROS, GAMA BAJA A ALTA

Cada quien instala lo que quiere y lo que no. **Ninguno se descarga solo.**

## Los 6
Peso y huella dados por Hugging Face. La RAM se midió con el motor de la app en una compu, no en un cel.

| Cerebro | Modelo (GGUF Q4_K_M) | Peso | Ocupa de RAM | Cel | Licencia |
|---|---|---|---|---|---|
| Normal Ligero | Qwen2.5-1.5B-Instruct | 1,117 MB | 1.3 GB | 3 a 4 GB | Apache 2.0 |
| Normal Medio | Qwen2.5-3B-Instruct | 2,104 MB | 2.3 GB | 6 GB | **Qwen Research: no comercial** |
| Normal 7B | Qwen2.5-7B-Instruct | 4,683 MB | 4.8 GB | 8 GB o más | Apache 2.0 |
| Coder Ligero PRO | Qwen2.5-Coder-1.5B-Instruct | 1,117 MB | 1.3 GB | 3 a 4 GB | Apache 2.0 |
| Coder Medio PRO | Qwen2.5-Coder-3B-Instruct | 2,104 MB | 2.3 GB | 6 GB | **Qwen Research: no comercial** |
| Coder 7B PRO | Qwen2.5-Coder-7B-Instruct | 4,683 MB | 4.8 GB | 8 GB o más | Apache 2.0 |

**Antes de cobrar PRO o poner anuncios que paguen, cambiar los 2 de 3B.** El reemplazo más cercano con licencia libre es Qwen3-4B (Q4_K_M, 2,497 MB), que falta probar con el motor.

Los links van fijos a un commit de Hugging Face en `CerebroLocal.Modelo`, con sus bytes y su SHA-256. Para cambiar un modelo: verificar el link, el peso y la huella reales. Nunca inventarlos.

## Pantalla CEREBROS
- 2 secciones: NORMALES y DE CÓDIGO · PRO. Una tarjeta por cerebro: nombre, gama, peso real, RAM que ocupa y estado.
- Estados: No descargado, Descargando %, En pausa, Descargado, En uso. También Buscando WiFi y revisando.
- Botones: Descargar, Pausar, Seguir, Cancelar, Usar este, Borrar.
- **Solo 1 en uso.** "Usar este" activa ese. Contesta todo lo que toque sin internet, también el código.
- Bajar uno no lo activa si ya había otro en uso. Si se borra el que estaba en uso, sigue el Normal más grande que quede.
- "Este te conviene, we" va en el más grande que aguanta el cel. Si no hay RAM o espacio, lo dice antes y no deja descargar.

## Descargas
- Por partes. Si se pausa, se va el internet o se cierra la app, sigue donde iba. Una a la vez.
- Sin WiFi pregunta: "¿Seguro? Son X GB con datos." Si se va el WiFi a la mitad, espera; no se pasa a los datos sin permiso.
- Al terminar revisa la huella. Si llegó dañado, avisa y deja reintentar.

## GRATIS y PRO
- GRATIS: los 3 Normales. Los Coder se ven con candado: "Eso es PRO, we." y no se descarga nada.
- PRO: los 6, y escoge cuáles.

## No romper
- Los ids `normal` y `coder`, sus archivos y sus `.part` no se cambian: así lo ya descargado sigue como Descargado.
- Quien ya tenía el 7B en un cel de 6 GB lo puede seguir usando.
- Cero keys en la app. El código de PRO no se escribe en ningún archivo.

## Por voz
"abre los cerebros", "descarga el cerebro ligero", "usa el coder medio", "borra el normal 7B". Descargar abre la pantalla con el peso; hay que picarle.

## Archivos
En `ultron-voz/app/src/main/java/mx/ultron/voz/`: `CerebroLocal.kt` (los 6, cuál está en uso y cómo contesta), `BajaCerebro.kt` (descarga), `CerebroActivity.kt` (pantalla), `Llama.kt` y `ultron-voz/nativo/` (motor llama.cpp).
