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
import android.widget.EditText
import android.widget.LinearLayout
import android.window.OnBackInvokedDispatcher
import kotlin.math.abs

/**
 * El botón flotante, y la tarjeta para escribir o dictar encima de cualquier app: una tarea nueva,
 * o un cambio a la que está en curso. `onStart` empieza la tarea, y lanza un error si no se puede.
 */
class Launcher(private val service: AccessibilityService, private val onStart: (String) -> Unit) {
  private val main = Handler(Looper.getMainLooper())
  private val windows = service.getSystemService(WindowManager::class.java)
  private val store = Store(service)
  private val pieces = Pieces(service)
  private val listener = Listener(service)
  private var bubble: View? = null
  private var panel: View? = null
  private var panelOnClosed: (() -> Unit)? = null
  /** Si el botón debe estar a la vista cuando no hay una tarjeta abierta. */
  private var wanted = false

  fun show(visible: Boolean) {
    main.post {
      wanted = visible
      if (visible) {
        if (bubble == null && panel == null) addBubble()
      } else {
        closePanel()
        bubble?.let(pieces::remove)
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
    view.setOnClickListener { openPanel(newTask) }
    dragWith(view, params)
    windows.addView(view, params)
    bubble = view
    view.scaleX = 0.5f
    view.scaleY = 0.5f
    view.alpha = 0f
    view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).setInterpolator(DecelerateInterpolator(2f))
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

  /** Abre la tarjeta para cambiar algo de la tarea en curso. `onClosed` se llama siempre, se cierre como se cierre. */
  fun steer(onChange: (String) -> Unit, onClosed: () -> Unit) {
    main.post {
      closePanel()
      openPanel(Question("¿Qué cambio?", "Mejor mándaselo a Luis", "Decirle", onChange, onClosed))
    }
  }

  /** Quita la tarjeta de cambiar algo, si está abierta. */
  fun stopSteering() {
    main.post { if (panelOnClosed != null) backToBubble() }
  }

  private class Question(
    val title: String,
    val hint: String,
    val button: String,
    val submit: (String) -> Unit,
    /** Solo la tiene la tarjeta de cambiar algo. */
    val onClosed: (() -> Unit)? = null
  )

  private val newTask = Question("¿Qué hago?", "Pon una alarma para mañana a las 7", "Empezar", onStart)

  private fun openPanel(question: Question) {
    if (panel != null) return
    bubble?.let(pieces::remove)
    bubble = null
    val palette = pieces.palette

    val field = EditText(service).apply {
      hint = question.hint
      textSize = 16f
      maxLines = 4
      setTextColor(palette.text)
      setHintTextColor(palette.quiet)
      background = pieces.box(palette.soft, radius = 16)
      setPadding(pieces.dp(12), pieces.dp(12), pieces.dp(12), pieces.dp(12))
    }
    val note = pieces.text("", palette.quiet, 14f).apply { visibility = View.GONE }
    fun write(words: String) {
      field.setText(words)
      field.setSelection(field.length())
    }
    fun tell(message: String?) {
      note.text = message.orEmpty()
      note.visibility = if (message == null) View.GONE else View.VISIBLE
    }

    val column = Panel().apply {
      orientation = LinearLayout.VERTICAL
      background = pieces.box(palette.surface, radius = 24, border = palette.line)
      setPadding(pieces.dp(16), pieces.dp(16), pieces.dp(16), pieces.dp(12))
    }
    column.addView(pieces.text(question.title, palette.text, 19f, bold = true))
    column.addView(field, spaced())
    column.addView(note, spaced())
    val row = LinearLayout(service)
    row.addView(pieces.button(question.button, palette.accent, palette.onAccent) {
      submit(question, field.text.toString(), ::tell)
    })
    row.addView(pieces.button("Dictar", palette.soft, palette.text) { dictate(::write, ::tell) }, beside())
    row.addView(pieces.button("Cerrar", palette.soft, palette.text) { backToBubble() }, beside())
    column.addView(row, spaced())

    // Va arriba para que el teclado no la tape. Con foco, porque aquí sí se escribe.
    val width = service.resources.displayMetrics.widthPixels - pieces.dp(24)
    val params = params(width, LayoutParams.WRAP_CONTENT, LayoutParams.FLAG_NOT_TOUCH_MODAL)
    params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
    // Al cambiar algo, debajo de la barra: así Parar sigue a la vista.
    params.y = pieces.dp(if (question.onClosed == null) 40 else 116)
    params.softInputMode = LayoutParams.SOFT_INPUT_ADJUST_NOTHING
    windows.addView(column, params)
    pieces.appear(column, fromY = -12)
    panel = column
    panelOnClosed = question.onClosed
  }

  private fun submit(question: Question, words: String, tell: (String?) -> Unit) {
    if (words.isBlank()) return tell("Escribe o dicta qué quieres.")
    try {
      question.submit(words.trim())
    } catch (error: IllegalStateException) {
      return tell(error.message)
    }
    backToBubble()
  }

  private fun dictate(write: (String) -> Unit, tell: (String?) -> Unit) {
    if (service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      return tell("Falta el permiso del micrófono. Abre Ddive y toca Dictar una vez.")
    }
    tell("Te escucho…")
    // No empieza sola: primero ves lo que entendió.
    listener.listen(
      store.language,
      onPartial = write,
      onText = {
        write(it)
        tell(null)
      },
      onError = { tell(it) }
    )
  }

  private fun backToBubble() {
    if (panel == null) return
    closePanel()
    if (wanted) addBubble()
  }

  private fun closePanel() {
    listener.cancel()
    panel?.let(pieces::remove)
    panel = null
    val onClosed = panelOnClosed
    panelOnClosed = null
    onClosed?.invoke()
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
