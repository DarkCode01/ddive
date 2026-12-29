package expo.modules.phoneagent

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Los colores de Marea. Son los mismos de `src/theme.ts`. */
class Palette(night: Boolean) {
  val background = Color.parseColor(if (night) "#04252A" else "#FFFFFF")
  val card = Color.parseColor(if (night) "#0A343A" else "#FFFFFF")
  val ink = Color.parseColor(if (night) "#EAFBF9" else "#06343A")
  val quiet = Color.parseColor(if (night) "#9FC3C4" else "#48666A")
  val sea = Color.parseColor(if (night) "#0C7480" else "#0A6B76")
  val onSea = Color.WHITE
  val foam = Color.parseColor(if (night) "#D3F2EE" else "#DDF3F0")
  /** Lo que se escribe sobre la espuma. Es igual de noche. */
  val onFoam = Color.parseColor("#06343A")
  /** El agua que sube en la tarjeta de un mensaje. */
  val level = Color.parseColor(if (night) "#0C5C66" else "#BFE6E3")
  val stop = Color.parseColor(if (night) "#FF9076" else "#C93A1D")
  val onStop = Color.parseColor(if (night) "#3A0D02" else "#FFFFFF")
  val tint = Color.parseColor(if (night) "#4A241B" else "#FBE3DC")
  val onTint = Color.parseColor(if (night) "#FFB3A0" else "#A82C12")
  val drop = Color.parseColor(if (night) "#4D7CC7C9" else "#380A6B76")
  val scrim = Color.parseColor(if (night) "#94000000" else "#6B0A0E10")
}

enum class Weight(val file: String) {
  REGULAR("Gabarito-Regular"),
  MEDIUM("Gabarito-Medium"),
  BOLD("Gabarito-Bold")
}

/** Las piezas con que se arma lo que va encima de otras apps. Aquí no hay React: son vistas de Android. */
class Pieces(private val context: Context) {
  private val windows = context.getSystemService(WindowManager::class.java)
  private val store = Store(context)

  // Se calcula cada vez, porque el modo oscuro puede cambiar con la app abierta.
  val palette: Palette
    get() {
      val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
      return Palette(night = store.night ?: (mode == Configuration.UI_MODE_NIGHT_YES))
    }

  fun text(content: String, color: Int, size: Float, weight: Weight = Weight.REGULAR) = TextView(context).apply {
    text = content
    textSize = size
    setTextColor(color)
    typeface = font(weight)
    includeFontPadding = false
    setLineSpacing(0f, if (size >= 24f) 1f else 1.1f)
  }

  private fun font(weight: Weight): Typeface =
    fonts.getOrPut(weight) { Typeface.createFromAsset(context.assets, "fonts/${weight.file}.ttf") }

  /** Un botón redondo a los lados. Con `border` se ve solo el contorno. */
  fun pill(
    content: String,
    background: Int,
    color: Int,
    height: Int = 64,
    size: Float = 20f,
    border: Int? = null,
    onClick: () -> Unit
  ) = text(content, color, size, Weight.BOLD).apply {
    gravity = Gravity.CENTER
    minHeight = dp(height)
    this.background = touchable(box(background, radius = height / 2, border = border), color)
    setPadding(dp(20), dp(8), dp(20), dp(8))
    onTap(onClick)
  }

  /** El botón que lo detiene todo. Es igual en todas partes para encontrarlo sin leer. */
  fun stopButton(height: Int, onClick: () -> Unit): TextView {
    val colors = palette
    return pill("Parar", colors.stop, colors.onStop, height, size = 18f, onClick = onClick).apply {
      val square = box(colors.onStop, radius = 2)
      square.setSize(dp(12), dp(12))
      setCompoundDrawablesRelativeWithIntrinsicBounds(square, null, null, null)
      compoundDrawablePadding = dp(9)
    }
  }

  /** Un botón redondo con un dibujo. `description` es lo que lee un lector de pantalla. */
  fun round(icon: Int, size: Int, iconSize: Int, background: Int, color: Int, border: Int?, description: String) =
    FrameLayout(context).apply {
      this.background = touchable(box(background, radius = size / 2, border = border), color)
      contentDescription = description
      addView(icon(icon, color), FrameLayout.LayoutParams(dp(iconSize), dp(iconSize), Gravity.CENTER))
      layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

  fun icon(resource: Int, color: Int) = ImageView(context).apply {
    setImageResource(resource)
    setColorFilter(color)
  }

  fun View.onTap(onClick: () -> Unit) {
    // Ignora el toque si otra app dibujó algo encima para engañarte.
    filterTouchesWhenObscured = true
    setOnClickListener { onClick() }
  }

  private fun touchable(shape: GradientDrawable, color: Int): Drawable {
    val mask = box(Color.WHITE, radius = 0).apply { cornerRadius = shape.cornerRadius }
    return RippleDrawable(ColorStateList.valueOf(Color.argb(50, Color.red(color), Color.green(color), Color.blue(color))), shape, mask)
  }

  fun box(color: Int, radius: Int, border: Int? = null) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    if (border != null) setStroke(dp(2), border)
  }

