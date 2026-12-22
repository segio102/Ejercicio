---
name: ultron-bloqueo-cara
description: Agrega desbloqueo por cara y huella a la pantalla de bloqueo de MI propio teléfono ULTRON. Solo para mi equipo, con mi permiso. Usar cuando diga "ponle cara", "desbloqueo facial", "quiero cara en bloqueo".
---

# ULTRON BLOQUEO POR CARA - MI PROPIO EQUIPO

## REGLA
Solo para MI propio teléfono, con MI permiso. Usar el sistema de biometría de Android, no guardar fotos de mi cara en la app.

## 1. EN BloqueoActivity.kt

1. Agregar botón debajo del teclado:
   - Botón: "😀 Desbloquear con mi cara / huella"
   - Fondo negro con borde rojo, texto blanco.
   - Al picarle, llamar a BiometricPrompt.

2. Usar BiometricPrompt de Android:
   - `BiometricManager` para ver si el cel tiene cara / huella registrada.
   - Si NO tiene, ocultar el botón y dejar solo PIN.
   - Si SÍ tiene, mostrar el botón.

3. Al autenticar con éxito:
   - Parar la alarma, desbloquear y entrar a ULTRON.
   - Igual que si hubiera puesto el PIN correcto.

4. Si falla 3 veces con cara:
   - Bloquear la cara por 30 segundos y pedir PIN sí o sí.
   - Mostrar: "Cara no reconocida, pon tu PIN".

## 2. DISEÑO
- Mantener el diseño negro con rojo y ULTRON transparente en medio.
- El botón de cara debe verse COMPLETO, no cortado como el OK.
- Cuando está escaneando la cara, el botón se pone rojo y vibra poquito.

## 3. PROBAR
- `Ultron probar cara` -> Abre la pantalla de bloqueo y muestra el botón de cara.
