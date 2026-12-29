package expo.modules.phoneagent

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.TextView

/** Los mismos colores que `src/theme.ts`, según el teléfono esté en modo claro u oscuro. */
class Palette(night: Boolean) {
  val surface = Color.parseColor(if (night) "#1C1C1F" else "#FFFFFF")
  val soft = Color.parseColor(if (night) "#2C2C31" else "#F1F1F4")
  val line = Color.parseColor(if (night) "#3A3A40" else "#DEDEE3")
  val text = Color.parseColor(if (night) "#F5F5F7" else "#141417")
  val quiet = Color.parseColor(if (night) "#A9A9B2" else "#5D5D66")
  val accent = Color.parseColor(if (night) "#5B8CFF" else "#2457E6")
  val onAccent = Color.parseColor(if (night) "#0B1020" else "#FFFFFF")
  val good = Color.parseColor(if (night) "#4CC38A" else "#1A7F4E")
  val bad = Color.parseColor(if (night) "#FF7A70" else "#C62F27")
}

/** Las piezas con que se arma lo que va encima de otras apps. Aquí no hay React: son vistas de Android. */
class Pieces(private val context: Context) {
  private val windows = context.getSystemService(WindowManager::class.java)

  // Se calcula cada vez, porque el modo oscuro puede cambiar con la app abierta.
  val palette: Palette
    get() {
      val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
      return Palette(night = mode == Configuration.UI_MODE_NIGHT_YES)
    }

  fun text(content: String, color: Int, size: Float, bold: Boolean = false) = TextView(context).apply {
    text = content
    textSize = size
    setTextColor(color)
    if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
  }

  fun button(content: String, background: Int, color: Int, onClick: () -> Unit) =
    text(content, color, 16f, bold = true).apply {
      gravity = Gravity.CENTER
      minHeight = dp(48)
      setBackground(box(background, radius = 24))
      setPadding(dp(20), 0, dp(20), 0)
      // Ignora el toque si otra app dibujó algo encima para engañarte.
      filterTouchesWhenObscured = true
      setOnClickListener { onClick() }
    }

  fun box(color: Int, radius: Int, border: Int? = null) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    if (border != null) setStroke(dp(1), border)
  }

  /** De la medida independiente de la pantalla, como en React Native, a píxeles. */
  fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

  /** Quita una ventana. Android pudo quitarla antes, por ejemplo al apagar el servicio. */
  fun remove(view: View) {
    view.animate().cancel()
    try {
      windows.removeView(view)
    } catch (_: IllegalArgumentException) {
      // Ya no estaba.
    }
  }

  /** Hace aparecer una vista recién puesta, moviéndose `fromY` dp hasta su lugar. */
  fun appear(view: View, fromY: Int) {
    view.alpha = 0f
    view.translationY = dp(fromY).toFloat()
    view.animate().alpha(1f).translationY(0f).setDuration(240).setInterpolator(DecelerateInterpolator(2f))
  }
}

/** La marca de Ddive: un aro con un punto. Es el botón flotante, el indicador de la barra y el puntero. */
class Mark(context: Context, private val ring: Int, private val dot: Int, private val fill: Int = Color.TRANSPARENT) :
  View(context) {
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val beat = Runnable { pulse() }

  override fun onDraw(canvas: Canvas) {
    val center = minOf(width, height) / 2f
    val stroke = center * 0.16f
    paint.style = Paint.Style.FILL
    paint.color = fill
    canvas.drawCircle(center, center, center, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = stroke
    paint.color = ring
    canvas.drawCircle(center, center, center * 0.72f, paint)
    paint.style = Paint.Style.FILL
    paint.color = dot
    canvas.drawCircle(center, center, center * 0.32f, paint)
  }

  /** Late despacio mientras hay trabajo. */
  fun pulse() {
    val next = if (alpha > 0.7f) 0.35f else 1f
    animate().alpha(next).setDuration(700).withEndAction(beat)
  }

  override fun onDetachedFromWindow() {
    animate().cancel()
    removeCallbacks(beat)
    super.onDetachedFromWindow()
  }
}
