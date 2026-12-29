package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Una captura lista para mandar. `window` es el lugar que ocupa en la pantalla real. */
class Picture(val jpegBase64: String, val width: Int, val height: Int, private val window: Bounds) {
  /** De un punto de la captura al mismo punto del teléfono. null si cae fuera. */
  fun toScreen(x: Int, y: Int): Pair<Int, Int>? {
    if (x !in 0 until width || y !in 0 until height) return null
    val realX = window.left + x * (window.right - window.left) / width
    val realY = window.top + y * (window.bottom - window.top) / height
    return realX to realY
  }
}

/** Toma la captura de una sola ventana: sin notificaciones, sin teclado y sin nuestra barra. Pide Android 14. */
class Camera(private val service: AccessibilityService) {
  private val worker = Executors.newSingleThreadExecutor()

  /** null si no se pudo, por ejemplo en apps que prohíben las capturas. */
  fun capture(windowId: Int, window: Bounds): Picture? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
    val finished = CountDownLatch(1)
    var picture: Picture? = null
    val callback = object : AccessibilityService.TakeScreenshotCallback {
      override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
        try {
          picture = shrink(screenshot, window)
        } finally {
          finished.countDown()
        }
      }

      override fun onFailure(errorCode: Int) = finished.countDown()
    }
    service.takeScreenshotOfWindow(windowId, worker, callback)
    finished.await(3, TimeUnit.SECONDS)
    return picture
  }

  private fun shrink(screenshot: AccessibilityService.ScreenshotResult, window: Bounds): Picture? =
    screenshot.hardwareBuffer.use { buffer ->
      // La memoria de la captura es de la GPU: se copia a una normal para poder achicarla.
      val full = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
        ?: return null
      val scale = minOf(1f, MAX_SIDE / maxOf(full.width, full.height).toFloat())
      val small = Bitmap.createScaledBitmap(full, (full.width * scale).toInt(), (full.height * scale).toInt(), true)
      val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 75, it) }.toByteArray()
      Picture(Base64.encodeToString(bytes, Base64.NO_WRAP), small.width, small.height, window)
    }

  private companion object {
    const val MAX_SIDE = 1024
  }
}
