package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout

/**
 * El puntero que muestra dónde va a tocar. Vive en una ventana transparente que cubre la pantalla y deja pasar
 * todos los toques. Se usa solo desde el hilo principal.
 */
class Pointer(private val service: AccessibilityService, private val pieces: Pieces) {
  private val windows = service.getSystemService(WindowManager::class.java)
  private var layer: FrameLayout? = null
  private var mark: Mark? = null

  fun moveTo(x: Int, y: Int) {
    val size = pieces.dp(SIZE)
    val target = mark ?: add(size)
    // La capa podría no empezar justo en la esquina de la pantalla.
    val corner = IntArray(2).also { layer?.getLocationOnScreen(it) }
    target.animate().cancel()
    target.animate()
      .x((x - corner[0] - size / 2).toFloat())
      .y((y - corner[1] - size / 2).toFloat())
      .alpha(1f).scaleX(1f).scaleY(1f)
      .setDuration(MOVE_MS)
      .setInterpolator(AccelerateDecelerateInterpolator())
      // Al llegar se encoge, como un dedo que toca, y se va apagando.
      .withEndAction { target.animate().scaleX(0.7f).scaleY(0.7f).alpha(0f).setStartDelay(250).setDuration(350) }
      .setStartDelay(0)
  }

  fun remove() {
    mark?.animate()?.cancel()
    layer?.let(pieces::remove)
    layer = null
    mark = null
  }

  private fun add(size: Int): Mark {
    val palette = pieces.palette
    val view = Mark(service, ring = Color.WHITE, dot = Color.WHITE, fill = palette.accent)
    // Empieza en el centro, invisible, y desde ahí se desliza.
    val metrics = service.resources.displayMetrics
    view.x = (metrics.widthPixels - size) / 2f
    view.y = (metrics.heightPixels - size) / 2f
    view.alpha = 0f
    val container = FrameLayout(service)
    container.addView(view, FrameLayout.LayoutParams(size, size))
    val params = LayoutParams(
      LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
      LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or
        LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
      PixelFormat.TRANSLUCENT
    )
    params.fitInsetsTypes = 0
    windows.addView(container, params)
    layer = container
    mark = view
    return view
  }

  companion object {
    const val MOVE_MS = 280L
    private const val SIZE = 40
  }
}
