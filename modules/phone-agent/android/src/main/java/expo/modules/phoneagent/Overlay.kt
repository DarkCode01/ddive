package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Lo que se ve encima de las otras apps: la barra con el botón Parar y las preguntas.
 * Las vistas de Android solo se tocan desde el hilo principal, por eso todo pasa por `main.post`.
 */
class Overlay(private val service: AccessibilityService, private val onStop: () -> Unit) {
  private val main = Handler(Looper.getMainLooper())
  private val windows = service.getSystemService(WindowManager::class.java)
  private var bar: View? = null
  private var barHasStop = false
  private var status: TextView? = null
  private var card: View? = null

  // Aquí llega la respuesta mientras el hilo del agente espera.
  private val answers = ArrayBlockingQueue<Int>(1)

  fun showStatus(text: String) {
    main.post {
      // Si seguía a la vista el resultado anterior, se cambia por una barra nueva.
      main.removeCallbacks(hideLater)
      if (bar == null || !barHasStop) {
        removeAll()
        addBar(withStop = true)
      }
      status?.text = text
    }
  }

  /** Deja el resultado a la vista unos segundos, sin el botón Parar, y luego se quita. */
  fun showResult(text: String) {
    main.post {
      removeAll()
      addBar(withStop = false)
      status?.text = text
      main.postDelayed(hideLater, 6000)
    }
  }

  private val hideLater = Runnable { removeAll() }

  fun hide() {
    main.post { removeAll() }
  }

  private fun removeAll() {
    main.removeCallbacks(hideLater)
    removeCard()
    bar?.let(::remove)
    bar = null
    status = null
  }

  /**
   * Muestra una pregunta y espera. Devuelve la posición de la opción elegida, o null si nadie
   * respondió a tiempo o si `cancelled` se vuelve true. No se llama desde el hilo principal.
   */
  fun ask(
    title: String,
    question: String,
    options: List<String>,
    timeoutSeconds: Int = 60,
    cancelled: () -> Boolean
  ): Int? {
    answers.clear()
    main.post { addCard(title, question, options) }
    try {
      repeat(timeoutSeconds * 5) {
        if (cancelled()) return null
        answers.poll(200, TimeUnit.MILLISECONDS)?.let { return it }
      }
      return null
    } finally {
      main.post { removeCard() }
    }
  }

  private fun addBar(withStop: Boolean) {
    val row = LinearLayout(service).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      background = box("#111827", radius = 28)
      setPadding(dp(16), dp(if (withStop) 6 else 14), dp(if (withStop) 6 else 16), dp(if (withStop) 6 else 14))
    }
    val label = text("", "#FFFFFF", 14f).apply {
      maxLines = if (withStop) 2 else 5
      ellipsize = TextUtils.TruncateAt.END
    }
    row.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    if (withStop) row.addView(button("Parar", "#DC2626", "#FFFFFF") { onStop() })
    windows.addView(row, params(Gravity.TOP, margin = 40))
    bar = row
    barHasStop = withStop
    status = label
  }

  private fun addCard(title: String, question: String, options: List<String>) {
    removeCard()
    val column = LinearLayout(service).apply {
      orientation = LinearLayout.VERTICAL
      background = box("#FFFFFF", radius = 20, border = "#D4D4D4")
      setPadding(dp(20), dp(20), dp(20), dp(12))
    }
    column.addView(text(title, "#111111", 18f, bold = true))
    column.addView(text(question, "#111111", 16f).apply { setPadding(0, dp(8), 0, dp(12)) })
    options.forEachIndexed { index, option ->
      val first = index == 0
      val view = button(option, if (first) "#1D4ED8" else "#F5F5F5", if (first) "#FFFFFF" else "#111111") {
        answers.offer(index)
      }
      val size = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      size.setMargins(0, 0, 0, dp(8))
      column.addView(view, size)
    }
    windows.addView(column, params(Gravity.BOTTOM, margin = 48))
    card = column
  }

  private fun removeCard() {
    card?.let(::remove)
    card = null
  }

  private fun remove(view: View) {
    try {
      windows.removeView(view)
    } catch (_: IllegalArgumentException) {
      // Android ya la quitó, por ejemplo al apagar el servicio.
    }
  }

  private fun params(edge: Int, margin: Int) = WindowManager.LayoutParams(
    service.resources.displayMetrics.widthPixels - dp(24),
    WindowManager.LayoutParams.WRAP_CONTENT,
    // Este tipo de ventana es solo para servicios de accesibilidad y no pide otro permiso.
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    // Sin foco, para no quitarle el teclado a la app de abajo. Y la pantalla no se apaga a media tarea.
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
    PixelFormat.TRANSLUCENT
  ).apply {
    gravity = edge or Gravity.CENTER_HORIZONTAL
    y = dp(margin)
  }

  private fun text(content: String, color: String, size: Float, bold: Boolean = false) = TextView(service).apply {
    text = content
    textSize = size
    setTextColor(Color.parseColor(color))
    if (bold) setTypeface(Typeface.DEFAULT_BOLD, Typeface.BOLD)
  }

  private fun button(content: String, background: String, color: String, onClick: () -> Unit) =
    text(content, color, 16f, bold = true).apply {
      gravity = Gravity.CENTER
      setBackground(box(background, radius = 24))
      setPadding(dp(20), dp(12), dp(20), dp(12))
      // Ignora el toque si otra app dibujó algo encima para engañarte.
      filterTouchesWhenObscured = true
      setOnClickListener { onClick() }
    }

  private fun box(color: String, radius: Int, border: String? = null) = GradientDrawable().apply {
    setColor(Color.parseColor(color))
    cornerRadius = dp(radius).toFloat()
    if (border != null) setStroke(dp(1), Color.parseColor(border))
  }

  private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).toInt()
}
