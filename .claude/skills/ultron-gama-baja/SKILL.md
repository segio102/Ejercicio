---
name: ultron-gama-baja
description: ULTRON en celes de gama baja sin que se trabe ni se cierre. Mira la RAM y baja el Qwen que ese cel aguanta. Usar cuando Sergio diga "modo gama baja", "ULTRON para gama baja", "cerebro ligero", o cuando algo del cerebro local deba correr en un cel de 2, 3, 4 o 6 GB.
---

# ULTRON GAMA BAJA

Primero la RAM, luego la descarga. El 7B nunca se baja a huevo.

## Qué cerebro va en cada cel
| RAM | Recomendado | ¿Y el 7B? |
|---|---|---|
| 2 y 3 GB | Qwen 1.5B | No: se traba |
| 4 GB | Qwen 3B | No: se cierra solo |
| 6 GB | Qwen 3B | Si lo escoge, con aviso de que va justo |
| 8 GB o más | Qwen 7B | Sí. Es el del G34 de Sergio |

Android siempre dice menos RAM que la caja (uno de 8 dice 7.5): `Cerebro7B.gb()` lo redondea.

## Los modelos
Todos `Qwen2.5-Coder-XB-Instruct`, Q4_K_M, del Hugging Face oficial `Qwen/Qwen2.5-Coder-XB-Instruct-GGUF`. No agregues otros sin preguntarle a Sergio.

| | 1.5B | 3B | 7B |
|---|---|---|---|
| Pesa | 1,117,320,768 (1.1 GB) | 2,104,932,800 (2.1 GB) | 4,683,073,536 (4.7 GB) |
| Hilos | 2 | 2 | 4 |
| Contexto | 2048 | 2048 | 4096 |
| Temperatura | 0.2 | 0.2 | 0.2 |
| RAM máxima | 1.5 GB | 2.5 GB | 6 GB |
| Para qué | Preguntas simples, notas, código muy chiquito | Platicar, ideas, código chiquito | Código chiquito e ideas, mejor hechas |

- El tope del 1.5B y del 3B cuenta solo lo que gasta el cerebro. El del 7B cuenta a ULTRON entero.
- La licencia del 3B es de investigación (no comercial). La del 1.5B y la del 7B es Apache 2.0.

## Lo que se ve
El botón "Descargar ULTRON CODE" abre dos: "CEREBRO LIGERO (Para gama baja)" y "CEREBRO COMPLETO (Para gama media / alta)". Abajo: "Tu cel tiene X GB de RAM, te recomiendo el cerebro ligero / completo, compa".

## Lo que dice
- Gama baja: "Compa, vi que tu cel tiene 3GB, te puse el cerebro ligero para que no se trabe. Jala sin internet igual."
- Insiste con el 7B en 4 GB o menos: "Compa, tu cel no aguanta el 7B, se te va a trabar. Mejor baja el ligero." Y no lo baja.
- Pide algo pesado: "Compa, eso mejor lo hacemos con el cerebro online, tu 1.5B no aguanta eso."

## Con la voz
"modo gama baja", "baja el cerebro ligero", "baja el cerebro completo", "usa el cerebro ligero", "usa el cerebro completo", "quita el modo gama baja".

## Dónde está
Los mismos archivos de cerebro-local-ultron, en `ultron-voz/app/src/main/java/mx/ultron/voz/`:

| Archivo | Qué hace |
|---|---|
| `Cerebro7B.kt` | La tabla `Qwen`, la RAM, qué le toca a cada cel y qué es muy pesado |
| `Descarga7B.kt` | Revisa la RAM antes de bajar. Cada modelo guarda aparte lo que lleva bajado |
| `Panel7B.kt`, `PantallaCerebro.kt` | Los 2 botones |
| `ChatLocal.kt` | Los comandos de voz |
| `Calor.kt` | Igual para todos: a 42° avisa, a 46° deja de pensar |

- `nativo/compila.sh` hace dos motores. El `_basico` es para procesadores sin dotprod ni fp16, que son casi todos los de gama baja: con el otro, ULTRON se cerraría.
- El cerebro chico de voz y el Qwen nunca se prenden juntos. Dos Qwen tampoco.
- Ningún cerebro corre en celes de 32 bits. ULTRON ahí sí jala con comandos.
