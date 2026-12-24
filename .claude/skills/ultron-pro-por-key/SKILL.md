---
name: ultron-pro-por-key
description: PRO gratis en ULTRON para quien mete su propia key de Gemini. Usar siempre que se hable de PRO, GRATIS, cobrar, precios, pagos, suscripción, anuncios, desbloquear, candados o la key de Gemini.
---

# ULTRON - PRO POR KEY

Manda sobre cualquier regla anterior de cobrar PRO.

## La regla
- Quien mete **su propia key de Gemini** tiene todo el PRO, sin pagar, en cuanto la key se valida: modo escuela completo, los 6 cerebros y todo lo demás.
- En pantalla: **"Mete tu key de Gemini y te damos PRO gratis, porque la key la pones tú"**.
- Si quita su key vuelve a GRATIS. No se le borra su avance ni sus cerebros.
- El código de PRO de Sergio está dormido: solo contaría con `COBRAR_PRO = true`. Nunca se escribe en ningún archivo.

## Todavía NO se cobra
- `COBRAR_PRO = false` en `Plan.kt`. Con eso apagado no salen precios, pagos ni suscripciones, ni hay anuncios para desbloquear PRO.
- Solo Sergio lo prende, cuando rente la IA o ponga sus propias keys para todos.

## La key
- Se pone en un solo lugar: Ajustes > KEYS.
- Se guarda cifrada en el cel (`Llaves.kt`) y solo viaja a Google, para validarla y usarla.
- Nunca va a GitHub, a Netlify, a nuestros servidores, a los registros ni a una página web de la app.
- PRO por key no usa el servidor PRO: ese es solo para quien tiene código.

## Cómo se decide
| Key | Plan |
|---|---|
| Google la acepta, o dice que se acabó la cuota de hoy | PRO |
| Google dice que no es válida | GRATIS |
| No hay internet para revisarla | Se revisa después. Si ya se había validado, sigue PRO |
| La quitó o la cambió por otra sin validar | GRATIS, salvo que tenga código |

## Probar siempre
Key buena, key mala, sin internet, cambiarla por otra y quitarla.
