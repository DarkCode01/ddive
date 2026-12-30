package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** Una respuesta posible. `look` dice cómo se ve el botón. */
class Option(val text: String, val look: Look = Look.PLAIN) {
  enum class Look { MAIN, PLAIN, DANGER }
}

/** Lo que muestra una tarjeta. */
class Card(
  val title: String,
  val options: List<Option>,
  val detail: String? = null,
  /** El mensaje que va a salir. Se muestra en grande. */
  val message: String? = null,
  /** Un dibujo de advertencia. */
  val icon: Int? = null,
  /** Si no haces nada en estos segundos, vale la opción principal. */
  val countdown: Int? = null
)

/**
 * Lo que se ve encima de las otras apps mientras trabaja: la barra con el botón Parar, la gota y las preguntas.
 * Las vistas de Android solo se tocan desde el hilo principal, por eso todo pasa por `main.post`.
 */
class Overlay(private val service: AccessibilityService, private val events: Events) {
  /** Lo que puedes hacer desde la barra. */
  interface Events {
    fun onStop()

    /** Tocaste la barra para decirle algo. */
    fun onSteer()

    /** Alguien tocó la pantalla fuera de la barra. Puede ser un gesto del propio agente. */
    fun onScreenTouched()
  }

  private val main = Handler(Looper.getMainLooper())
  private val windows = service.getSystemService(WindowManager::class.java)
  private val pieces = Pieces(service)
  private val pointer = Pointer(service, pieces)
  private var scrim: View? = null
  private var bar: View? = null
  private var barIsResult = false
  private var barMove: ValueAnimator? = null
  private var room: Room? = null
  private var status: TextView? = null
  private var hint: View? = null
  private var statusText = ""
  private var card: View? = null
  private var countText: TextView? = null
  private var water: Water? = null

  // Aquí llega la respuesta mientras el hilo del agente espera.
  private val answers = ArrayBlockingQueue<Int>(1)

  fun showStatus(text: String) {
    main.post {
      // Si seguía a la vista el resultado anterior, se cambia por una barra nueva.
      main.removeCallbacks(hideLater)
      if (bar == null || barIsResult) {
        removeAll()
        addScrim()
        addTaskBar(text)
      } else {
        changeStatus(text)
      }
    }
  }

  /** Dice qué espacio hay ahora, y la barra se aparta si estorba. */
  fun arrange(newRoom: Room) {
    main.post {
      room = newRoom
      moveBar()
    }
  }

  /** Quita la barra de la vista mientras está abierta la tarjeta de corregir, que tiene su propio Parar. */
  fun coverBar(covered: Boolean) {
    main.post { bar?.visibility = if (covered) View.INVISIBLE else View.VISIBLE }
  }

  /**
   * Hace un gesto del agente que empieza en ese punto. Si ahí está la barra, la vuelve transparente a los toques
   * mientras dura: si no, el agente tocaría su propia barra en vez de la app. No se llama desde el hilo principal.
   */
  fun <T> underBar(x: Int, y: Int, gesture: () -> T): T {
    val covered = CompletableFuture<Boolean>()
    main.post { covered.complete(placeOfBar()?.contains(x, y) == true && barTakesTouches(false)) }
    if (!covered.get()) return gesture()
    // Android tarda un par de cuadros en aplicarlo.
    Thread.sleep(100)
    try {
      return gesture()
    } finally {
      main.post { barTakesTouches(true) }
    }
  }

  /** Dónde está la barra, o null si no hay. Se llama desde el hilo principal. */
  internal fun placeOfBar(): Bounds? {
    val view = bar ?: return null
    val corner = IntArray(2).also(view::getLocationOnScreen)
    return Bounds(corner[0], corner[1], corner[0] + view.width, corner[1] + view.height)
  }

  /** false si ya no hay barra. */
  private fun barTakesTouches(takes: Boolean): Boolean {
    val view = bar ?: return false
    val params = view.layoutParams as LayoutParams
    params.flags =
      if (takes) params.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv() else params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
    windows.updateViewLayout(view, params)
    return true
  }

  /** Cambia el texto con un fundido corto, para que no salte. */
  private fun changeStatus(text: String) {
    if (text == statusText) return
    statusText = text
    val label = status ?: return
    label.animate().alpha(0f).setDuration(110).withEndAction {
      write(label, statusText)
      label.animate().alpha(1f).setDuration(160)
    }
  }

