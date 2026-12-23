---
name: cerebros-locales
description: Los 2 cerebros locales de una COMPU con Ollama, platicar + código, en pareja pesada o ligera, sin keys. Usar solo si el usuario tiene compu y pide "bajar cerebros", "Ollama" o "los cerebros de mi compu". Para el "cerebro local" de ULTRON en el cel usa la skill cerebro-local-ultron.
---

# CEREBROS LOCALES ULTRON - LAS 2 SKILLS JUNTAS

Van en la compu, con Ollama. El ULTRON del cel trae su propio cerebro y no usa estos: para eso está `cerebro-local-ultron`.
Internet solo se ocupa para bajarlos; después jalan sin internet.

## Regla #1: TÚ ELIGES CUÁLES INSTALAR, NUNCA ASUMAS
- NUNCA instales todos a huevo.
- ANTES de preguntar, checa cuáles ya tiene (Paso 1). Luego pregunta según lo que salga.
- Cuando te diga cuáles, instala SOLO esos, con `&` para que se bajen a la vez.
- NUNCA mezcles parejas al usarlos: si usas pesado los 2 son pesados, si usas ligero los 2 son ligeros. Solo se puede mezclar si el usuario lo pidió así.

## Paso 1: checa cuáles ya tiene
```bash
ollama list
```
Compara la columna NAME con los 4 del catálogo:

- **Tiene uno o más:** enséñale SOLO esos, con su número y nombre, y pregunta: "Compa, ya tienes estos: … ¿Cuál quieres usar?" No le enseñes los que le faltan ni le ofrezcas bajar otros, a menos que él lo pida.
- **No tiene ninguno:** enséñale los 4 y pregunta: "Compa, ¿cuáles quieres instalar? ¿1 y 2, 3 y 4, o solo el de código?"
- **`ollama` no existe:** no tiene ninguno. Enséñale los 4 y dile que primero baje Ollama de ollama.com. No lo instales sin su permiso.
- **Sale error de conexión:** Ollama está apagado, eso no quiere decir que no tenga. Dile que lo abra y vuelve a checar.

## Catálogo: los 4 que hay
- [ ] 1. Platicar Pesado: `qwen3:32b` - 20GB - 32GB RAM
- [ ] 2. Código Pesado: `qwen3-coder:30b` - 19GB - 32GB RAM
- [ ] 3. Platicar Ligero: `qwen2.5:7b` - 4.7GB - 8GB RAM
- [ ] 4. Código Ligero: `qwen2.5-coder:7b` - 4.7GB - 8GB RAM

La RAM es para usar uno a la vez. Los pesados no caben en 16GB: el puro archivo ya pesa más, y la compu se traba. Con 16GB usa la pareja ligera.

## Parejas
| Pareja | Platicar | Código | Disco |
|---|---|---|---|
| PESADA (32GB RAM o más) | `qwen3:32b` | `qwen3-coder:30b` | ~40GB |
| LIGERA (8GB RAM o más) | `qwen2.5:7b` | `qwen2.5-coder:7b` | ~10GB |

## Antes de bajar
Revisa la RAM y el disco libre. Si lo que eligió no cabe, díselo y que él decida.

## Cómo bajar los que elija, a la vez
```bash
# "1 y 2" = Pareja Pesada
ollama pull qwen3:32b & ollama pull qwen3-coder:30b & wait

# "3 y 4" = Pareja Ligera
ollama pull qwen2.5:7b & ollama pull qwen2.5-coder:7b & wait

# "2 y 4" = Solo los 2 de código
ollama pull qwen3-coder:30b & ollama pull qwen2.5-coder:7b & wait

# "solo código pesado" = Solo el 2
ollama pull qwen3-coder:30b

# "5" = Los 4 juntos (~49GB)
ollama pull qwen3:32b & ollama pull qwen3-coder:30b & ollama pull qwen2.5:7b & ollama pull qwen2.5-coder:7b & wait
```
El `&` con `wait` es de Mac, Linux y Git Bash. En PowerShell, un `ollama pull` por ventana.

Al terminar corre `ollama list` y dile solo los que de verdad salgan ahí.

## Cómo usarlos
- Platicar: `ollama run qwen2.5:7b "tu pregunta"` (pesada: `qwen3:32b`)
- Código o skills: `ollama run qwen2.5-coder:7b "lo que quieres"` (pesada: `qwen3-coder:30b`)
- Con poca RAM, apaga uno antes de prender el otro: `ollama stop qwen2.5:7b`
