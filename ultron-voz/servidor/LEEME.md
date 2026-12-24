# Los 2 servidores de ULTRON

Son 2 y nunca se mezclan: **ultron-gratis** y **ultron-pro**. Usan el mismo archivo (`ultron.js`); lo que cambia son sus variables.
Todo se hace desde el celular, en el navegador. Las keys se escriben solo en el panel de Cloudflare: nunca en el chat ni en la app.

Mientras no estén puestos, ULTRON sigue jalando con las keys de Ajustes.

## Qué necesitas

| Cosa | Dónde | Cuánto |
|---|---|---|
| Cuenta de Cloudflare | https://dash.cloudflare.com/sign-up | $0 |
| Key de Fish Audio | https://fish.audio/app/api-keys | $0 en GRATIS (`s3-pro-free`) |
| Key del cerebro (Claude) | https://platform.claude.com | se paga por uso: ponle un límite de gasto |
| Key de Tavily, solo PRO | https://app.tavily.com | trae plan gratis |

¿Sin pagar cerebro? Pon la variable `CEREBRO_URL` = `https://api.groq.com/openai/v1/chat/completions`, en `CEREBRO_MODEL` un modelo de Groq y tu key de Groq en `CEREBRO_API_KEY`.

## Pasos (se hacen 2 veces: una para GRATIS y otra para PRO)

1. En Cloudflare: **Storage & Databases > D1 > Create**. Nombre: `ultron-gratis` (la otra vez, `ultron-pro`).
2. **Workers & Pages > Create > Worker**. Nombre: `ultron-gratis` (o `ultron-pro`). **Deploy**.
3. **Edit code**: borra lo que trae, pega todo `ultron.js` y **Deploy**.
4. **Settings > Bindings > Add > D1**: nombre `DB`, y escoge la base de ese mismo servidor.
5. **Settings > Variables and Secrets**: copia las variables de `gratis.toml` (o de `pro.toml`), tipo **Text**.
6. Ahí mismo, tipo **Secret**: `FISH_API_KEY` y `CEREBRO_API_KEY`. En PRO también `TAVILY_API_KEY` y `CODIGO_PRO` (tu código de PRO, el mismo de la app).
7. **Settings > Triggers > Cron**: `0 9 * * *` (borra las cuentas viejas).
8. Abre el link que te da (`https://ultron-gratis.TU-NOMBRE.workers.dev`). Debe decir `{"ultron":"GRATIS","vivo":true}`.

Con los 2 links listos se ponen en `Servidor.kt` (`GRATIS` y `PRO`) y se compila la app. El link no es secreto; las keys sí.

## Lo que cuida solo

- **GRATIS**: 10 preguntas, 100 comandos y 5 audios al día por celular, 2 preguntas extra por anuncio, 6 segundos de espera, sin código, sin internet en vivo y sin memoria.
- **PRO**: sin límites por persona, al instante, con código, internet en vivo, memoria y las voces de Ultron, Gojo o la tuya. Si `s3-pro` falla, sigue `s3-pro-free` sin avisar.
- Si el cerebro no contesta, no te cobra la pregunta.
- `TOPE_TODOS_DIA`: entre todos juntos, para que no te llegue una cuenta de sorpresa. Súbelo cuando ya cobres.
- Los contadores van por celular y por red. Alguien muy terco puede reinstalar la app para empezar de cero, pero no pasa del tope de su red ni del de todos.
- Cambiar `CODIGO_PRO` apaga todos los pases que ya habías dado.