  /** Un paso largo se escribe más chico y sin la ayuda de abajo, para que la barra no crezca. */
  private fun write(label: TextView, text: String) {
    val short = text.length <= 20
    label.text = text
    label.textSize = if (short) 19f else 16f
    hint?.visibility = if (short) View.VISIBLE else View.GONE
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

  /** Mueve la gota hasta el centro de `place` y espera a que llegue. No se llama desde el hilo principal. */
  fun pointAt(place: Bounds, durationMs: Long) {
    main.post { pointer.moveTo(place.centerX, place.centerY, durationMs) }
    Thread.sleep(durationMs + 40)
  }

  private fun removeAll() {
    main.removeCallbacks(hideLater)
    removeCard()
    pointer.remove()
    barMove?.cancel()
    bar?.let(pieces::remove)
    scrim?.let(pieces::remove)
    bar = null
    scrim = null
    status = null
    hint = null
  }

  /**
   * Muestra una tarjeta y espera. Devuelve la posición de la opción elegida, o null si nadie respondió a tiempo
   * o si `cancelled` se vuelve true. No se llama desde el hilo principal.
   *
   * Tocar fuera de una tarjeta con cuenta atrás la detiene, y entonces espera a que elijas.
   */
  fun ask(question: Card, cancelled: () -> Boolean): Int? {
    answers.clear()
    main.post { addCard(question) }
    val seconds = question.countdown ?: 60
    try {
      repeat(seconds * 5) { fifth ->
        if (question.countdown != null && fifth % 5 == 0) main.post { countText?.text = "Sale en ${seconds - fifth / 5}" }
        if (cancelled()) return null
        val answer = answers.poll(200, TimeUnit.MILLISECONDS) ?: return@repeat
        if (answer != HOLD) return answer
        main.post {
          water?.hold()
          countText?.text = "Tú decides"
        }
        return waitForAnswer(cancelled)
      }
      if (question.countdown == null || cancelled()) return null
      return question.options.indexOfFirst { it.look == Option.Look.MAIN }
    } finally {
      main.post { removeCard() }
    }
  }

  /** Espera un minuto más, ya sin cuenta atrás. */
  private fun waitForAnswer(cancelled: () -> Boolean): Int? {
    repeat(300) {
      if (cancelled()) return null
      answers.poll(200, TimeUnit.MILLISECONDS)?.let { if (it != HOLD) return it }
    }
    return null
  }

  /**
   * Oscurece la app cuando hay una pregunta. Se pone antes que la barra para quedar debajo de ella:
   * así Parar se ve siempre igual. Deja pasar los toques.
   */
  private fun addScrim() {
    val view = View(service)
    view.setBackgroundColor(pieces.palette.scrim)
    view.visibility = View.INVISIBLE
    val flags = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_LAYOUT_NO_LIMITS
    windows.addView(view, pieces.window(Pieces.MATCH, Pieces.MATCH, flags))
    scrim = view
  }

  private fun dim(on: Boolean) {
    val view = scrim ?: return
    view.animate().cancel()
    if (on) {
      view.alpha = 0f
      view.visibility = View.VISIBLE
      view.animate().alpha(1f).setDuration(200)
    } else {
      view.visibility = View.INVISIBLE
    }
  }

  private fun addTaskBar(text: String) {
    val palette = pieces.palette
    val row = pieces.row()
    row.background = pieces.box(palette.sea, radius = 40)
    row.minimumHeight = pieces.dp(80)
    row.setPadding(pieces.dp(18), pieces.dp(12), pieces.dp(12), pieces.dp(12))

    val mark = Mark(service, palette.onSea)
    row.addView(mark, LinearLayout.LayoutParams(pieces.dp(36), pieces.dp(36)))
    val words = pieces.column()
    val label = pieces.text("", palette.onSea, 19f, Weight.BOLD).apply {
      maxLines = 2
      ellipsize = TextUtils.TruncateAt.END
    }
    val help = pieces.text("Toca para corregir", palette.foam, 15f)
    words.addView(label)
    words.addView(help, pieces.full(above = 3))
    row.addView(words, pieces.stretched(before = 12))
    val stop = LinearLayout.LayoutParams(Pieces.WRAP, Pieces.WRAP).apply { marginStart = pieces.dp(8) }
    row.addView(pieces.stopButton(56) { events.onStop() }, stop)

    row.setOnClickListener { events.onSteer() }
    row.contentDescription = "Tocar para decirle algo a Ddive"
    row.setOnTouchListener { _, event ->
      // Tocar una pregunta no es tocar la app.
      if (event.actionMasked == MotionEvent.ACTION_OUTSIDE && card == null) events.onScreenTouched()
      false
    }
    hint = help
    status = label
    statusText = text
    write(label, text)
    putBar(row, LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, isResult = false)
    pieces.pulse(mark)
  }

  private fun addResultBar(text: String, good: Boolean) {
    val palette = pieces.palette
    val row = pieces.row()
    row.background = pieces.box(palette.sea, radius = 36)
    row.minimumHeight = pieces.dp(72)
    row.setPadding(pieces.dp(18), pieces.dp(16), pieces.dp(24), pieces.dp(16))
    val circle = FrameLayout(service)
    circle.background = pieces.box(if (good) palette.foam else palette.tint, radius = 18)
    circle.addView(
      pieces.icon(if (good) R.drawable.ddive_check else R.drawable.ddive_alert, if (good) palette.onFoam else palette.onTint),
      FrameLayout.LayoutParams(pieces.dp(22), pieces.dp(22), Gravity.CENTER)
    )
    row.addView(circle, LinearLayout.LayoutParams(pieces.dp(36), pieces.dp(36)))
    val label = pieces.text(text, palette.onSea, 17f, Weight.MEDIUM)
    label.maxLines = 6
    label.ellipsize = TextUtils.TruncateAt.END
    row.addView(label, pieces.stretched(before = 14))
    row.setOnClickListener { removeAll() }
    putBar(row, flags = 0, isResult = true)
  }

  private fun putBar(row: View, flags: Int, isResult: Boolean) {
    val width = pieces.screenWidth - 2 * pieces.dp(MARGIN)
    row.measure(
      View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    )
    // Sin foco, para no quitarle el teclado a la app de abajo. Y la pantalla no se apaga a media tarea.
    val params = pieces.window(
      width, Pieces.WRAP, flags or LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_KEEP_SCREEN_ON
    )
    params.x = pieces.dp(MARGIN)
    bar = row
    barIsResult = isResult
    params.y = placeFor(row)
    windows.addView(row, params)
    pieces.appear(row, fromY = 16)
    // La altura final puede cambiar con el texto.
    row.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
      if (bottom - top != oldBottom - oldTop) main.post { moveBar() }
    }
  }

