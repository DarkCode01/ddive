package expo.modules.phoneagent

import org.json.JSONObject

data class App(val packageName: String, val label: String)

/**
 * Todo lo que el agente puede hacer. `sealed interface` es una unión de TypeScript:
 * `type Action = Tap | Type | ...`, y `when` avisa si se te olvida un caso.
 */
sealed interface Action {
  data class Tap(val id: Int) : Action

  /** Reemplaza lo que haya escrito en el campo. */
  data class Type(val id: Int, val text: String) : Action

  // `data object` es un caso sin datos.
  data object PressEnter : Action

  data class Scroll(val id: Int?, val forward: Boolean) : Action

  data object Back : Action

  data object Home : Action

  data class OpenApp(val app: App) : Action

  data class Wait(val seconds: Int) : Action

  /** Preguntarte algo que solo tú sabes, con botones para responder. */
  data class AskUser(val question: String, val options: List<String>) : Action

  /** Pedir una captura para el próximo turno. */
  data object Look : Action

  /** Tocar un punto, cuando lo que se busca no está en la lista. `what` es lo que el modelo dice que hay ahí. */
  data class TapAt(val x: Int, val y: Int, val what: String) : Action

  data class Done(val success: Boolean, val summary: String) : Action
}

/** El modelo, o la pantalla de depuración, pidió algo que no se entiende. El mensaje se le devuelve. */
class BadAction(message: String) : Exception(message)

/** Pasa de `{"tool": "tap", "id": 3}` a una Action. `apps` son las apps que se pueden abrir. */
fun parseAction(tool: String, args: JSONObject, apps: List<App>): Action = when (tool) {
  "tap" -> Action.Tap(args.id())
  "type" -> Action.Type(args.id(), args.optString("text"))
  "press_enter" -> Action.PressEnter
  "scroll" -> Action.Scroll(
    id = if (args.isNull("id")) null else args.id(),
    forward = when (args.optString("direction", "down")) {
      "down" -> true
      "up" -> false
      else -> throw BadAction("direction debe ser \"down\" o \"up\".")
    }
  )
  "back" -> Action.Back
  "home" -> Action.Home
  "open_app" -> {
    val wanted = plain(args.optString("name"))
    val app = apps.firstOrNull { plain(it.label) == wanted }
      ?: throw BadAction("\"${args.optString("name")}\" no está entre las apps permitidas.")
    Action.OpenApp(app)
  }
  "wait" -> Action.Wait(args.optInt("seconds", 1).coerceIn(1, 5))
  "ask_user" -> {
    val question = args.optString("question").trim()
    if (question.isEmpty()) throw BadAction("Falta la pregunta (question).")
    val given = args.optJSONArray("options")
    val options = (0 until (given?.length() ?: 0)).map { given!!.getString(it) }.filter { it.isNotBlank() }.take(3)
    Action.AskUser(question, if (options.size < 2) listOf("Sí", "No") else options)
  }
  "look" -> Action.Look
  "tap_at" -> {
    if (args.isNull("x") || args.isNull("y")) throw BadAction("Faltan x o y.")
    Action.TapAt(args.optInt("x", -1), args.optInt("y", -1), args.optString("what").trim().take(80))
  }
  "done" -> Action.Done(args.optBoolean("success"), args.optString("summary").trim().ifEmpty { "Sin resumen." })
  else -> throw BadAction("La herramienta \"$tool\" no existe.")
}

// Una función de extensión: agrega `.id()` a JSONObject sin tocar su clase.
private fun JSONObject.id(): Int {
  val id = optInt("id", -1)
  if (id < 1) throw BadAction("Falta el número del elemento (id).")
  return id
}

/** Cómo se le cuenta la acción a una persona. */
fun Action.describe(screen: Screen?): String {
  fun name(id: Int): String {
    val element = screen?.find(id) ?: return "el elemento $id"
    return if (element.label.isEmpty()) "${element.role.word} sin nombre" else "\"${element.label}\""
  }
  return when (this) {
    is Action.Tap -> "Tocar ${name(id)}"
    is Action.Type -> "Escribir \"$text\" en ${name(id)}"
    Action.PressEnter -> "Presionar Enter"
    is Action.Scroll -> if (forward) "Deslizar hacia abajo" else "Deslizar hacia arriba"
    Action.Back -> "Ir atrás"
    Action.Home -> "Ir al inicio"
    is Action.OpenApp -> "Abrir ${app.label}"
    is Action.Wait -> "Esperar $seconds s"
    is Action.AskUser -> "Preguntarte: $question"
    Action.Look -> "Mirar una captura"
    is Action.TapAt -> "Tocar un punto donde el modelo ve \"${what.ifEmpty { "algo" }}\""
    is Action.Done -> "Terminar"
  }
}

/** Lo mismo en la barra, mientras lo hace: corto y en primera persona. */
fun Action.saying(screen: Screen?): String {
  val label = targetId?.let { screen?.find(it)?.label }.orEmpty()
  return when (this) {
    is Action.Tap -> when {
      label.isEmpty() -> "Toco un botón"
      Gate.sends(label) -> "Envío el mensaje"
      else -> "Toco “$label”"
    }
    is Action.Type -> "Escribo el texto"
    Action.PressEnter -> "Presiono Enter"
    is Action.Scroll -> if (forward) "Bajo un poco" else "Subo un poco"
    Action.Back -> "Vuelvo atrás"
    Action.Home -> "Voy al inicio"
    is Action.OpenApp -> "Abro ${app.label}"
    is Action.Wait -> "Espero un momento"
    is Action.AskUser -> "Te pregunto algo"
    Action.Look -> "Miro la pantalla"
    is Action.TapAt -> "Toco “${what.ifEmpty { "un punto" }}”"
    is Action.Done -> "Termino"
  }
}

/** El número del elemento que toca la acción, si toca alguno. */
val Action.targetId: Int?
  get() = when (this) {
    is Action.Tap -> id
    is Action.Type -> id
    is Action.Scroll -> id
    else -> null
  }

/** La misma acción sobre otro número. */
fun Action.withTarget(newId: Int): Action = when (this) {
  is Action.Tap -> copy(id = newId)
  is Action.Type -> copy(id = newId)
  is Action.Scroll -> copy(id = newId)
  else -> this
}

/** Minúsculas y sin acentos, para comparar textos. */
fun plain(text: String): String =
  java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .lowercase()
    .trim()
