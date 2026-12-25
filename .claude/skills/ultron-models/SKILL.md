---
name: ultron-models
description: ULTRON con 2 servidores GRATIS y PRO, voz de Ultron, modelo gratis, anuncios, pagos y costos. Usar cuando el usuario pida cerebro local, modelos lentos o de código, Fish Audio, servidor gratis o PRO, límites, retraso, Play Store, AdMob, tarjeta de débito o cuánto le van a pagar.
---

# ULTRON - GRATIS y PRO, 2 servidores

## Regla principal
- Solo hay 2 planes: **GRATIS y PRO**. No hay PRO+.
- Hay 2 servidores separados. Nunca mezclarlos.
- La key nunca va en la app. Solo va en los servidores.
- Los amigos entran sin key.
- Nunca pedir key, contraseña ni tarjeta en el chat.
- **El código de PRO no se escribe aquí ni en ningún archivo**: este repo es público. En la app va solo su huella (`Plan.kt`) y en el servidor PRO va como secreto `CODIGO_PRO`. Quien sepa el código tiene PRO gratis.

## 1. Servidor GRATIS
- **10 preguntas al día** al cerebro rentado, **100 comandos** (botón, voz, buscar, cambiar modelo) y **5 audios de Ultron**.
- **Con anuncios:** 1 al abrir, 1 cada 5 preguntas. 1 anuncio = 1 pregunta extra, máximo 2 al día.
- **Respuesta con retraso:** 5 a 8 segundos aunque ya esté lista. Mensaje: "ULTRON está pensando..."
- Voz solo con `s3-pro-free` ($0), solo Ultron en español.
- Cerebro rentado barato: Haiku, $2 / $10 pesos por millón.
- Cerebros del cel: los 3 Normales. **Sin modelos de código:** "Eso es PRO, we."
- Sin memoria, sin internet en vivo, sin PDFs ni fotos.
- Callarlo, llamar, apagar alarmas y el Anti-Robo nunca se frenan.

## 2. Servidor PRO - $49 pesos al mes
> **Todavía no se cobra.** PRO es gratis para quien mete su propia key de Gemini o de Groq (skill `ultron-pro-por-key`, que manda sobre esto).

- Preguntas, comandos y audios **ilimitados**, sin anuncios y al instante.
- Voz `s3-pro`; respaldo invisible `s3-pro-free`. Voces: Ultron, Gojo y la tuya clonada.
- Cerebro rentado medio: Sonnet, $40 / $200 pesos por millón.
- Cerebros del cel: los 6, 3 Normales y 3 Coder, de 1.1 a 4.7 GB. Escoge cuáles (skill `ultron-6-cerebros`).
- Con memoria, internet en vivo con Tavily, fotos y archivos.

## 3. Voz Fish Audio
- Principal: "Ultron (Español Lat)", `ff105709250048efa71c536cfe112bc4`. Secundaria PRO: Gojo, `4659ee01c0be46dfa77e4148a7c3607d`. Otra: el id de `fish.audio/m/<id>`.
- Keys: `fish.audio/app/api-keys` y, solo en PRO, Tavily.
- Voz de pago: $15 USD por millón de letras (bytes), como $0.09 pesos una respuesta corta. `s3-pro-free` es de uso justo y para pruebas: con mucha gente puede ir lenta o frenarse.
- Sin Fish: la voz del celular, no bloquear.

## 4. Pagos
**PRO en Play Store.** De $49, Google se queda 15% ($7.35) y llegan $41.65. Faltan impuestos.

| Uso de un PRO | Le cuesta al dueño al mes | Queda |
|---|---|---|
| 2 preguntas al día | ~$12 | ~$30 |
| 7 al día | ~$44 | casi nada |
| 10 al día | ~$63 | pierde ~$21 |

- "Ilimitado" pierde dinero con quien lo usa mucho. Por eso el servidor trae `TOPE_TODOS_DIA`; también poner límite de gasto en la consola del cerebro.
- Play Console cuesta $25 USD una sola vez (~$500 pesos). La cuenta y el banco van a nombre de papá o mamá si el usuario es menor de 18.
- La tarjeta o cuenta de banco se pone solo en la página oficial de Google. **Nunca pedir el número.**
- Avisar: ULTRON, JARVIS y Gojo son nombres con dueño, y la app pide permisos delicados (accesibilidad, SMS). Google puede rechazarla así; para publicar conviene otro nombre y quitar permisos.

**Anuncios (AdMob).** Google junta el dinero y no paga hasta $100 USD (~$2,000 pesos). Con 10 compas no alcanza. La lana está en PRO; los anuncios empujan a PRO. Mientras no haya cuenta, la app enseña su propio anuncio de PRO y no gana nada.

## 5. Variables por servidor
Están completas en `ultron-voz/servidor/gratis.toml` y `pro.toml`. Las keys van como secreto en el panel de Cloudflare. Pasos desde el cel: `ultron-voz/servidor/LEEME.md`.

## 6. Cerebro local
- Pesos, gamas y descargas: skill `ultron-6-cerebros`. Ninguno se descarga solo.
- Uno en uso a la vez: el que se escogió con "Usar este".
- El celular del usuario aguanta 7B o menos.
- Contesta sin internet, sin keys, si todas fallaron o si se acabaron las preguntas de GRATIS. No gasta preguntas. Si no sabe, dice `NO_SE` y la pregunta queda en pausa, sin mostrarlo.

## 7. Estilo
- Hablar de "we", corto, español mexicano, en pesos con el dólar a $20.
- Un paso por mensaje, con capturas.

## Cómo está hecho
En `ultron-voz/app/src/main/java/mx/ultron/voz/`:

| Archivo | Qué hace |
|---|---|
| `Plan.kt` | Los 2 planes: límites del día, código de PRO, anuncios y comandos ("mi plan", "cuántas preguntas me quedan") |
| `PlanActivity.kt` | La pantalla TU PLAN y el anuncio |
| `Servidor.kt` | Habla con el servidor de tu plan. `GRATIS` y `PRO` están vacíos hasta tener los links: mientras, siguen las keys de Ajustes |
| `Cerebro.kt` | Dónde se frena, se cuenta y se espera |
| `CerebroLocal.kt`, `BajaCerebro.kt`, `CerebroActivity.kt` | Los 6 cerebros: usarlos, bajarlos y su pantalla |
| `Modulos.kt`, `ModulosActivity.kt` | Qué quieres instalar y qué no (skill `ultron-netlify-descarga`) |
| `Llama.kt` + `ultron-voz/nativo/` | llama.cpp. Los motores están en `app/src/main/jniLibs/`; se rehacen con `nativo/compila.sh` |
| `Fish.kt`, `Voz.kt` | La voz según el plan |