  private fun placeFor(view: View): Int {
    val height = if (view.height > 0) view.height else view.measuredHeight
    val edges = pieces.edges()
    val question = card
    // Con una pregunta abierta, la barra queda justo encima de ella.
    if (question != null) {
      return maxOf(edges.top, edges.bottom - pieces.dp(CARD_BOTTOM) - question.height - pieces.dp(MARGIN) - height)
    }
    return placeBar(room ?: edges, height, rest = pieces.dp(REST), gap = pieces.dp(MARGIN))
  }

  private fun moveBar() {
    val view = bar ?: return
    val params = view.layoutParams as? LayoutParams ?: return
    val y = placeFor(view)
    barMove?.cancel()
    if (y != params.y) barMove = pieces.slide(view, params, y)
  }

  private fun addCard(question: Card) {
    removeCard()
    val palette = pieces.palette
    val frame = FrameLayout(service)
    frame.background = pieces.box(palette.card, radius = 40)
    frame.clipToOutline = true
    if (question.countdown != null) {
      val view = Water(service, palette.level)
      frame.addView(view, FrameLayout.LayoutParams(Pieces.MATCH, pieces.dp(246), Gravity.BOTTOM))
      frame.minimumHeight = pieces.dp(340)
      water = view
      view.rise(question.countdown * 1000L)
    }
    val column = if (question.message != null) messageColumn(question, palette) else questionColumn(question, palette)
    column.addView(answersFor(question.options, palette), pieces.full(above = 24))
    // Los botones van abajo aunque sobre espacio.
    column.minimumHeight = frame.minimumHeight
    frame.addView(column, FrameLayout.LayoutParams(Pieces.MATCH, Pieces.WRAP))

    val width = pieces.screenWidth - 2 * pieces.dp(MARGIN)
    val outside = if (question.countdown != null) LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0
    val params = pieces.window(
      width, Pieces.WRAP, LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_KEEP_SCREEN_ON or outside,
      Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
    )
    params.y = pieces.screenHeight - pieces.edges().bottom + pieces.dp(CARD_BOTTOM)
    if (question.countdown != null) {
      frame.setOnTouchListener { _, event ->
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) answers.offer(HOLD)
        false
      }
    }
    card = frame
    dim(true)
    windows.addView(frame, params)
    pieces.appear(frame, fromY = 24)
    frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> main.post { moveBar() } }
  }

  /** A quién va, cuánto falta y el mensaje en grande. */
  private fun messageColumn(question: Card, palette: Palette): LinearLayout {
    val column = pieces.column(24, 28, 24, 22)
    val top = pieces.row()
    top.addView(pieces.text(question.title, palette.ink, 19f, Weight.BOLD), pieces.stretched())
    if (question.countdown != null) {
      val count = pieces.text("Sale en ${question.countdown}", palette.ink, 19f, Weight.BOLD)
      top.addView(count, LinearLayout.LayoutParams(Pieces.WRAP, Pieces.WRAP).apply { marginStart = pieces.dp(12) })
      countText = count
    }
    column.addView(top, pieces.full())
    if (question.detail != null) column.addView(pieces.text(question.detail, palette.quiet, 17f), pieces.full(above = 8))
    val message = question.message.orEmpty()
    val size = if (message.length <= 24) 35f else if (message.length <= 80) 27f else 19f
    // Crece para empujar los botones hacia abajo.
    column.addView(pieces.text(message, palette.ink, size, Weight.BOLD), LinearLayout.LayoutParams(Pieces.MATCH, Pieces.WRAP, 1f).apply {
      topMargin = pieces.dp(22)
    })
    return column
  }

  private fun questionColumn(question: Card, palette: Palette): LinearLayout {
    val column = pieces.column(24, 26, 24, 22)
    if (question.icon != null) {
      val circle = FrameLayout(service)
      circle.background = pieces.box(palette.tint, radius = 32)
      circle.addView(
        pieces.icon(question.icon, palette.onTint), FrameLayout.LayoutParams(pieces.dp(30), pieces.dp(30), Gravity.CENTER)
      )
      column.addView(circle, LinearLayout.LayoutParams(pieces.dp(64), pieces.dp(64)).apply { bottomMargin = pieces.dp(16) })
    }
    val length = question.title.length
    val size = if (length <= 32) 32f else if (length <= 70) 25f else 20f
    column.addView(pieces.text(question.title, palette.ink, size, Weight.BOLD), pieces.full())
    if (question.detail != null) column.addView(pieces.text(question.detail, palette.quiet, 18f), pieces.full(above = 12))
    return column
  }

  /** Dos respuestas cortas van lado a lado; si no, una debajo de otra. */
  private fun answersFor(options: List<Option>, palette: Palette): View {
    val side = options.size == 2 && options.all { it.text.length <= 13 }
    val group = if (side) pieces.row() else pieces.column()
    options.forEachIndexed { index, option ->
      val button = when (option.look) {
        Option.Look.MAIN -> pieces.pill(option.text, palette.sea, palette.onSea) { answers.offer(index) }
        Option.Look.DANGER -> pieces.pill(option.text, palette.stop, palette.onStop) { answers.offer(index) }
        Option.Look.PLAIN ->
          pieces.pill(option.text, palette.background, palette.ink, border = palette.ink) { answers.offer(index) }
      }
      val gap = if (index == 0) 0 else 12
      group.addView(button, if (side) pieces.stretched(before = gap) else pieces.full(above = gap))
    }
    return group
  }

  private fun removeCard() {
    val leaving = card ?: return
    pieces.remove(leaving)
    card = null
    countText = null
    water = null
    dim(false)
    moveBar()
  }

  private companion object {
    /** No es una opción: quiere decir que tocaste fuera de la tarjeta. */
    const val HOLD = -1

    /** Medidas en dp: a los lados y entre piezas, bajo una tarjeta, y bajo la barra cuando nada estorba. */
    const val MARGIN = 12
    const val CARD_BOTTOM = 16
    const val REST = 72
  }
}
