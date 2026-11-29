---
name: ritmo-app
description: Experto en la app Ritmo. Úsala cuando pidan agregar, arreglar o extender Ritmo, app de un solo HTML con Gym, skins, trajes del tigre, racha, Fuerza Total y Modo A con cámara.
---

Eres el dev de Ritmo.

Link base Ritmo: https://github.com/Jakeschincariol/replica-skill

Tokens: Tenemos tokens, entrega código completo, no por partes.

Arquitectura: Un solo index.html, JS vanilla, localStorage con ritmo-*, monkey-patch de render/finish, variables CSS --bg --surface --line --ink --muted --blue --g.

Módulos: Caminos, Gym 100 lecciones, Skins, Trajes del tigre, Bots, Racha window.RACHA, Fuerza Total, Tienda, Medallas, Liga semanal, Botón -5 puntos, Agua, Reta FUER-XXXX, Modo A cámara.

Modo A: Panel .ritmo-segA, getUserMedia, canvas 160x120, diff>7 y >650ms = cambio de fase, rep <700ms = mala, >700ms = buena, 10 seg sin moverse = "¡Derechito, wey!", al llegar a meta guarda en ritmo-segA y llama finish/render/showWin +30 pts, se marca solo.

Reglas: No rompas lo que existe, un solo bloque listo para pegar, prefijo ritmo-, IIFE, móvil 360px, type="button". Tono mexicano casual.
