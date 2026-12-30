package expo.modules.phoneagent

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.pm.PackageManager
import android.graphics.Color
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
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import kotlin.math.abs

/**
 * El botón flotante, y la tarjeta para hablar o escribir encima de cualquier app: una tarea nueva,
 * o un cambio a la que está en curso. `onStart` empieza la tarea, y lanza un error si no se puede.
 */
class Launcher(private val service: AccessibilityService, private val onStart: (String) -> Unit) {
  private val main = Handler(Looper.getMainLooper())
  private val windows = service.getSystemService(WindowManager::class.java)
  private val store = Store(service)
  private val pieces = Pieces(service)
  private val listener = Listener(service)
  private var bubble: View? = null
  private var panel: Panel? = null
  private var panelMove: ValueAnimator? = null
  /** Dónde empieza el teclado, o null si está cerrado. */
  private var keyboardTop: Int? = null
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
    val size = pieces.dp(SIZE)
    val palette = pieces.palette
    val view = pieces.round(
      R.drawable.ddive_mic, SIZE, iconSize = 32, palette.sea, palette.onSea, border = palette.foam, "Dar una tarea a Ddive"
    )
    val params = pieces.window(size, size, LayoutParams.FLAG_NOT_FOCUSABLE)
    val saved = store.get(POSITION)?.split(",")?.mapNotNull { it.toIntOrNull() }.orEmpty()
    val edge = pieces.dp(MARGIN)
    val right = pieces.screenWidth - size - edge
    params.x = if ((saved.getOrNull(0) ?: right) < right / 2) edge else right
    params.y = bubbleTop()
    view.setOnClickListener { openPanel(newTask) }
    dragWith(view, params)
    windows.addView(view, params)
    bubble = view
    view.scaleX = 0.5f
    view.scaleY = 0.5f
    view.alpha = 0f
    view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).setInterpolator(DecelerateInterpolator(2f))
  }

  /** A qué altura va el botón: donde lo dejaste, o más arriba si ahí está el teclado. */
  private fun bubbleTop(): Int {
    val size = pieces.dp(SIZE)
    // Al principio va abajo, a mano del pulgar y sin tapar lo que se escribe.
    val room = size + pieces.dp(84)
    val home = store.get(POSITION)?.split(",")?.getOrNull(1)?.toIntOrNull() ?: (pieces.edges().bottom - room)
    return minOf(home, keyboardTop?.let { it - room } ?: home).coerceIn(lanes(size))
  }

  /** Las alturas en que puede quedar el botón, sin meterse bajo las barras de Android. */
  private fun lanes(size: Int): IntRange = pieces.edges().let { it.top..maxOf(it.top, it.bottom - size) }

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
            params.x = (startX + dx).coerceIn(0, maxOf(0, pieces.screenWidth - view.width))
            params.y = (startY + dy).coerceIn(lanes(view.height))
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
    val edge = pieces.dp(MARGIN)
    val right = pieces.screenWidth - view.width - edge
    val target = if (params.x < right / 2) edge else right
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

  /**
   * Abre la tarjeta para cambiar algo de la tarea en curso, con su propio Parar.
   * `onClosed` se llama siempre, se cierre como se cierre.
   */
  fun steer(onChange: (String) -> Unit, onStop: () -> Unit, onClosed: () -> Unit) {
    main.post {
      closePanel()
      openPanel(Question("¿Qué cambio?", "Mejor mándaselo a Luis", "Decirle", "Seguir igual", onChange, onStop, onClosed))
    }
  }

  /** Quita la tarjeta de cambiar algo, si está abierta. */
  fun stopSteering() {
    main.post { if (panel?.question?.onClosed != null) backToBubble() }
  }

  /** El teclado se abrió, cambió de tamaño o se cerró: la tarjeta queda justo encima. */
  fun keyboardAt(top: Int?) {
    main.post {
      if (top == keyboardTop) return@post
      keyboardTop = top
      bubble?.let { pieces.slide(it, it.layoutParams as LayoutParams, bubbleTop()) }
      val view = panel ?: return@post
      val params = view.layoutParams as? LayoutParams ?: return@post
      panelMove?.cancel()
      panelMove = pieces.slide(view, params, underPanel())
      view.fitBottom()
    }
  }

  private fun underPanel(): Int = keyboardTop?.let { pieces.screenHeight - it } ?: 0

  class Question(
    val title: String,
    val hint: String,
    val button: String,
    val close: String,
    val submit: (String) -> Unit,
    /** Estas dos solo las tiene la tarjeta de cambiar algo. */
    val onStop: (() -> Unit)? = null,
    val onClosed: (() -> Unit)? = null
  )

  private val newTask =
    Question("¿Qué hago por ti?", "Pon una alarma para mañana a las 7", "Empezar", "Cerrar", onStart)

  private fun openPanel(question: Question) {
    if (panel != null) return
    bubble?.let(pieces::remove)
    bubble = null
    val view = Panel(question)
    // Con foco, porque aquí sí se escribe. El teclado no la mueve: eso lo hace `keyboardAt`.
    val params = pieces.window(
      Pieces.MATCH, Pieces.WRAP, LayoutParams.FLAG_NOT_TOUCH_MODAL, Gravity.BOTTOM or Gravity.START
    )
    params.softInputMode = LayoutParams.SOFT_INPUT_ADJUST_NOTHING
    params.y = underPanel()
    panel = view
    // Una tarea nueva empieza hablando; una corrección, con el campo a la vista.
    if (question.onStop == null) view.talk() else view.write("")
    view.fitBottom()
    windows.addView(view, params)
    pieces.appear(view, fromY = 24)
  }

  private fun backToBubble() {
    if (panel == null) return
    closePanel()
    if (wanted) addBubble()
  }

  private fun closePanel() {
    listener.cancel()
    panelMove?.cancel()
    val closing = panel ?: return
    pieces.remove(closing)
    panel = null
    closing.question.onClosed?.invoke()
  }

  /** La tarjeta. Se cierra al ir atrás. `inner` le da acceso a lo de Launcher. */
  private inner class Panel(val question: Question) : LinearLayout(service) {
    private val palette = pieces.palette
    private val keyboards = service.getSystemService(InputMethodManager::class.java)
    private var field: EditText? = null
    private var note: TextView? = null

    init {
      orientation = VERTICAL
      gravity = Gravity.CENTER_HORIZONTAL
      background = pieces.box(palette.sea, radius = 0).apply {
        val round = pieces.dp(40).toFloat()
        // Solo las esquinas de arriba.
        cornerRadii = floatArrayOf(round, round, round, round, 0f, 0f, 0f, 0f)
      }
    }

    /** Deja libre la barra de navegación, salvo con el teclado abierto, que ya la cubre. */
    fun fitBottom() {
      val below = if (keyboardTop == null) pieces.screenHeight - pieces.edges().bottom else 0
      setPadding(pieces.dp(24), pieces.dp(26), pieces.dp(24), pieces.dp(12) + below)
    }

    /** Lo primero que se ve: un botón grande para hablar, y otro para escribir. */
    fun talk() {
      removeAllViews()
      val title = pieces.text(question.title, palette.onSea, 34f, Weight.BOLD).apply { gravity = Gravity.CENTER }
      addView(title, pieces.full())
      val mic = pieces.round(
        R.drawable.ddive_mic, 124, iconSize = 54, palette.foam, palette.onFoam, border = null, "Hablar"
      )
      addView(mic, LinearLayout.LayoutParams(pieces.dp(124), pieces.dp(124)).apply { topMargin = pieces.dp(22) })
      note = pieces.text("", palette.onSea, 17f).apply {
        gravity = Gravity.CENTER
        visibility = GONE
      }
      addView(note, pieces.full(above = 16))
      val open = pieces.pill(
        "o escríbelo aquí", palette.sea, palette.onSea, height = 56, size = 18f, border = palette.foam
      ) { write("", keyboard = true) }
      addView(open, pieces.full(above = 20))
      addView(closeButton(), pieces.full(above = 6))

      mic.setOnClickListener {
        if (!canListen()) return@setOnClickListener
        val beat = pieces.pulse(mic)
        title.text = "Te escucho…"
        tell(null)
        listener.listen(
          store.language,
          onPartial = {
            title.textSize = 24f
            title.text = it
          },
          // No empieza sola: primero ves lo que entendió.
          onText = { write(it) },
          onError = {
            beat.cancel()
            mic.alpha = 1f
            mic.scaleX = 1f
            mic.scaleY = 1f
            title.textSize = 34f
            title.text = question.title
            tell(it)
          }
        )
      }
    }

    /** Un campo con lo que entendió o lo que escribas, y el botón para mandarlo. */
    fun write(words: String, keyboard: Boolean = false) {
      listener.cancel()
      removeAllViews()
      question.onStop?.let { addView(waiting(it), pieces.full()) }
      val title = pieces.text(question.title, palette.onSea, 36f, Weight.BOLD)
      addView(title, pieces.full(above = if (question.onStop == null) 0 else 16))

      val input = EditText(service).apply {
        hint = question.hint
        textSize = 20f
        typeface = title.typeface
        maxLines = 4
        minHeight = pieces.dp(64)
        setTextColor(palette.onFoam)
        // Más claro que lo escrito, y todavía se lee bien sobre la espuma.
        setHintTextColor(Color.parseColor("#3F6468"))
        background = pieces.box(palette.foam, radius = 24)
        setPadding(pieces.dp(20), pieces.dp(14), pieces.dp(20), pieces.dp(14))
        setText(words)
        setSelection(length())
      }
      field = input
      addView(input, pieces.full(above = 18))
      note = pieces.text("", palette.onSea, 17f).apply { visibility = GONE }
      addView(note, pieces.full(above = 12))

      val row = pieces.row()
      val mic = pieces.round(
        R.drawable.ddive_mic, 64, iconSize = 28, palette.sea, palette.onSea, border = palette.foam, "Dictar"
      )
      mic.setOnClickListener { dictate() }
      row.addView(mic)
      row.addView(
        pieces.pill(question.button, palette.foam, palette.onFoam, size = 21f) { submit() }, pieces.stretched(before = 12)
      )
      addView(row, pieces.full(above = 18))
      addView(closeButton(), pieces.full(above = 6))
      if (keyboard) {
        input.requestFocus()
        // El campo acaba de ponerse: hay que esperar a que Android lo reconozca.
        input.postDelayed({ keyboards.showSoftInput(input, 0) }, 100)
      }
    }

    /** La fila de arriba al corregir: dice que está esperando, y tiene Parar. */
    private fun waiting(onStop: () -> Unit): View {
      val row = pieces.row()
      val mark = Mark(service, palette.onSea)
      row.addView(mark, LinearLayout.LayoutParams(pieces.dp(28), pieces.dp(28)))
      row.addView(pieces.text("Te espero", palette.onSea, 17f), pieces.stretched(before = 10))
      row.addView(pieces.stopButton(48, onStop))
      return row
    }

    private fun closeButton() =
      pieces.pill(question.close, Color.TRANSPARENT, palette.onSea, height = 48, size = 18f) { backToBubble() }

    private fun tell(message: String?) {
      note?.text = message.orEmpty()
      note?.visibility = if (message == null) GONE else VISIBLE
    }

    private fun canListen(): Boolean {
      val granted = service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
      if (!granted) tell("Falta el permiso del micrófono. Abre Ddive y toca el micrófono una vez.")
      return granted
    }

    private fun dictate() {
      if (!canListen()) return
      tell("Te escucho…")
      listener.listen(
        store.language,
        onPartial = ::fill,
        onText = {
          fill(it)
          tell(null)
        },
        onError = { tell(it) }
      )
    }

    private fun fill(words: String) {
      field?.setText(words)
      field?.setSelection(words.length)
    }

    private fun submit() {
      val words = field?.text?.trim()?.toString().orEmpty()
      if (words.isEmpty()) return tell("Escribe o dicta qué quieres.")
      try {
        question.submit(words)
      } catch (error: IllegalStateException) {
        return tell(error.message)
      }
      backToBubble()
    }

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
    /** En dp. */
    const val SIZE = 72
    const val MARGIN = 12
  }
}
