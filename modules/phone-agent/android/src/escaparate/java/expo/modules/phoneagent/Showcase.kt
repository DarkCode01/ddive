package expo.modules.phoneagent

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * El escaparate: muestra cada pantalla de Ddive en un emulador para poder fotografiarla, y corre una tarea entera
 * con un modelo de mentira. Se maneja con `adb shell am broadcast`. No existe en la app que se instala.
 */
class Showcase : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val store = Store(context)
    val value = intent.getStringExtra("value").orEmpty()
    when (val what = intent.getStringExtra("do")) {
      "set" -> store.set(intent.getStringExtra("name")!!, value.ifEmpty { null })
      "key" -> KeyVault(context).save(value)
      else -> {
        val service = AgentService.instance ?: return say("el servicio no está conectado")
        show(what, value, service)
      }
    }
  }

  private fun show(what: String?, value: String, service: AgentService) {
    val send = Send("chat", listOf("Ana"), value.ifEmpty { "Llego en 10 minutos" })
    when (what) {
      "read" -> thread { say(service.read()?.asText() ?: "nada") }
      "button" -> service.refreshButton()
      "bar" -> service.begin(value)
      "end" -> service.end()
      "good" -> service.overlay.showResult(value, good = true)
      "bad" -> service.overlay.showResult(value, good = false)
      "review" -> thread { say("review ${service.reviewSend(send)}") }
      "send" -> thread { say("send ${service.confirmSend(send, warning = null)}") }
      "confirm" -> thread { say("confirm ${service.confirm(value, "puede borrar, publicar, llamar o aceptar algo")}") }
      "permission" -> thread { say("permission ${service.askPermission(value, "no sé con certeza qué hace")}") }
      "choose" -> thread { say("choose ${service.choose("¿A cuál Ana le escribo?", listOf("Ana Pérez", "Ana del trabajo"))}") }
      "steer" -> {
        service.overlay.coverBar(true)
        service.launcher.steer({ say("cambio: $it") }, { say("parar") }) { service.overlay.coverBar(false) }
      }
      "tap" -> say("tocar $value: ${click(service, value)}")
      "task" -> thread { task(service) }
      else -> say("no conozco $what")
    }
  }

  /** Toca lo que tenga ese nombre, en cualquier ventana. */
  private fun click(service: AgentService, name: String): Boolean {
    fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
      if (node == null) return null
      if (node.text?.toString() == name || node.contentDescription?.toString() == name) return node
      return (0 until node.childCount).firstNotNullOfOrNull { find(node.getChild(it)) }
    }
    var node = service.windows.firstNotNullOfOrNull { find(it.root) } ?: return false
    while (!node.isClickable) node = node.parent ?: return false
    return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
  }

  /** La tarea de los dibujos, de principio a fin, con los frenos y la barra de verdad. */
  private fun task(service: AgentService) {
    val main = Handler(Looper.getMainLooper())
    var running = true
    var covered = 0
    var looks = 0
    val watch = object : Runnable {
      override fun run() {
        val bar = service.overlay.placeOfBar()
        if (bar != null && !bar.isEmpty) {
          looks++
          val keyboard = service.reader.keyboardTop() ?: Int.MAX_VALUE
          val over = service.writingRow.filter { it.top < bar.bottom && it.bottom > bar.top }
          if (over.isNotEmpty() || bar.bottom > keyboard) {
            covered++
            say("la barra $bar tapa $over, teclado en $keyboard")
          }
        }
        if (running) main.postDelayed(this, 100)
      }
    }
    service.begin("Empezando")
    main.postDelayed(watch, 1500)
    val brain = object : Brain {
      override fun messagesIn(words: String) = Dictated(listOf(Message("Ana", "llego en 10 minutos")), 0.0)

      override fun next(turn: Turn): Decision {
        Thread.sleep(700)
        val elements = turn.screen?.elements.orEmpty()
        val field = elements.firstOrNull { it.role == Role.FIELD }
        val button = elements.firstOrNull { it.label == "Enviar" }
        val call = when {
          FakeChat.sent > 0 -> Call("done", JSONObject().put("success", true).put("summary", "Le escribí a Ana que llegas en 10 minutos."))
          field == null || button == null -> Call("wait", JSONObject().put("seconds", 1))
          field.value.isNullOrEmpty() -> Call("type", JSONObject().put("id", field.id).put("text", "llego en 10 minutos"))
          else -> Call("tap", JSONObject().put("id", button.id))
        }
        return Decision(listOf(call), 0.0)
      }
    }
    val gate = Gate("otra.app", setOf(service.packageName))
    val loop = AgentLoop(service, service, brain, gate, emptyList(), log = { say("paso: ${it.what} -> ${it.result}") }) {
      service.overlay.showStatus(it)
    }
    val outcome = loop.run("Dile a Ana que llego en 10 minutos")
    running = false
    service.overlay.showResult(outcome.message, outcome.status == Status.DONE)
    say("TAREA ${outcome.status} pasos=${outcome.steps} enviados=${FakeChat.sent} miradas=$looks tapada=$covered")
  }

  private fun say(text: String) {
    Log.i("Escaparate", text)
  }
}

/** Un chat de mentira, para tener debajo un campo, un botón de enviar y un teclado de verdad. */
class FakeChat : Activity() {
  private lateinit var bubbles: LinearLayout
  private lateinit var field: EditText

  override fun onCreate(state: Bundle?) {
    super.onCreate(state)
    sent = 0
    actionBar?.hide()
    val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val dp = resources.displayMetrics.density
    val ink = Color.parseColor(if (night) "#EDEDF0" else "#1E1E22")
    bubbles = column()
    val title = text("Ana", ink, 20f)
    title.setPadding((20 * dp).toInt(), (12 * dp).toInt(), 0, (12 * dp).toInt())
    field = EditText(this).apply { hint = "Mensaje" }
    val send = Button(this).apply {
      text = "Enviar"
      setOnClickListener { send() }
    }
    val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    row.addView(field, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    row.addView(send)
    val page = column()
    page.setBackgroundColor(Color.parseColor(if (night) "#141416" else "#FCFCFC"))
    page.addView(title)
    page.addView(bubbles, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    page.addView(row)
    page.setOnApplyWindowInsetsListener { view, insets ->
      val space = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
      view.setPadding(0, space.top, 0, space.bottom)
      insets
    }
    listOf("Ya pedí la mesa", "¡Qué bien! Voy saliendo", "¿A qué hora llegas?").forEach { add(it, ink) }
    setContentView(page)
  }

  private fun send() {
    if (field.text.isEmpty()) return
    sent++
    add(field.text.toString(), field.currentTextColor)
    field.setText("")
  }

  private fun add(words: String, ink: Int) {
    val dp = resources.displayMetrics.density
    bubbles.addView(text(words, ink, 16f).apply { setPadding((20 * dp).toInt(), (10 * dp).toInt(), 0, (10 * dp).toInt()) })
  }

  private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

  private fun text(words: String, ink: Int, size: Float) = TextView(this).apply {
    text = words
    textSize = size
    setTextColor(ink)
  }

  companion object {
    @Volatile
    var sent = 0
  }
}
