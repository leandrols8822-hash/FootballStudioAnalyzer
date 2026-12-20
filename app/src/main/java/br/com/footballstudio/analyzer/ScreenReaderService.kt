package br.com.footballstudio.analyzer

import android.app.*
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.view.WindowManager
import android.util.DisplayMetrics
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

class ScreenReaderService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var lastFrameAt = 0L
    private var lastSignature = ""
    private var signalActive = false
    private var signalColor = ""
    private var attempts = 0
    private var lastAlertAt = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            display?.release()
            display = null
            reader?.close()
            reader = null
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createForegroundNotification()
        val code = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data = if (Build.VERSION.SDK_INT >= 33)
            intent?.getParcelableExtra("data", Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra("data")
        if (code != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(code, data)
        projection?.registerCallback(projectionCallback, null)

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)

        reader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2)
        display = projection?.createVirtualDisplay(
            "StudioAnalyzer", metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, null
        )
        reader?.setOnImageAvailableListener({ source ->
            val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastFrameAt < 800) {
                    image.close()
                    return@setOnImageAvailableListener
                }
                lastFrameAt = now
                val plane = image.planes[0]
                val bitmapWithPadding = Bitmap.createBitmap(
                    image.width + (plane.rowStride - plane.pixelStride * image.width) / plane.pixelStride,
                    image.height, Bitmap.Config.ARGB_8888
                )
                bitmapWithPadding.copyPixelsFromBuffer(plane.buffer)
                val bitmap = Bitmap.createBitmap(bitmapWithPadding, 0, 0, image.width, image.height)
                bitmapWithPadding.recycle()
                recognizeTopHistory(bitmap)
            } catch (_: Exception) {
                // A transient frame may be unavailable while Chrome redraws.
            } finally {
                image.close()
            }
        }, null)
        return START_NOT_STICKY
    }

    private data class Mark(val x: Int, val color: String)

    private fun recognizeTopHistory(bitmap: Bitmap) {
        val input = InputImage.fromBitmap(bitmap, 0)
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            .process(input)
            .addOnSuccessListener { result ->
                val marks = mutableListOf<Mark>()
                for (block in result.textBlocks) {
                    for (line in block.lines) {
                        for (element in line.elements) {
                            val box = element.boundingBox ?: continue
                            if (box.top > bitmap.height * 0.18f) continue
                            val letter = element.text.trim().uppercase()
                            if (letter != "C" && letter != "E" && letter != "V") continue
                            val color = sampleLetterColor(bitmap, box) ?: continue
                            marks.add(Mark(box.centerX(), color))
                        }
                    }
                }
                val ordered = marks.sortedBy { it.x }
                    .fold(mutableListOf<Mark>()) { acc, mark ->
                        if (acc.isEmpty() || mark.x - acc.last().x > bitmap.width * 0.025f) acc.add(mark)
                        acc
                    }
                val signature = ordered.take(18).joinToString("") { it.color }
                if (signature.length >= 3 && signature != lastSignature) {
                    val isNewRound = lastSignature.isNotEmpty()
                    lastSignature = signature
                    if (isNewRound) processNewHistory(signature)
                }
            }
            .addOnCompleteListener { bitmap.recycle() }
    }

    // Reads the colored glyph itself, not the decorative shield/background.
    private fun sampleLetterColor(bitmap: Bitmap, box: android.graphics.Rect): String? {
        val left = box.left.coerceIn(0, bitmap.width - 1)
        val right = box.right.coerceIn(left + 1, bitmap.width)
        val top = box.top.coerceIn(0, bitmap.height - 1)
        val bottom = box.bottom.coerceIn(top + 1, bitmap.height)
        var red = 0
        var blue = 0
        var yellow = 0
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val pixel = bitmap.getPixel(x, y)
                val r = android.graphics.Color.red(pixel)
                val g = android.graphics.Color.green(pixel)
                val b = android.graphics.Color.blue(pixel)
                if (r > 135 && r > g * 1.35 && r > b * 1.25) red++
                if (b > 115 && b > r * 1.25 && b > g * 1.05) blue++
                if (r > 150 && g > 125 && r > b * 1.35 && g > b * 1.2) yellow++
                x += 2
            }
            y += 2
        }
        val best = maxOf(red, blue, yellow)
        if (best < 2) return null
        return when (best) {
            red -> "C"
            blue -> "V"
            else -> "E"
        }
    }

    // The newest result is at the LEFT. Visual CVV means chronological blue, blue, red.
    // Visual VCC means chronological red, red, blue.
    private fun processNewHistory(visualOrder: String) {
        if (visualOrder.length < 3) return
        val newest = visualOrder.first().toString()

        if (!signalActive) {
            when {
                visualOrder.startsWith("CVV") -> {
                    signalActive = true
                    signalColor = "VERMELHO"
                    attempts = 0
                    postAlert(
                        "SINAL: ENTRADA NO VERMELHO",
                        "Tendência observada: azul → azul → vermelho. Até 3 tentativas; confirme o resultado no jogo."
                    )
                }
                visualOrder.startsWith("VCC") -> {
                    signalActive = true
                    signalColor = "AZUL"
                    attempts = 0
                    postAlert(
                        "SINAL: ENTRADA NO AZUL",
                        "Tendência observada: vermelho → vermelho → azul. Até 3 tentativas; confirme o resultado no jogo."
                    )
                }
            }
            return
        }

        attempts++
        val hit = (signalColor == "VERMELHO" && newest == "C") ||
                  (signalColor == "AZUL" && newest == "V")
        if (hit) {
            postAlert("SINAL ENCERRADO: $signalColor", "Resultado da cor indicada observado após $attempts atualização(ões) do histórico.")
            signalActive = false
            signalColor = ""
            attempts = 0
        } else if (attempts >= 3) {
            postAlert("SINAL ENCERRADO", "Limite de 3 tentativas atingido para $signalColor. Nenhum resultado garantido.")
            signalActive = false
            signalColor = ""
            attempts = 0
        } else {
            postAlert(
                "ENTRADA NO $signalColor • TENTATIVA ${attempts + 1}/3",
                "Sinal em acompanhamento. O histórico não garante o próximo resultado."
            )
        }
    }

    private fun postAlert(title: String, message: String) {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel("studio_signals", "Sinais Football Studio", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val notification = NotificationCompat.Builder(this, "studio_signals")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        manager.notify(41, notification)
    }

    private fun createForegroundNotification() {
        val channel = "screen_reader"
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(channel, "Monitoramento da tela", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, channel) else Notification.Builder(this)
        startForeground(
            7,
            builder.setContentTitle("Football Studio Analyzer")
                .setContentText("Monitorando o histórico no Chrome")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        )
    }

    override fun onDestroy() {
        display?.release()
        reader?.close()
        projection?.unregisterCallback(projectionCallback)
        projection?.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}