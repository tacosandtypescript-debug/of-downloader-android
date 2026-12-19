package com.tacosandtypescript.ofdownloader.security

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ExifInterface
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

sealed interface CaptureResult {
    class Jpeg(val bytes: ByteArray) : CaptureResult
    data object NoPermission : CaptureResult
    data object Unavailable : CaptureResult
}

/** Hace una foto con la cámara frontal. Abstracción para poder probar la lógica sin cámara. */
fun interface PhotoCapturer {
    suspend fun capture(): CaptureResult
}

/**
 * Foto frontal con Camera2, sin ninguna ayuda para ocultarla:
 * - Solo si el usuario concedió el permiso de cámara de Android (si no, devuelve [CaptureResult.NoPermission]).
 * - Solo con la app en primer plano; Android muestra su indicador de cámara en uso.
 * - Nada sale del dispositivo: se devuelven bytes en memoria que se guardan cifrados.
 */
class IntruderCamera(private val context: Context) : PhotoCapturer {
    override suspend fun capture(): CaptureResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return CaptureResult.NoPermission
        }
        return withTimeoutOrNull(TIMEOUT_MS) { shoot() } ?: CaptureResult.Unavailable
    }

    @SuppressLint("MissingPermission")
    private suspend fun shoot(): CaptureResult = suspendCancellableCoroutine { cont ->
        val resources = mutableListOf<() -> Unit>()
        var finished = false
        fun release() { resources.asReversed().forEach { runCatching { it() } }; resources.clear() }
        fun finish(result: CaptureResult) {
            if (finished) return
            finished = true
            release()
            if (cont.isActive) cont.resume(result)
        }
        cont.invokeOnCancellation { finished = true; release() }

        try {
            val manager = context.getSystemService(CameraManager::class.java)
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            } ?: return@suspendCancellableCoroutine finish(CaptureResult.Unavailable)
            val chars = manager.getCameraCharacteristics(id)
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: return@suspendCancellableCoroutine finish(CaptureResult.Unavailable)
            val jpeg = map.getOutputSizes(ImageFormat.JPEG)?.filter { it.width <= 1920 }?.maxByOrNull { it.width.toLong() * it.height }
                ?: return@suspendCancellableCoroutine finish(CaptureResult.Unavailable)
            val yuv = map.getOutputSizes(ImageFormat.YUV_420_888)?.filter { it.width >= 320 }?.minByOrNull { it.width.toLong() * it.height }
                ?: return@suspendCancellableCoroutine finish(CaptureResult.Unavailable)
            val sensor = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 270

            val thread = HandlerThread("intruder-cam").also { it.start() }
            resources += { thread.quitSafely() }
            val handler = Handler(thread.looper)

            val jpegReader = ImageReader.newInstance(jpeg.width, jpeg.height, ImageFormat.JPEG, 1)
            val yuvReader = ImageReader.newInstance(yuv.width, yuv.height, ImageFormat.YUV_420_888, 2)
            resources += { jpegReader.close() }
            resources += { yuvReader.close() }
            yuvReader.setOnImageAvailableListener({ r -> r.acquireLatestImage()?.close() }, handler)
            jpegReader.setOnImageAvailableListener({ r ->
                val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                val bytes = try {
                    val buffer = image.planes[0].buffer
                    ByteArray(buffer.remaining()).also { buffer.get(it) }
                } finally { image.close() }
                finish(CaptureResult.Jpeg(upright(bytes)))
            }, handler)

            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    resources += { device.close() }
                    try {
                        @Suppress("DEPRECATION")
                        device.createCaptureSession(
                            listOf(yuvReader.surface, jpegReader.surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(session: CameraCaptureSession) {
                                    resources += { session.close() }
                                    try {
                                        val preview = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                                            .apply { addTarget(yuvReader.surface) }.build()
                                        session.setRepeatingRequest(preview, null, handler)
                                        // Margen para que la exposición y el enfoque automáticos se asienten.
                                        handler.postDelayed({
                                            try {
                                                val still = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                                    addTarget(jpegReader.surface)
                                                    set(CaptureRequest.JPEG_ORIENTATION, sensor)
                                                    set(CaptureRequest.JPEG_QUALITY, 85.toByte())
                                                }.build()
                                                session.capture(still, null, handler)
                                            } catch (_: Exception) { finish(CaptureResult.Unavailable) }
                                        }, SETTLE_MS)
                                    } catch (_: Exception) { finish(CaptureResult.Unavailable) }
                                }
                                override fun onConfigureFailed(session: CameraCaptureSession) { finish(CaptureResult.Unavailable) }
                            },
                            handler,
                        )
                    } catch (_: Exception) { finish(CaptureResult.Unavailable) }
                }
                override fun onDisconnected(device: CameraDevice) { device.close(); finish(CaptureResult.Unavailable) }
                override fun onError(device: CameraDevice, error: Int) { device.close(); finish(CaptureResult.Unavailable) }
            }, handler)
        } catch (_: CameraAccessException) {
            finish(CaptureResult.Unavailable)
        } catch (_: SecurityException) {
            finish(CaptureResult.NoPermission)
        } catch (_: RuntimeException) {
            finish(CaptureResult.Unavailable)
        }
    }

    /** Aplica la orientación EXIF y devuelve un JPEG derecho y sin metadatos. */
    private fun upright(jpeg: ByteArray): ByteArray = try {
        val degrees = when (ExifInterface(ByteArrayInputStream(jpeg)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) jpeg else {
            val src = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
            val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(degrees) }, true)
            ByteArrayOutputStream().also { rotated.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        }
    } catch (_: Exception) { jpeg }

    companion object {
        private const val TIMEOUT_MS = 6_000L
        private const val SETTLE_MS = 600L
    }
}
