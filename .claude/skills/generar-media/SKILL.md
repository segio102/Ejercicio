---
name: generar-media
description: Generar imágenes y videos gratis con keys. Usar cuando el usuario pida "hazme una imagen", "genera un video", "hazme un logo", "anímame esto".
---

# Generar media, gratis con keys

Nunca pongas las keys en el código, ni las escribas en el chat. Van en variables de entorno:
- `CLOUDFLARE_ACCOUNT_ID` y `CLOUDFLARE_API_TOKEN`: imágenes, 10,000 neuronas gratis al día
- `ZHIPU_API_KEY`: videos con `cogvideox-flash`
- `POLLINATIONS_API_KEY`: respaldo, gasta el saldo de la cuenta

Si falta una, sáltate ese servicio. Pon el prompt con `jq`, así las comillas no rompen nada.

## 1. Imágenes: Cloudflare, y si falla Pollinations

**A. Cloudflare** (~170 cuadradas al día). Acepta solo `prompt` y `steps` (máximo 8):
```bash
curl -s "https://api.cloudflare.com/client/v4/accounts/$CLOUDFLARE_ACCOUNT_ID/ai/run/@cf/black-forest-labs/flux-1-schnell" \
  -H "Authorization: Bearer $CLOUDFLARE_API_TOKEN" -H "Content-Type: application/json" \
  -d "$(jq -n --arg p "$PROMPT" '{prompt:$p, steps:4}')" | jq -r '.result.image' | base64 -d > imagen.jpg
```
La imagen viene en base64 dentro de `result.image`, no como archivo.

**Otro tamaño, o cambiar una foto** (~95 al día). La foto debe medir menos de 512 x 512:
```bash
curl -s "https://api.cloudflare.com/client/v4/accounts/$CLOUDFLARE_ACCOUNT_ID/ai/run/@cf/black-forest-labs/flux-2-klein-4b" \
  -H "Authorization: Bearer $CLOUDFLARE_API_TOKEN" \
  --form-string "prompt=$PROMPT" -F width=768 -F height=1344 \
  | jq -r '.result.image' | base64 -d > imagen.jpg      # con foto, agrega: -F "input_image_0=@foto.jpg"
```
Error 429 con código 3036: se acabaron las gratis de hoy. Pasa a B.

**B. Pollinations:**
```bash
curl -s "https://gen.pollinations.ai/image/$(jq -rn --arg p "$PROMPT" '$p|@uri')?model=tongyi-mai/z-image-turbo&width=1024&height=1024" \
  -H "Authorization: Bearer $POLLINATIONS_API_KEY" -o imagen.jpg
```

## 2. Videos: Zhipu, y si falla Pollinations

**A. Zhipu CogVideoX-Flash:**
```bash
ID=$(curl -s https://open.bigmodel.cn/api/paas/v4/videos/generations \
  -H "Authorization: Bearer $ZHIPU_API_KEY" -H "Content-Type: application/json" \
  -d "$(jq -n --arg p "$PROMPT" '{model:"cogvideox-flash", prompt:$p}')" | jq -r .id)
curl -s "https://open.bigmodel.cn/api/paas/v4/async-result/$ID" -H "Authorization: Bearer $ZHIPU_API_KEY"
```
- Pregunta cada 10 segundos. `task_status` pasa de `PROCESSING` a `SUCCESS` o `FAIL`.
- El video está en `video_result[0].url`. Bájalo como `.mp4`.
- Para animar una foto agrega `image_url` (un link, o `data:image/jpeg;base64,…`).

**B. Pollinations** (gasta saldo). `wan-2.6` acepta 5, 10 o 15 segundos; `veo` no acepta 5:
```bash
curl -s "https://gen.pollinations.ai/video/$(jq -rn --arg p "$PROMPT" '$p|@uri')?model=alibaba/wan-2.6&duration=5&aspectRatio=9:16" \
  -H "Authorization: Bearer $POLLINATIONS_API_KEY" -o video.mp4
```

## Reglas
- Revisa que el archivo sea de verdad una imagen o un video (`file imagen.jpg`) antes de decir que está listo.
- Siempre enséñalo cuando termine.
- Si un servicio falla, intenta el siguiente. No digas "no puedo" sin haberlos intentado.
- Pregunta al final: "¿Te hago otra o la cambio, jefe?"
- Video: 5 segundos por defecto.
- Al animar o cambiar una foto, esa foto se le manda al servicio. Dilo si sale otra persona en ella.
