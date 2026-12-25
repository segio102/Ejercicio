---
name: ultron-proteccion-robo
description: Protección contra robo en todo ULTRON - key cifrada en el cel, APK ofuscado y con una sola firma, y módulos con huella firmada. Usar al compilar o firmar un APK, publicar un módulo, tocar keys o PRO, o cuando Sergio diga protección, robo, copia, APK modificado, firma, R8, ofuscar o "este módulo fue modificado".
---

# ULTRON - PROTECCIÓN CONTRA ROBO

## La key
- Va cifrada con una llave de Android Keystore que no sale de ese cel. Copiar los archivos a otro cel no sirve.
- Nunca en texto plano, en el APK, en GitHub, en Netlify ni en logs. Tampoco se va en respaldos ni al pasar los datos a un cel nuevo.
- Código: `Llaves.kt`.

## El APK
- Sale con R8 y ofuscado. Las reglas están en `ultron-voz/app/reglas.pro`; antes de entregar hay que probar la voz, los cerebros, los módulos, y TV y Bocinas.
- Sale siempre con la firma de Sergio. `build-local.sh` se detiene si la firma no es la suya o si falta: **nunca hace una nueva**, porque nadie podría actualizar sin desinstalar.
- El archivo de la firma y su contraseña los guarda Sergio. Nunca van al repo. Si no están en la sesión, se le piden como archivo; nunca pegados en el chat.
- Si alguien cambia el APK y lo firma con otra llave, Ultron lo nota al abrir, lo avisa y no usa la key. Código: `Firma.kt`.

## Los módulos
- Cada zip lleva al lado su `.firma`, con su huella SHA-256 firmada por Sergio. La hace `ultron-voz/modulos/arma.py`.
- Ultron revisa la firma y la huella antes de instalar. Si no coinciden, no instala y avisa: **"Este módulo fue modificado"**.
- **Publicar uno:**
  1. Súbele la versión en `MODULOS`, dentro de `arma.py`.
  2. Corre `KS=… KS_CLAVE=… KS_ALIAS=ultron python3 ultron-voz/modulos/arma.py`.
  3. Haz commit y push de los `.zip` y los `.firma`.
  4. Pon ese commit en `Paquete.COMMIT` (`Fuercitas.kt`), y la versión, el peso y la huella en el `.kt` del módulo. La huella anterior se deja al final, para quien no ha actualizado.
  5. Compila el APK.
- Solo se bajan de la dirección oficial, que va fija en el código. Nunca de un link que mande otra persona.

## PRO
- Solo se abre validando la key de Gemini o de Groq del usuario (skill `ultron-pro-por-key`). `COBRAR_PRO` sigue en `false`.

## Lo que no se hace
- Nada de rastrear la ubicación, espiar ni mandar datos del usuario. Es protección, no vigilancia.

## Probar siempre
Módulo modificado, módulo con otra firma, link de otro sitio, key copiada a otro cel y APK alterado.

## La verdad
Ninguna protección es total: quien controla su propio cel puede llegar a saltársela. Esto evita copias fáciles y cuida la key de cada usuario. El código fuente está en un repo público, así que ofuscar solo esconde el APK, no el código.
