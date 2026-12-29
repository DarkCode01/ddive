package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout

/**
 * La gota que muestra dónde va a tocar. Vive en una ventana transparente que cubre la pantalla y deja pasar
 * todos los toques. Se usa solo desde el hilo principal.
 */
class Pointer(private val service: AccessibilityService, private val pieces: Pieces) {
  private val windows = service.getSystemService(WindowManager::class.java)
  private var layer: FrameLayout? = null
  private var drop: View? = null

  fun moveTo(x: Int, y: Int, durationMs: Long) {
    val size = pieces.dp(SIZE)
    val target = drop ?: add(size)
    // La capa podría no empezar justo en la esquina de la pantalla.
    val corner = IntArray(2).also { layer?.getLocationOnScreen(it) }
    target.animate().cancel()
    target.animate()
      .x((x - corner[0] - size / 2).toFloat())
      .y((y - corner[1] - size / 2).toFloat())
      .alpha(1f).scaleX(1f).scaleY(1f)
      .setDuration(durationMs)
      .setInterpolator(AccelerateDecelerateInterpolator())
      // Al llegar se encoge, como un dedo que toca, y se va apagando.
      .withEndAction { target.animate().scaleX(0.7f).scaleY(0.7f).alpha(0f).setStartDelay(250).setDuration(350) }
      .setStartDelay(0)
  }

  fun remove() {
    drop?.animate()?.cancel()
    layer?.let(pieces::remove)
    layer = null
    drop = null
  }

  private fun add(size: Int): View {
    val palette = pieces.palette
    val view = View(service)
    view.background = pieces.box(palette.drop, radius = SIZE / 2).apply { setStroke(pieces.dp(5), palette.sea) }
    // Empieza en el centro, invisible, y desde ahí se desliza.
    view.x = (pieces.screenWidth - size) / 2f
    view.y = (pieces.screenHeight - size) / 2f
    view.alpha = 0f
    val container = FrameLayout(service)
    container.addView(view, FrameLayout.LayoutParams(size, size))
    val flags = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_LAYOUT_NO_LIMITS
    windows.addView(container, pieces.window(Pieces.MATCH, Pieces.MATCH, flags))
    layer = container
    drop = view
    return view
  }

  private companion object {
    const val SIZE = 68
  }
}