  fun column(vararg padding: Int) = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    if (padding.size == 4) setPadding(dp(padding[0]), dp(padding[1]), dp(padding[2]), dp(padding[3]))
  }

  fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }

  /** Ocupa el ancho, con `above` de espacio arriba. */
  fun full(above: Int = 0) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(above) }

  /** Ocupa lo que sobra en la fila, como `flex: 1`. */
  fun stretched(before: Int = 0) = LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(before) }

  /** De la medida independiente de la pantalla, como en React Native, a píxeles. */
  fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

  val screenWidth get() = windows.maximumWindowMetrics.bounds.width()
  val screenHeight get() = windows.maximumWindowMetrics.bounds.height()

  /** Lo que queda libre entre la barra de estado y la de navegación. */
  fun edges(): Room {
    val insets = windows.maximumWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
    return Room(top = insets.top, bottom = screenHeight - insets.bottom)
  }

  /**
   * Una ventana encima de todo. Este tipo es solo para servicios de accesibilidad y no pide otro permiso.
   * Se mide desde la esquina de la pantalla, sin que Android la mueva por el teclado ni por sus barras.
   */
  fun window(width: Int, height: Int, flags: Int, gravity: Int = Gravity.TOP or Gravity.START) = LayoutParams(
    width, height, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    flags or LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT
  ).apply {
    this.gravity = gravity
    fitInsetsTypes = 0
    layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
  }

  /** Desliza una ventana hasta esa altura. Devuelve la animación, para poder cortarla. */
  fun slide(view: View, params: LayoutParams, y: Int): ValueAnimator = ValueAnimator.ofInt(params.y, y).apply {
    duration = 220
    interpolator = DecelerateInterpolator(2f)
    addUpdateListener {
      // Pudo desaparecer a mitad de camino.
      if (!view.isAttachedToWindow) return@addUpdateListener cancel()
      params.y = it.animatedValue as Int
      windows.updateViewLayout(view, params)
    }
    start()
  }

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

  /** Late despacio, hasta que se corte o la vista desaparezca. */
  fun pulse(view: View): ObjectAnimator = ObjectAnimator.ofPropertyValuesHolder(
    view,
    PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.5f),
    PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 0.94f),
    PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 0.94f)
  ).apply {
    duration = 750
    repeatCount = ValueAnimator.INFINITE
    repeatMode = ValueAnimator.REVERSE
    view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
      override fun onViewAttachedToWindow(attached: View) {}
      override fun onViewDetachedFromWindow(detached: View) = cancel()
    })
    start()
  }

  companion object {
    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val fonts = mutableMapOf<Weight, Typeface>()
  }
}

/** La marca de Ddive: un aro con un punto. Late en la barra mientras trabaja. */
class Mark(context: Context, private val color: Int) : View(context) {
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

  override fun onDraw(canvas: Canvas) {
    val center = minOf(width, height) / 2f
    paint.color = color
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = center * 0.2f
    canvas.drawCircle(center, center, center * 0.8f, paint)
    paint.style = Paint.Style.FILL
    canvas.drawCircle(center, center, center * 0.325f, paint)
  }
}

/** El agua que sube en la tarjeta mientras falta poco para enviar. Llena se ve como en el diseño. */
class Water(context: Context, color: Int) : View(context) {
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
  private val path = Path()
  private var animation: ValueAnimator? = null

  private var level = 0f

  override fun onDraw(canvas: Canvas) {
    // Las medidas del dibujo original, estiradas al ancho de la tarjeta.
    val x = width / 366f
    val y = resources.displayMetrics.density
    val top = height * (1f - level) * 0.8f
    path.reset()
    path.moveTo(0f, top + 34 * y)
    path.cubicTo(60 * x, top + 4 * y, 118 * x, top + 14 * y, 182 * x, top + 36 * y)
    path.cubicTo(246 * x, top + 58 * y, 310 * x, top + 64 * y, 366 * x, top + 30 * y)
    path.lineTo(width.toFloat(), height.toFloat())
    path.lineTo(0f, height.toFloat())
    path.close()
    canvas.drawPath(path, paint)
  }

  fun rise(durationMs: Long) {
    animation = ValueAnimator.ofFloat(0f, 1f).apply {
      duration = durationMs
      interpolator = LinearInterpolator()
      addUpdateListener {
        level = it.animatedValue as Float
        invalidate()
      }
      start()
    }
  }

  fun hold() {
    animation?.pause()
  }

  override fun onDetachedFromWindow() {
    animation?.cancel()
    super.onDetachedFromWindow()
  }
}
