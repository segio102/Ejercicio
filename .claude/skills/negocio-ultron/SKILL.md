---
name: negocio-ultron
description: Modo Negocio de ULTRON. Usar cuando el usuario diga "modo negocio", "negocio", "cuánto gano", "días que puedo trabajar", "mi ingreso", "cuánto gano al día", "gráfica", "cómo voy".
---

# MODO NEGOCIO ULTRON

## Objetivo
Que ULTRON sepa qué días puedes trabajar y cuánto ganas al día, para que te organice y te diga cuánto vas a ganar a la semana y al mes, con gráfica.

## Primera vez que se abre
ULTRON debe preguntar, una por una, no todo junto:
1. "¿Qué días sí puedes trabajar? Dime como: Lunes a Sábado, o solo Lunes, Miércoles y Viernes"
2. "¿Cuántas horas trabajas al día?"
3. "¿Cuánto ganas al día más o menos? Puede ser aproximado, como $300, $500, $800"
4. "¿Trabajas en algo fijo o varía?"

Guardar eso en Ajustes > Negocio. No volver a preguntar cada vez.

## Pantalla de Negocio en ULTRON
Mostrar así:
- Días que trabajo: [Lunes, Martes, Miércoles, Jueves, Viernes, Sábado]
- Días de descanso: [Domingo]
- Horas al día: [8]
- Ingreso diario aproximado: [$___]
- Esta semana voy a ganar: [$___] - calculado solo
- Este mes voy a ganar: [$___] - calculado solo

Botones:
- [Editar mis días]
- [Editar mi ingreso]
- [Hoy sí trabajé] / [Hoy no trabajé]

## GRÁFICA DE INGRESOS - OBLIGATORIA
Arriba de la pantalla de Negocio, poner una gráfica grande y fácil de ver.

### Gráfica 1: Esta semana
- Tipo: Gráfica de barras, 7 barras, una por día: LUN MAR MIE JUE VIE SAB DOM
- Si trabajó ese día: barra verde alta con el monto, ej. $500
- Si no trabajó: barra gris chiquita en $0
- Si es día futuro: barra gris clarita con "?"
- Abajo de la gráfica: "Llevas $____ esta semana de $____ que esperabas"

### Gráfica 2: Este mes
- Tipo: Gráfica de línea que sube cada día
- Cada día que trabaja, la línea sube. Si no trabaja, queda plana.
- Botones para cambiar: [Semana] [Mes] [Todo]
- Cuando le pica a una barra o a un punto, mostrar: "Martes 23: $500 - Sí trabajaste"

### Colores
- Verde: día trabajado / dinero ganado
- Gris: día no trabajado / $0
- Amarillo: día de hoy
- Fondo oscuro como todo ULTRON, letras blancas grandes

## Cómo calcula ULTRON
- Ingreso semanal = Ingreso diario x Días que trabajas a la semana
- Ingreso mensual = Ingreso diario x Días que trabajas al mes
- Si el usuario marca "Hoy no trabajé", ese día no se suma y la barra queda en $0 gris.
- Si marca "Hoy sí trabajé", se suma su ingreso diario y la barra se pone verde.

Ejemplo: Si ganas $500 y trabajas 6 días:
Semana = $500 x 6 = $3,000
Mes = $500 x 24 = $12,000 aprox.

## Frases de voz
- "ULTRON, modo negocio"
- "ULTRON, hoy sí trabajé"
- "ULTRON, hoy no trabajé"
- "ULTRON, cuánto voy a ganar esta semana"
- "ULTRON, muéstrame mi gráfica"
- "ULTRON, cambia mis días, ahora solo trabajo de Lunes a Viernes"

Respuestas:
- "Esta semana llevas $____, te faltan __ días para terminar."
- "Si sigues así, este mes vas a ganar como $____."
- "Listo, ya te puse que hoy sí trabajaste. Llevas $____ esta semana."
- "Mira, en la gráfica ya se ve que el martes fue tu mejor día."

## Reglas
- No inventar el ingreso. Si el usuario no ha dicho cuánto gana, preguntar.
- Siempre decir "aproximado", nunca decir que es exacto.
- La gráfica siempre debe estar visible, no escondida en otro menú.
- No tocar TV, Bocinas, Alarma, Internet, Canva ni NVIDIA.
- Todo se guarda en el teléfono, no se manda a internet.

Entrega: APK 6.9 con Modo Negocio funcionando, con días de trabajo, cálculo de ingreso diario, semanal y mensual, y gráfica de barras por semana y gráfica de línea por mes.

## Cómo está hecho
- `Jornada.kt` (días, ingreso, cuentas, voz y la tarjeta de Ajustes), `GraficaView.kt` (las gráficas) y `NegocioActivity.kt` (la pantalla). Se guarda en las preferencias "jornada".
- La meta de ahorro y los gastos de antes (`Negocio.kt`) siguen abajo, y ahora son opcionales. El ingreso es uno solo para los dos.
- Un día sin anotar sale con "?" y no suma. "Llevas" es solo lo anotado; "voy a ganar" es lo anotado más los días de trabajo que faltan por anotar.
- El mes se calcula con los días de trabajo que de verdad tiene ese mes (24 a 27 si son 6 por semana), no con 24 fijos.
- Al tocar un día que ya pasó, los botones cambian a ese día para corregirlo.
- "Fue tu mejor día" solo se dice si un día de la semana ganó más que los demás.
