---
name: ultron-subagentes
description: Trabajar siempre con subagentes en las tareas de Sergio. Usar en TODAS las tareas de ULTRON y de este repo, sin que lo pida cada vez - cambios a la app, versiones nuevas, arreglos, pantallas, skills, gráficos o servidores.
---

# ULTRON - SUBAGENTES EN TODO

En cada tarea se crean subagentes, sin que Sergio lo pida.

## Los 4
1. **Explorador:** revisa el proyecto y dice qué archivos hay que tocar. No programa.
2. **Programador:** hace el cambio que le toca, solo en sus archivos.
3. **Probador:** compila, corre pruebas y busca errores. No arregla, solo reporta.
4. **Revisor:** checa que no se rompió lo que ya funcionaba, que no haya keys y que GRATIS/PRO siga bien. No edita.

| Tarea | Qué se usa |
|---|---|
| Grande | Los 4: explorador antes de programar; probador y revisor al final, al mismo tiempo |
| Chiquita, de 1 archivo | Explorador y probador |
| Una pregunta sin cambios | Ninguno |

Nunca entregar un cambio que nadie más revisó.

## Reglas
- Si la tarea se puede partir, varios subagentes a la vez, uno por parte. Ej. uno para los cerebros normales y otro para los de código.
- **Ningún subagente toca el archivo de otro al mismo tiempo.** A cada programador se le da su lista de archivos.
- El agente principal junta todo, resuelve choques, hace el commit y entrega.
- Si un subagente falla, se crea otra vez con la tarea más chica. No quedarse trabado.
- Un solo reporte corto para Sergio, como "we". Lo que dijo cada subagente no se le pega.

## Qué se le dice a cada subagente
Empieza sin saber nada, así que su encargo lleva:
- Qué pidió Sergio, con sus palabras cuando importan.
- Sus archivos y qué no puede tocar.
- Cómo compilar y probar, y cuánto tardan.
- Que no haga commit ni push, y que no lance más subagentes.
- Cómo reportar: qué pasó, qué falló y qué no pudo probar.
- **Seguridad:** no imprimir keys ni el código de PRO; solo contar en cuántos archivos salen. Debe dar 0.

## Cuidado con la máquina
Solo uno compila o usa el Android de prueba a la vez. Las pruebas que cargan un cerebro de verdad van solas.
