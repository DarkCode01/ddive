package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Lo que se ve encima de las otras apps mientras trabaja: la barra con el botón Parar, el puntero y las preguntas.
 * Las vistas de Android solo se tocan desde el hilo principal, por eso todo pasa por `main.post`.
 */
class Overlay(private val service: AccessibilityService, private val events: Events) {
  /** Lo que puedes hacer desde la barra. */
  interface Events {
    fun onStop()

    fun onResume()

    /** Tocaste la barra para decirle algo. */
    fun onSteer()

    /** Alguien tocó la pantalla fuera de la barra. Puede ser un gesto del propio agente. */
    fun onScreenTouched()
  }

  private val main = Handler(Looper.getMainLooper())
  private val windows = service.getSystemService(WindowManager::class.java)
  private val pieces = Pieces(service)
  private val pointer = Pointer(service, pieces)
  private var bar: View? = null
  private var barMode = Mode.RESULT
  private var status: TextView? = null
  private var statusText = ""
  private var card: View? = null
  private var firstButton: TextView? = null

  // Aquí llega la respuesta mientras el hilo del agente espera.
  private val answers = ArrayBlockingQueue<Int>(1)

  fun showStatus(text: String) {
    main.post {
      // Si seguía a la vista el resultado anterior, se cambia por una barra nueva.
      main.removeCallbacks(hideLater)
      if (bar == null || barMode != Mode.WORKING) {
        removeAll()
        addTaskBar(text, Mode.WORKING)
      } else {
        changeStatus(text)
      }
    }
  }

  /** El control lo tienes tú: la barra ofrece seguir. */
  fun showPaused() {
    main.post {
      if (barMode == Mode.PAUSED && bar != null) return@post
      removeAll()
      addTaskBar("En pausa. Tócame para cambiar algo", Mode.PAUSED)
    }
  }

  /** Cambia el texto con un fundido corto, para que no salte. */
  private fun changeStatus(text: String) {
    if (text == statusText) return
    statusText = text
    val label = status ?: return
    label.animate().alpha(0f).setDuration(110).withEndAction {
      label.text = statusText
      label.animate().alpha(1f).setDuration(160)
    }
  }

  /** Deja el resultado a la vista unos segundos, y luego se quita. También se quita al tocarlo. */
  fun showResult(text: String, good: Boolean) {
    main.post {
      removeAll()
      addResultBar(text, good)
      main.postDelayed(hideLater, 7000)
    }
  }

  private val hideLater = Runnable {
    val leaving = bar
    if (leaving == null) removeAll()
    else leaving.animate().alpha(0f).setDuration(200).withEndAction { if (bar === leaving) removeAll() }
  }

  fun hide() {
    main.post { removeAll() }
  }

  /** Mueve el puntero hasta el centro de `place` y espera a que llegue. No se llama desde el hilo principal. */
  fun pointAt(place: Bounds, durationMs: Long) {
    main.post { pointer.moveTo(place.centerX, place.centerY, durationMs) }
    Thread.sleep(durationMs + 40)
  }

  private fun removeAll() {
    main.removeCallbacks(hideLater)
    removeCard()
    pointer.remove()
    bar?.let(pieces::remove)
    bar = null
    status = null
  }

  /**
   * Muestra una pregunta y espera. Devuelve la posición de la opción elegida, o null si nadie
   * respondió a tiempo o si `cancelled` se vuelve true. No se llama desde el hilo principal.
   *
   * Con `countdown`, si no haces nada en ese tiempo vale la primera opción, y tocar la pantalla elige la última.
   */
  fun ask(
    title: String,
    question: String,
    options: List<String>,
    timeoutSeconds: Int = 60,
    countdown: Boolean = false,
    cancelled: () -> Boolean
  ): Int? {
    answers.clear()
    main.post {
      addCard(title, question, options, answerIfTouchedOutside = if (countdown) options.lastIndex else null)
    }
    try {
      repeat(timeoutSeconds * 5) { fifth ->
        if (countdown && fifth % 5 == 0) main.post { firstButton?.text = "${options[0]} (${timeoutSeconds - fifth / 5})" }
        if (cancelled()) return null
        answers.poll(200, TimeUnit.MILLISECONDS)?.let { return it }
      }
      return if (countdown && !cancelled()) 0 else null
    } finally {
      main.post { removeCard() }
    }
  }

