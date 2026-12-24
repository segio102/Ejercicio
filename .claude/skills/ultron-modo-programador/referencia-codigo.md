# Qué hay hoy en el código (versión 7.7, 24 de diciembre de 2026)

Revisar otra vez antes de empezar: puede haber cambiado. Todo está en `ultron-voz/`; los `.kt`, en `app/src/main/java/mx/ultron/voz/`.

## No existe todavía
Nada de `api.github.com`, ramas, PR ni diff en la app. No hay `.github/workflows` ni pruebas automáticas en el repo: las dos cosas hay que crearlas.

## Keys y token
- `Llaves.kt`: `de`, `guardar` (null = guardada), `borrar`, `tapar`. Groq va aparte en `GroqTurbo.kt`, con la misma caja cifrada. La lista de Ajustes es `Keys.TODAS`.
- `Limpieza.kt` borra una sola vez, en la primera apertura, las keys que no están en su lista. Agregar ahí el id del token, por si acaso.
- `Llaves` no reconoce `ghp_` ni `github_pat_`: hoy, un token pegado en el chat se le mandaría a la IA. Hay que agregarlos.
- `tapar` no quita contraseñas ni llaves PEM: no basta como limpiador de secretos.

## PRO
- `Plan.kt`: `COBRAR_PRO` y `porKey`, que hoy solo mira Gemini. También hay que cambiar los guardar/borrar de `GroqTurbo.kt`, `Keys.kt`, `PlanActivity.kt` y los textos.
- La lista de modelos de NVIDIA contesta bien hasta con una key falsa. Su key se valida con el chat, no con `/v1/models`.

## Cerebros para código
| | Modelos de hoy | Le cabe |
|---|---|---|
| NVIDIA (`Nvidia.kt`) | `nvidia/nemotron-3.5-lightning-30b-a3b`, luego `nvidia/nemotron-3-nano-omni-30b-a3b-reasoning` | 60,000 letras |
| Groq (`GroqTurbo.kt`) | `openai/gpt-oss-120b`, `openai/gpt-oss-20b` | 16,000 letras |
| Gemini (`Gemini.kt`, `Rescate.kt`) | `gemini-helium`, `gemini-4-hydrogen`, `gemini-3.5-flash-lite` | 60,000 letras |
| Local (`CerebroLocal.kt`) | los Coder de la skill `ultron-6-cerebros` | 4,096 tokens en total |

- NVIDIA también lista `nvidia/nemotron-3-ultra-550b-a55b`, más grande: probar si programa mejor y si aguanta gratis.
- La app son 102 archivos y 1,048 KB. `Comandos.kt` (86 KB) no cabe completo en ninguno: va en pedazos.
- Las instrucciones de hoy piden código completo, no un diff. Hacen falta otras.

## Compilar en GitHub Actions
- El oficial sale con `build-local.sh`, que se detiene sin la firma de Sergio. **Eso no se quita**: para Actions se hace otro script, de prueba.
- Al runner hay que darle el `android.jar` completo (`FW`) y `kotlinc`, que no están en el repo. Lo demás lo baja el script, con su huella.
- Con Gradle no entra `hogar.dex`: saldría sin TV, Bocinas, Alarmas ni Internet.
- El workflow corre con `pull_request` (nunca `pull_request_target`) y permisos de solo lectura. Su único secreto es la firma de prueba.
- La firma de prueba tiene que ser siempre la misma, o cada APK de prueba obligaría a desinstalar el anterior. Va en los secretos de Actions: en el repo, que es público, cualquiera firmaría un "ULTRON Prueba" aceptado.
- El número de versión entra por variable al script de prueba.
- El APK de Actions se baja en zip y con el token. La app no tiene permiso para instalar APKs: hay que abrirlo desde Descargas.

## APK de prueba junto al normal
Otra id de app no basta. También hay que cambiar `authorities="mx.ultron.voz.fotos"` (manifiesto y `Fotos.kt`) y que `Firma.kt` acepte la firma de prueba **solo** en esa app. No trae las keys de la normal.

