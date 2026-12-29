package expo.modules.phoneagent

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import kotlin.math.abs

/**
 * El botón flotante y la tarjeta que abre, para dar una tarea sin salir de la app en que estás.
 * `onStart` empieza la tarea, y lanza un error con el motivo si no se puede.
 */
class Launcher(private val service: AccessibilityService, private val onStart: (String) -> Unit) {
  private val main = Handler(Looper.getMainLooper())
  private val windows = service.getSystemService(WindowManager::class.java)
  private val store = Store(service)
  private val pieces = Pieces(service)
  private val listener = Listener(service)
  private var bubble: View? = null
  private var panel: View? = null

  fun show(visible: Boolean) {
    main.post {
      if (visible) {
        if (bubble == null && panel == null) addBubble()
      } else {
        closePanel()
        bubble?.let(windows::removeView)
        bubble = null
      }
    }
  }

  private fun addBubble() {
    val size = pieces.dp(52)
    val view = Mark(service, ring = Color.WHITE, dot = Color.WHITE, fill = pieces.palette.accent)
    view.contentDescription = "Dar una tarea a Ddive"
    val params = params(size, size, LayoutParams.FLAG_NOT_FOCUSABLE)
    params.gravity = Gravity.TOP or Gravity.START
    val saved = store.get(POSITION)?.split(",")?.mapNotNull { it.toIntOrNull() }.orEmpty()
    val metrics = service.resources.displayMetrics
    params.x = saved.getOrNull(0) ?: (metrics.widthPixels - size)
    params.y = saved.getOrNull(1) ?: (metrics.heightPixels / 2)
    view.setOnClickListener { openPanel() }
    dragWith(view, params)
    windows.addView(view, params)
    bubble = view
    view.scaleX = 0.5f
    view.scaleY = 0.5f
    view.alpha = 0f
    view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).setInterpolator(OvershootInterpolator(1.4f))
  }

  /** Mover el dedo arrastra el botón; soltarlo sin moverlo cuenta como toque. */
  private fun dragWith(view: View, params: LayoutParams) {
    val slop = ViewConfiguration.get(service).scaledTouchSlop
    var fingerX = 0f
    var fingerY = 0f
    var startX = 0
    var startY = 0
    var dragging = false
    view.setOnTouchListener { _, event ->
      val dx = (event.rawX - fingerX).toInt()
      val dy = (event.rawY - fingerY).toInt()
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          fingerX = event.rawX
          fingerY = event.rawY
          startX = params.x
          startY = params.y
          dragging = false
        }
        MotionEvent.ACTION_MOVE -> {
          if (abs(dx) > slop || abs(dy) > slop) dragging = true
          if (dragging) {
            val metrics = service.resources.displayMetrics
            params.x = (startX + dx).coerceIn(0, maxOf(0, metrics.widthPixels - view.width))
            params.y = (startY + dy).coerceIn(0, maxOf(0, metrics.heightPixels - view.height))
            windows.updateViewLayout(view, params)
          }
        }
        MotionEvent.ACTION_UP -> if (dragging) glideToEdge(view, params) else view.performClick()
      }
      true
    }
  }

  /** Al soltarlo se desliza hasta el borde más cercano. */
  private fun glideToEdge(view: View, params: LayoutParams) {
    val edge = service.resources.displayMetrics.widthPixels - view.width
    val target = if (params.x < edge / 2) 0 else edge
    store.set(POSITION, "$target,${params.y}")
    ValueAnimator.ofInt(params.x, target).apply {
      duration = 220
      interpolator = DecelerateInterpolator(2f)
      addUpdateListener {
        // Pudo desaparecer a mitad de camino.
        if (bubble !== view) return@addUpdateListener cancel()
        params.x = it.animatedValue as Int
        windows.updateViewLayout(view, params)
      }
      start()
    }
  }

  private fun openPanel() {
    if (panel != null) return
    bubble?.let(windows::removeView)
    bubble = null
    val palette = pieces.palette

    val field = EditText(service).apply {
      hint = "Pon una alarma para mañana a las 7"
      textSize = 16f
      maxLines = 4
      setTextColor(palette.text)
      setHintTextColor(palette.quiet)
      background = pieces.box(palette.soft, radius = 16)
      setPadding(pieces.dp(12), pieces.dp(12), pieces.dp(12), pieces.dp(12))
    }
    val note = pieces.text("", palette.quiet, 14f).apply { visibility = View.GONE }
    fun tell(message: String?) {
      note.text = message.orEmpty()
      note.visibility = if (message == null) View.GONE else View.VISIBLE
    }

    val column = Panel().apply {
      orientation = LinearLayout.VERTICAL
      background = pieces.box(palette.surface, radius = 24, border = palette.line)
      setPadding(pieces.dp(16), pieces.dp(16), pieces.dp(16), pieces.dp(12))
    }
    column.addView(pieces.text("¿Qué hago?", palette.text, 19f, bold = true))
    column.addView(field, spaced())
    column.addView(note, spaced())
    val row = LinearLayout(service)
    row.addView(pieces.button("Empezar", palette.accent, palette.onAccent) { start(field.text.toString(), ::tell) })
    row.addView(pieces.button("Dictar", palette.soft, palette.text) { dictate(field, ::tell) }, beside())
    row.addView(pieces.button("Cerrar", palette.soft, palette.text) { backToBubble() }, beside())
    column.addView(row, spaced())

    // Va arriba para que el teclado no la tape. Con foco, porque aquí sí se escribe.
    val width = service.resources.displayMetrics.widthPixels - pieces.dp(24)
    val params = params(width, LayoutParams.WRAP_CONTENT, LayoutParams.FLAG_NOT_TOUCH_MODAL)
    params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
    params.y = pieces.dp(40)
    params.softInputMode = LayoutParams.SOFT_INPUT_ADJUST_NOTHING
    windows.addView(column, params)
    pieces.appear(column, fromY = -12)
    panel = column
  }

  private fun start(task: String, tell: (String?) -> Unit) {
    if (task.isBlank()) return tell("Escribe o dicta qué quieres que haga.")
    try {
      onStart(task)
    } catch (error: IllegalStateException) {
      return tell(error.message)
    }
    closePanel()
  }

  private fun dictate(field: TextView, tell: (String?) -> Unit) {
    if (service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      return tell("Falta el permiso del micrófono. Abre Ddive y toca Dictar una vez.")
    }
    tell("Te escucho…")
    // No empieza sola: primero ves lo que entendió.
    listener.listen(
      store.language,
      onPartial = { field.text = it },
      onText = {
        field.text = it
        tell(null)
      },
      onError = { tell(it) }
    )
  }

  private fun backToBubble() {
    closePanel()
    addBubble()
  }

  private fun closePanel() {
    listener.cancel()
    panel?.animate()?.cancel()
    panel?.let(windows::removeView)
    panel = null
  }

  private fun params(width: Int, height: Int, flags: Int) = LayoutParams(
    width, height, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT
  )

  private fun spaced() =
    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      .apply { setMargins(0, pieces.dp(12), 0, 0) }

  private fun beside() =
    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      .apply { setMargins(pieces.dp(8), 0, 0, 0) }

  /** La tarjeta. Se cierra al ir atrás. `inner` le da acceso a lo de Launcher. */
  private inner class Panel : LinearLayout(service) {
    override fun onAttachedToWindow() {
      super.onAttachedToWindow()
      // Desde Android 13 el gesto de ir atrás llega por aquí; antes, como una tecla.
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        findOnBackInvokedDispatcher()
          ?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { backToBubble() }
      }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
      if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
      if (event.action == KeyEvent.ACTION_UP && panel != null) backToBubble()
      return true
    }
  }

  private companion object {
    const val POSITION = "button_position"
  }
}
