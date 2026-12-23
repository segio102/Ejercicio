---
name: canva-ultron
description: ULTRON crea diseños en Canva. Usar cuando el usuario pida "hazme un diseño", "hazme un flyer", "hazme un post", "hazme un logo", "diseño para mi negocio", "abre Canva".
---

# CANVA ULTRON

## Función principal
ULTRON crea diseños para el negocio del usuario usando Canva, sin que el usuario tenga que pensar qué poner.

## Tipos de diseño que puede hacer
- Post para Instagram / Facebook / WhatsApp
- Flyer / Anuncio para negocio
- Historia
- Logo sencillo
- Menú / Precios
- Portada

## Cómo funciona
1. Usuario dice: "ULTRON, hazme un diseño para [mi negocio] de [promoción]"
   Ejemplo: "Hazme un post para vender tacos a $25"

2. ULTRON pregunta solo 3 cosas si faltan:
   - ¿Para qué es? (post, flyer, historia)
   - ¿Qué quieres que diga? (texto principal)
   - ¿Qué colores? Si no dice, usa los colores del negocio guardados.

3. ULTRON genera:
   - Título grande y llamativo
   - Texto corto para vender
   - Llamado a la acción: "Pide por WhatsApp", "Visítanos hoy"
   - Paleta de colores
   - Sugerencia de imagen

4. ULTRON abre Canva:
   - Si Canva está instalada, abre la app en "Crear diseño" con el tamaño correcto.
   - Si no está instalada, abre canva.com en el navegador.
   - Muestra el texto ya copiado para pegar: "Ya te dejé el texto copiado. Solo pégalo en Canva."

## Frases de voz
- "ULTRON, hazme un diseño para mi negocio"
- "ULTRON, hazme un flyer de oferta"
- "ULTRON, hazme un post para Instagram"
- "ULTRON, hazme un logo para [nombre]"

Respuestas:
- "Listo. Te preparé un post para Instagram. Título: [Título]. Texto: [Texto]. Ya te abrí Canva, solo pega el texto."
- "¿Qué tamaño quieres? ¿Post, historia o flyer?"

## Pantalla en ULTRON
En pantalla principal > Botón Canva / Diseños:
- Botón: "Nuevo diseño"
- Guardar mis diseños: Título, texto, colores, fecha
- Botón: "Abrir en Canva"
- Mis colores del negocio: guardar 3 colores para usar siempre

## Reglas
- Nunca inventar precios. Usar solo los que el usuario diga.
- Texto corto, grande, fácil de leer. Sin mucho texto.
- Tono profesional, sin slang.
- Si Canva pide iniciar sesión, avisar: "Inicia sesión en Canva para continuar."
- No tocar TV, Bocinas, Alarma, Internet ni Negocio.

## Cómo está hecho
- `Canva.kt` (qué dices, qué se escribe, cómo se abre) y `CanvaActivity.kt` (la pantalla). Lo suyo se guarda aparte, en las preferencias "canva".
- Comandos.kt lo llama antes que a Negocio y al diseñador; MainActivity pone el botón con `Canva.principal(this)`.
- Lo que sigue siendo de otras skills: "modo diseñador", páginas, pantallas de app, tarjetas y todo lo neon (disenador-ultron); "logo de un dragón" (imagen con IA); "una historia de terror" (cuento).
- Si el cerebro pone una cifra o una oferta que el usuario no dijo, su texto se tira y sale el de `deFabrica`.
- ULTRON no puede ver si Canva pide sesión: lo avisa la primera vez que la abre.
- El código de Bocinas, Alarmas e Internet no está en el repo. Para no perderlos, el APK se hace metiendo Canva en el último APK del usuario: `ultron-voz/parche/canva.sh`.