## Permitido: lo único que puede cambiar
Punto de partida; Sergio la puede ampliar.
- **Pantallas y diseño:** `EstiloUltron.kt`, `FondoChat.kt`, `Reactor.kt`, `ReactorWidget.kt`, `EntradaView.kt`, `GraficaView.kt`, `DisenoKit.kt`, `DisenoVista.kt`, `SplashActivity.kt`, `Galeria.kt`, `FotoUltron.kt`
- **Funciones:** `Calendario.kt`, `Notas.kt`, `Negocio.kt`, `Jornada.kt`, `Escuela.kt`, `Wikipedia.kt`, `UltronSpotify.kt`, `UltronComandos.kt`, `Persona.kt`, `Tono.kt`, `Enlaces.kt`
- **Órdenes de voz:** `Comandos.kt`, menos las funciones de Anti-Robo
- **Imágenes y textos:** `res/`, menos `res/xml/`
- Archivos `.kt` nuevos, si no piden permisos nuevos de Android. El manifiesto no se toca, así que un cambio que ocupe una pantalla o un permiso nuevo va con Sergio.

## Palabras protegidas
Detienen el cambio en cualquier archivo: `COBRAR_PRO`, `Plan.`, `porKey`, `esPro`, `Llaves`, `Keys.`, `Keystore`, `MasterKey`, `Firma`, `AntiRobo`, `Apagado`, `Bloqueo`, `Servidor`, `Actualiza`, `Modulos`, `Paquete`, `Authorization`, `Bearer`, y cargar código de fuera (`DexClassLoader`, `System.load`, `Runtime.exec`, `ProcessBuilder`, reflexión).

## Protegido: solo con Sergio
Lo que no salga en Permitido está protegido aunque falte aquí. Lo más delicado:
- **Robo y firma:** `Firma.kt`, `MainActivity.kt`, `Fuercitas.kt`, `Modulos.kt`
- **Keys:** `Llaves.kt`, `Keys.kt`, `KeyVieja.kt`, `Limpieza.kt`, `Ajustes.kt`, `Util.kt`, `SkillsAjustes.kt`, `Servidor.kt`, y donde se usan: `Nvidia.kt`, `GroqTurbo.kt`, `Gemini.kt`, `Tavily.kt`, `Fish.kt`, `Pintores.kt`
- **PRO:** `Plan.kt`, `PlanActivity.kt`, y donde están los candados: `Cerebro*.kt`, `BajaCerebro.kt`, `ModulosActivity.kt`, `EscuelaActivity.kt`, `EscuelaIA.kt`, `EntrenadorActivity.kt`, `Entrega.kt`, `Rescate.kt`, `SkillDiseno.kt`, `SkillVideo.kt`, `AjustesActivity.kt`
- **Anti-Robo del cel:** `Tareas.kt`, `AntiRobo*.kt`, `Apagado*.kt`, `BloqueoActivity.kt`, `NotisService.kt`
- **Permisos:** `UltronAccessibilityService.kt`, `UltronAppPermissions.kt`, `EnviarService.kt`, `AndroidManifest.xml`, `res/xml/`
- **Actualizaciones:** `Actualiza.kt`, `ultron-descarga/`, `netlify/`, `ULTRON-Voz.apk`. Lo que se sube a `ultron-descarga/` en la rama viva se les ofrece a los instalados.
- **Compilar:** `build-local.sh`, `*.gradle`, `gradle.properties`, `app/reglas.pro`, `app/ocr/`, `.github/`
- **Binarios y módulos:** `modulos/`, `app/hogar/`, `jniLibs/`, `nativo/`, `Llama.kt`
- **Otros:** `servidor/`, `.claude/`, las pruebas, y los archivos del modo programador
- `hogar.dex` llama por su nombre a `Ajustes`, `Comandos`, `Historial`, `Sistema`, `Tarea`, `Tareas`, `Voz` y `UltronAccessibilityService`: cambiarles una función lo rompe.
