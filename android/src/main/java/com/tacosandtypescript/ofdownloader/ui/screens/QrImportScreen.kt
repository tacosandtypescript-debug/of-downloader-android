package com.tacosandtypescript.ofdownloader.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.auth.SessionCredentials
import com.tacosandtypescript.ofdownloader.qrtransfer.QrImportController
import com.tacosandtypescript.ofdownloader.ui.AppButton
import com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton
import com.tacosandtypescript.ofdownloader.ui.PremiumCard
import com.tacosandtypescript.ofdownloader.ui.rememberReduceMotion
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

private enum class QrStep { SCAN, CODE, CHECKING }

/**
 * Importar la sesión mediante QR: leer los códigos de la extensión, escribir el código que muestra el PC,
 * verificar y descifrar. No hay red en ningún paso. Entrega las credenciales; quien llama pide la
 * confirmación antes de guardarlas. Nada de lo leído se guarda ni se registra.
 */
@Composable
fun QrImportFlow(container: AppContainer, onCredentials: (SessionCredentials) -> Unit, onCancel: () -> Unit) {
    val controller = remember(container) { QrImportController(container.qrGuard) }
    DisposableEffect(controller) { onDispose { controller.clear() } }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var step by remember { mutableStateOf(QrStep.SCAN) }
    var received by remember { mutableIntStateOf(0) }
    var expected by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var attemptsLeft by remember { mutableIntStateOf(5) }
    // No rememberSaveable: el código nunca entra en un Bundle ni en el estado persistente.
    var code by remember { mutableStateOf("") }
    var codeError by remember { mutableStateOf<String?>(null) }

    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        denied = !ok
    }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    BackHandler { controller.clear(); onCancel() }

    fun cancel() { controller.clear(); code = ""; onCancel() }

    fun submit() {
        val typed = code
        codeError = null
        scope.launch {
            step = QrStep.CHECKING
            when (val result = controller.submit(typed)) {
                is QrImportController.Submit.Imported -> { code = ""; onCredentials(result.credentials) }
                is QrImportController.Submit.BadFormat -> { codeError = result.message; step = QrStep.CODE }
                is QrImportController.Submit.WrongCode -> {
                    attemptsLeft = result.attemptsLeft
                    codeError = "Código incorrecto. Te quedan ${result.attemptsLeft} ${if (result.attemptsLeft == 1) "intento" else "intentos"}."
                    step = QrStep.CODE
                }
                is QrImportController.Submit.Failed -> { code = ""; message = result.message; received = 0; expected = 0; step = QrStep.SCAN }
            }
        }
    }

    // Sin scroll propio: ConnectScreen ya desplaza el contenido (un scroll anidado falla con altura infinita).
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (step) {
            QrStep.SCAN -> {
                Text("Escanea el QR del ordenador", style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
                Text(
                    "En el ordenador abre la extensión y pulsa «Generar QR para vincular OF Downloader». Apunta la cámara a la pantalla. " +
                        "Si hay varios QR, se muestran uno tras otro: déjalos pasar hasta que se completen todos. No hace falta Internet ni Wi-Fi.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(),
                )
                if (granted) {
                    val onText by rememberUpdatedState { text: String ->
                        when (val scan = controller.onScan(text)) {
                            QrImportController.Scan.Ignored -> Unit
                            is QrImportController.Scan.Progress -> { received = scan.received; expected = scan.total; message = null }
                            is QrImportController.Scan.Complete -> {
                                received = expected.coerceAtLeast(received); message = null; attemptsLeft = controller.attemptsLeft(); step = QrStep.CODE
                            }
                            is QrImportController.Scan.Rejected -> { message = scan.message; received = controller.progress.first; expected = controller.progress.second }
                        }
                    }
                    ScannerBox(onText = { onText(it) })
                    if (expected > 1) {
                        LinearProgressIndicator(progress = { received / expected.toFloat() }, modifier = Modifier.fillMaxWidth(), color = Palette.Accent)
                        Text("QR leídos: $received de $expected", style = MaterialTheme.typography.titleSmall)
                    } else {
                        Text("Buscando el código QR…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    PremiumCard(container = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, tint = Palette.Accent)
                                Text("Necesito la cámara", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "Solo se usa para leer el QR de la pantalla. No se guarda ninguna imagen ni se envía nada.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (denied) {
                                AppButton("Abrir ajustes de la app", {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }, Modifier.fillMaxWidth())
                            }
                            AppButton("Permitir cámara", { permission.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth(), icon = Icons.Default.CameraAlt)
                        }
                    }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth()) }
                AppOutlinedButton("Cancelar", ::cancel, Modifier.fillMaxWidth())
            }

            QrStep.CODE -> {
                SecureBadge("QR leído y verificado")
                Text("Escribe el código del ordenador", style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
                Text(
                    "Son 12 caracteres, en la pantalla del ordenador, debajo del QR. No viajan dentro del QR: sin ellos nadie puede abrir la sesión.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { raw ->
                        code = raw.uppercase().filter { it.isLetterOrDigit() }.take(12)
                        codeError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Código") },
                    placeholder = { Text("XXXX-XXXX-XXXX") },
                    visualTransformation = CodeGrouping,
                    isError = codeError != null,
                    supportingText = {
                        Text(codeError ?: "Te quedan $attemptsLeft ${if (attemptsLeft == 1) "intento" else "intentos"} con este QR.")
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (code.length == 12) submit() }),
                    textStyle = MaterialTheme.typography.titleLarge.copy(letterSpacing = 2.sp, textAlign = TextAlign.Center),
                )
                AppButton("Verificar y descifrar", ::submit, Modifier.fillMaxWidth(), icon = Icons.Default.Lock, enabled = code.length == 12)
                AppOutlinedButton("Cancelar", ::cancel, Modifier.fillMaxWidth())
            }

            QrStep.CHECKING -> {
                val reduce = rememberReduceMotion()
                val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
                    initialValue = 0.45f, targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulseAlpha",
                )
                PremiumCard(container = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Palette.Accent, modifier = Modifier.padding(4.dp).alpha(if (reduce) 1f else pulse))
                        Text("Transferencia segura", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Descifrando en este teléfono. No se usa Internet ni ninguna red.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Palette.Accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun SecureBadge(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Lock, contentDescription = null, tint = Palette.Success)
        Text(text, style = MaterialTheme.typography.titleSmall, color = Palette.Success)
    }
}

/** Muestra el código agrupado de 4 en 4 sin cambiar lo que se escribe. */
private val CodeGrouping = VisualTransformation { input ->
    val raw = input.text
    val grouped = raw.chunked(4).joinToString("-")
    val mapping = object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = if (offset <= 0) 0 else offset + (offset - 1) / 4
        override fun transformedToOriginal(offset: Int) = (offset - offset / 5).coerceIn(0, raw.length)
    }
    TransformedText(AnnotatedString(grouped), mapping)
}

