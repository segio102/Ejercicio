---
name: ultron-gama-baja
description: ULTRON en celes de gama baja sin que se trabe ni se cierre. Mira la RAM y baja el Qwen que ese cel aguanta. Usar cuando Sergio diga "modo gama baja", "ULTRON para gama baja", "cerebro ligero", o cuando algo del cerebro local deba correr en un cel de 2, 3, 4 o 6 GB.
---

> Desde la 6.9.3 ULTRON CODE está apagado en la app (skill `ultron-v9`). Solo se vuelve a prender si el usuario lo pide.

# ULTRON GAMA BAJA

Primero la RAM, luego la descarga. El 7B nunca se baja a huevo.

## Qué cerebro va en cada cel
| RAM | Recomendado | ¿Y el mediano 4B? | ¿Y el completo 7B? |
|---|---|---|---|
| 2 y 3 GB | Ligero 1.5B | No: se traba | No |
| 4 GB | Ligero 1.5B | Si lo escoge, con aviso de que va justo | No: se cierra solo |
| 6 GB | Mediano 4B | Sí | Si lo escoge, con aviso de que va justo |
| 8 GB o más | Mediano 4B. Es el del G34 de Sergio | Sí | Sí |

Android siempre dice menos RAM que la caja (uno de 8 dice 7.5): `Cerebro7B.gb()` lo redondea.

## Los modelos
Todos Q4_K_M, de Hugging Face. De dónde sale cada uno: skill cerebro-local-ultron. No agregues otros sin preguntarle a Sergio.

| | Ligero 1.5B | Mediano 4B | Completo 7B |
|---|---|---|---|
| Pesa | 1,117,320,768 (1.1 GB) | 2,497,281,120 (2.5 GB) | 4,683,073,536 (4.7 GB) |
| Hilos | 2 | 4 | 4 |
| Contexto | 2048 | 4096 | 4096 |
| Temperatura | 0.2 | 0.2 | 0.2 |
| RAM máxima | 1.5 GB | 4.5 GB | 6 GB |
| Para qué | Preguntas simples, notas, código muy chiquito | Código chiquito, ideas y arreglar archivos | Lo mismo, en celes con más RAM |

- El tope del ligero cuenta solo lo que gasta el cerebro. El del mediano y el del completo cuentan a ULTRON entero.
- Los tres son Apache 2.0.
- El 3B se quitó de la lista. Si alguien ya lo tenía, sigue jalando como "ligero".

## Lo que se ve
El botón "Descargar ULTRON CODE" abre los tres: LIGERO, MEDIANO y COMPLETO, con lo que pesa cada uno. El que le conviene a ese cel va en rojo fuerte. Abajo: "Tu celular tiene X GB de RAM. Cerebro recomendado: mediano". Ya con uno puesto, se cambia con el botón ⚙️ de ULTRON CODE.

## Lo que dice
Con la Creatividad al máximo lo dice relajado, con "compa" (`Tono.kt`). Si no, así:
- Gama baja: "Tu celular tiene 3 GB de RAM. Se activó el cerebro ligero para mantener el rendimiento. Funciona sin internet."
- Insiste con el 7B en 4 GB o menos (o con el 4B en 3 GB o menos): "La RAM de este celular no es suficiente para el 7B. Descarga el ligero." Y no lo baja.
- Pide algo pesado: "Esa tarea supera la capacidad del cerebro 1.5B. Usa ULTRON con internet."

## Con la voz
"modo gama baja", "baja el cerebro ligero", "baja el cerebro mediano", "baja el cerebro completo", "usa el cerebro ligero", "usa el cerebro mediano", "usa el cerebro completo", "quita el modo gama baja".

## Dónde está
Los mismos archivos de cerebro-local-ultron, en `ultron-voz/app/src/main/java/mx/ultron/voz/`:

| Archivo | Qué hace |
|---|---|
| `Cerebro7B.kt` | La tabla `Qwen`, la RAM, qué le toca a cada cel y qué es muy pesado |
| `Descarga7B.kt` | Revisa la RAM antes de bajar. Cada modelo guarda aparte lo que lleva bajado |
| `ElegirCerebro.kt`, `Panel7B.kt`, `PantallaCerebro.kt` | Los 3 botones |
| `ChatLocal.kt` | Los comandos de voz |
| `Calor.kt` | Igual para todos: a 42° avisa, a 46° deja de pensar |

- `nativo/compila.sh` hace dos motores. El `_basico` es para procesadores sin dotprod ni fp16, que son casi todos los de gama baja: con el otro, ULTRON se cerraría.
- El cerebro chico de voz y el Qwen nunca se prenden juntos. Dos Qwen tampoco.
- Ningún cerebro corre en celes de 32 bits. ULTRON ahí sí jala con comandos.
