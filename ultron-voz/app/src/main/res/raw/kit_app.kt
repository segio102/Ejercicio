import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

// KIT NEON DE ULTRON
const val NEON = 1f
val Negro = Color(0xFF04050D)
val Azul = Color(0xFF1F6BFF)
val Morado = Color(0xFF8B2BFF)
val Cyan = Color(0xFF19E6FF)
val Blanco = Color(0xFFF3F6FF)
val Suave = Color(0xFFAAB6DA)
val Degradado = Brush.linearGradient(listOf(Azul, Morado))

/** Halo neon atrás de lo que sea */
fun Modifier.brillo(color: Color = Azul, radio: Dp = 28.dp) = drawBehind {
    val r = size.maxDimension / 2 + radio.toPx() * NEON
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = (0.45f * NEON).coerceAtMost(0.9f)), Color.Transparent), center, r), r)
}

@Composable
fun FondoNeon(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxSize().background(Negro).drawBehind {
        drawRect(Brush.radialGradient(listOf(Morado.copy(alpha = 0.40f), Color.Transparent), Offset(size.width * 0.9f, 0f), size.width))
        drawRect(Brush.radialGradient(listOf(Azul.copy(alpha = 0.40f), Color.Transparent), Offset(0f, size.height), size.width))
    }.systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp), content = contenido
)

@Composable
fun TituloNeon(texto: String, modifier: Modifier = Modifier, tam: TextUnit = 40.sp) = Text(
    texto, modifier, fontSize = tam, lineHeight = tam * 1.08f, fontWeight = FontWeight.Black,
    style = TextStyle(brush = Brush.linearGradient(listOf(Color.White, Cyan, Color(0xFF6F9BFF), Color(0xFFB98AFF))), shadow = Shadow(Azul, blurRadius = 30f * NEON))
)

/** Redondo, con brillo, y flota */
@Composable
fun BotonNeon(texto: String, modifier: Modifier = Modifier, linea: Boolean = false, onClick: () -> Unit) {
    val sube by rememberInfiniteTransition(label = "flota").animateFloat(0f, -4f, infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "flota")
    val toque = remember { MutableInteractionSource() }
    val picado by toque.collectIsPressedAsState()
    val tam by animateFloatAsState(if (picado) 0.95f else 1f, label = "tam")
    val forma = RoundedCornerShape(50)
    Box(
        modifier.heightIn(min = 56.dp).graphicsLayer { translationY = sube.dp.toPx(); scaleX = tam; scaleY = tam }
            .shadow(18.dp * NEON, forma, ambientColor = Azul, spotColor = Morado).clip(forma)
            .then(if (linea) Modifier.background(Color(0xFF07152B)).border(2.dp, Cyan, forma) else Modifier.background(Degradado))
            .clickable(toque, ripple(), onClick = onClick).padding(horizontal = 28.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) { Text(texto, color = if (linea) Cyan else Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }
}

@Composable
fun TarjetaNeon(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().shadow(20.dp * NEON, RoundedCornerShape(26.dp), ambientColor = Azul, spotColor = Azul).clip(RoundedCornerShape(26.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF1C2554), Color(0xFF0A0D20)))).border(1.dp, Color(0x3D82A5FF), RoundedCornerShape(26.dp)).padding(22.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp), content = contenido
)

@Composable
fun CampoNeon(valor: String, onValueChange: (String) -> Unit, etiqueta: String, modifier: Modifier = Modifier, clave: Boolean = false) = OutlinedTextField(
    valor, onValueChange, modifier.fillMaxWidth(), label = { Text(etiqueta) }, singleLine = true, shape = RoundedCornerShape(20.dp),
    textStyle = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    visualTransformation = if (clave) PasswordVisualTransformation() else VisualTransformation.None,
    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Blanco, unfocusedTextColor = Blanco, focusedBorderColor = Cyan, unfocusedBorderColor = Color(0xFF34406F),
        focusedLabelColor = Cyan, unfocusedLabelColor = Suave, cursorColor = Cyan, focusedContainerColor = Color(0xFF050818), unfocusedContainerColor = Color(0xFF050818))
)

/** El reactor: late y gira */
@Composable
fun Reactor(tam: Dp = 140.dp, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "reactor")
    val giro by t.animateFloat(0f, 360f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "giro")
    val late by t.animateFloat(1f, 1.06f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "late")
    Canvas(modifier.size(tam).brillo(Cyan)) {
        val r = size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(Color.White, Cyan, Azul, Color.Transparent), center, r * 0.55f * late), r * 0.55f * late)
        rotate(giro) { for (i in 0 until 10) drawArc(Cyan, i * 36f, 24f, false, Offset(r * 0.08f, r * 0.08f), Size(r * 1.84f, r * 1.84f), style = Stroke(r * 0.14f)) }
        rotate(-giro * 2) { drawArc(Morado, 0f, 110f, false, Offset(r * 0.28f, r * 0.28f), Size(r * 1.44f, r * 1.44f), style = Stroke(r * 0.05f, cap = StrokeCap.Round)) }
    }
}
// FIN DEL KIT
