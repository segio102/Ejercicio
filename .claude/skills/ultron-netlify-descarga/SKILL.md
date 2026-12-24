---
name: ultron-netlify-descarga
description: Compartir ULTRON Voz con un link de Netlify y su instalación por módulos. Usar cuando el usuario pida compartir Ultron, subir el APK, hacer el link o la página de descarga, módulos opcionales, "¿Qué quieres instalar?" o el aviso de versión nueva.
---

# ULTRON - DESCARGA EN NETLIFY E INSTALACIÓN MODULAR

ULTRON no va todo en un APK gigante. El APK base pesa unos 12 MB y ya adentro cada quien instala lo que quiere. Nunca meter un cerebro en el APK.

## 1. Carpeta para Netlify
`ultron-descarga/` en la raíz del repo, con 3 archivos: `index.html`, `ultron.apk`, `icono.png`. **Todo ahí es público: sin keys, sin contraseñas, sin el código de PRO.**

Se arma sola, después de compilar:
```
python3 ultron-voz/netlify/arma.py                              # todavía sin link
python3 ultron-voz/netlify/arma.py https://SITIO.netlify.app    # ya con el link
python3 ultron-voz/netlify/arma.py --zip /ruta/ultron-descarga.zip
```
- El APK siempre se llama `ultron.apk`. El botón apunta a `/ultron.apk` con `download`.
- El diseño está en `ultron-voz/netlify/pagina.html`: oscuro, rojo, realista. El link queda guardado en `sitio.txt`.
- Si el APK pasa de 50 MB, el script se detiene: el APK va a GitHub Releases y en Netlify queda solo la página.

**Subirla desde el cel:** entrar a app.netlify.com con cuenta y subir el ZIP. Sin cuenta, el sitio se borra en una hora. Un paso por mensaje si el usuario manda captura.
**Límite gratis de Netlify:** 300 créditos al mes; 20 por GB y 15 por publicación. Con 12 MB son unas 1,200 descargas al mes. Si se acaba, el sitio se pausa hasta el mes siguiente.

## 2. Módulos
Pantalla "¿Qué quieres instalar?" la primera vez, y después en Ajustes > Módulos (`Modulos.kt`, `ModulosActivity.kt`).

| Módulo | Plan | Peso |
|---|---|---|
| Cerebro sin internet (3 tamaños) | GRATIS | desde 1,117 MB |
| Voz de Ultron | GRATIS | no ocupa |
| Fuercitas, con Pulso Final | GRATIS | 8 MB |
| Cerebro de código (3 tamaños) | PRO | desde 1,117 MB |
| Voz rápida, Gojo y clonar voz | PRO | no ocupa |
| Memoria e internet en vivo | PRO | no ocupa |

- Nada se descarga sin picarle Instalar. Siempre se ve el peso antes.
- Se puede borrar un módulo sin borrar ULTRON. La racha y los puntos de Fuercitas se quedan.
- GRATIS que le pica a uno de PRO: "Eso es PRO, we."
- Quien ya tenía ULTRON conserva sus voces y su memoria prendidas; Fuercitas sí la instala otra vez, porque ya no viene en el APK.
- Los cerebros están en la skill `ultron-6-cerebros`.

**Cambiar Fuercitas:** se edita `ultron-voz/modulos/fuercitas/`, se corre `python3 ultron-voz/modulos/arma.py`, se hace commit y push, y se sigue lo que dice la skill `ultron-proteccion-robo` (versión, firma, commit y huella). Luego se compila el APK. El link va fijo a ese commit.

## 3. Versiones nuevas (`Actualiza.kt`)
- Una vez al día, al abrir, lee la etiqueta `<meta name="ultron" content="código|versión|bytes|link">` de la página.
- Si hay una más nueva: "Hay Ultron nuevo, ¿lo descargas?" Nunca actualiza solo: el APK lo baja el navegador.
- Mientras no se sepa el link de Netlify, lee la copia de `ultron-descarga/` en GitHub. Al armar la página con el link, los ULTRON instalados lo aprenden de ahí.
- El link de Netlify es siempre el mismo: solo se vuelve a subir la carpeta al mismo sitio.
- Para que se instale encima, el APK va firmado con la misma llave de siempre.

## 4. Seguridad
- Cero keys en el APK y en Netlify. Las keys de los planes van solo en los 2 servidores (skill `ultron-models`).
- GRATIS: 10 preguntas, 100 comandos y 5 audios al día, con anuncios y retraso de 5 a 8 s. PRO: ilimitado, sin anuncios, al instante y con código.
- Google va a pedir desarrollador verificado para instalar apps de fuera de Play Store: empezó en 4 países en 2026 y sigue en más desde 2027. Revisar la fecha de México en https://developer.android.com/developer-verification

## 5. Estilo
"We", corto, español mexicano, precios en pesos. Rojo para ULTRON; azul solo para JARVIS en Pulso Final.