@Composable
private fun ScannerBox(onText: (String) -> Unit) {
    val reduce = rememberReduceMotion()
    val sweep by rememberInfiniteTransition(label = "sweep").animateFloat(
        initialValue = 0.08f, targetValue = 0.92f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "sweepY",
    )
    val accent = Palette.Accent
    Box(Modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))) {
        CameraPreview(onText, Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val arm = size.minDimension * 0.16f
            val inset = size.minDimension * 0.08f
            val stroke = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
            val left = inset; val top = inset; val right = size.width - inset; val bottom = size.height - inset
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                drawLine(accent, Offset(x, y), Offset(x + dx * arm, y), stroke.width, StrokeCap.Round)
                drawLine(accent, Offset(x, y), Offset(x, y + dy * arm), stroke.width, StrokeCap.Round)
            }
            corner(left, top, 1f, 1f); corner(right, top, -1f, 1f); corner(left, bottom, 1f, -1f); corner(right, bottom, -1f, -1f)
            val y = if (reduce) size.height / 2 else size.height * sweep
            drawLine(accent.copy(alpha = 0.85f), Offset(inset, y), Offset(size.width - inset, y), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun CameraPreview(onText: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnText by rememberUpdatedState(onText)
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    DisposableEffect(lifecycleOwner) {
        val executor = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor, QrAnalyzer { text -> main.post { currentOnText(text) } })
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (_: Exception) {
                // Sin cámara o en uso: la pantalla sigue mostrando el recuadro vacío y el usuario puede cancelar.
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            try { future.get().unbindAll() } catch (_: Exception) { }
            executor.shutdown()
        }
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}

/** Decodifica solo códigos QR del plano de luminancia. No guarda fotogramas y no escribe nada en el registro. */
private class QrAnalyzer(private val onText: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true))
    }

    override fun analyze(image: ImageProxy) {
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)
            val source = PlanarYUVLuminanceSource(data, plane.rowStride, image.height, 0, 0, image.width, image.height, false)
            val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
            onText(result.text)
        } catch (_: Exception) {
            // Sin QR en este fotograma (lo normal) o fotograma ilegible: se sigue con el siguiente.
        } finally {
            reader.reset()
            image.close()
        }
    }
}