  private fun addTaskBar(text: String, mode: Mode) {
    val palette = pieces.palette
    val row = barRow(palette)
    val mark = Mark(service, ring = palette.accent, dot = palette.accent)
    row.addView(mark, LinearLayout.LayoutParams(pieces.dp(22), pieces.dp(22)))
    val label = barLabel(text, palette, lines = 2)
    row.addView(label, stretched())
    if (mode == Mode.PAUSED) {
      val gap = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      gap.setMargins(0, 0, pieces.dp(6), 0)
      row.addView(pieces.button("Seguir", palette.accent, palette.onAccent) { events.onResume() }, gap)
    }
    row.addView(pieces.button("Parar", palette.bad, palette.surface) { events.onStop() })
    row.setOnClickListener { events.onSteer() }
    row.contentDescription = "Tocar para decirle algo a Ddive"
    row.setOnTouchListener { _, event ->
      if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) onOutsideTouch()
      false
    }
    row.setPadding(pieces.dp(16), pieces.dp(6), pieces.dp(6), pieces.dp(6))
    val params = params(Gravity.TOP, margin = 40)
    params.flags = params.flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    windows.addView(row, params)
    pieces.appear(row, fromY = -12)
    if (mode == Mode.WORKING) mark.pulse()
    bar = row
    barMode = mode
    status = label
    statusText = text
  }

  private fun onOutsideTouch() {
    if (card == null) events.onScreenTouched()
  }

  private fun addResultBar(text: String, good: Boolean) {
    val palette = pieces.palette
    val row = barRow(palette)
    val color = if (good) palette.good else palette.bad
    row.addView(Mark(service, ring = color, dot = color), LinearLayout.LayoutParams(pieces.dp(22), pieces.dp(22)))
    row.addView(barLabel(text, palette, lines = 6), stretched())
    row.setPadding(pieces.dp(16), pieces.dp(14), pieces.dp(18), pieces.dp(14))
    row.setOnClickListener { removeAll() }
    windows.addView(row, params(Gravity.TOP, margin = 40))
    pieces.appear(row, fromY = -12)
    bar = row
    barMode = Mode.RESULT
  }

  private fun barRow(palette: Palette) = LinearLayout(service).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    background = pieces.box(palette.surface, radius = 30, border = palette.line)
  }

  private fun barLabel(text: String, palette: Palette, lines: Int) = pieces.text(text, palette.text, 15f).apply {
    maxLines = lines
    ellipsize = TextUtils.TruncateAt.END
    setPadding(pieces.dp(12), 0, pieces.dp(12), 0)
  }

  /** Ocupa el espacio que sobra en la fila, como `flex: 1`. */
  private fun stretched() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

  private fun addCard(title: String, question: String, options: List<String>, answerIfTouchedOutside: Int?) {
    removeCard()
    val palette = pieces.palette
    val column = LinearLayout(service).apply {
      orientation = LinearLayout.VERTICAL
      background = pieces.box(palette.surface, radius = 24, border = palette.line)
      setPadding(pieces.dp(20), pieces.dp(20), pieces.dp(20), pieces.dp(12))
    }
    column.addView(pieces.text(title, palette.text, 19f, bold = true))
    column.addView(pieces.text(question, palette.quiet, 16f).apply { setPadding(0, pieces.dp(6), 0, pieces.dp(16)) })
    options.forEachIndexed { index, option ->
      val first = index == 0
      val view = pieces.button(
        option, if (first) palette.accent else palette.soft, if (first) palette.onAccent else palette.text
      ) { answers.offer(index) }
      if (first) firstButton = view
      val size = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      size.setMargins(0, 0, 0, pieces.dp(8))
      column.addView(view, size)
    }
    val params = params(Gravity.BOTTOM, margin = 48)
    if (answerIfTouchedOutside != null) {
      params.flags = params.flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
      column.setOnTouchListener { _, event ->
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) answers.offer(answerIfTouchedOutside)
        false
      }
    }
    windows.addView(column, params)
    pieces.appear(column, fromY = 16)
    card = column
  }

  private fun removeCard() {
    card?.let(pieces::remove)
    card = null
    firstButton = null
  }

  private enum class Mode { WORKING, PAUSED, RESULT }

  private fun params(edge: Int, margin: Int) = WindowManager.LayoutParams(
    service.resources.displayMetrics.widthPixels - pieces.dp(24),
    WindowManager.LayoutParams.WRAP_CONTENT,
    // Este tipo de ventana es solo para servicios de accesibilidad y no pide otro permiso.
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    // Sin foco, para no quitarle el teclado a la app de abajo. Y la pantalla no se apaga a media tarea.
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
    PixelFormat.TRANSLUCENT
  ).apply {
    gravity = edge or Gravity.CENTER_HORIZONTAL
    y = pieces.dp(margin)
  }
}
