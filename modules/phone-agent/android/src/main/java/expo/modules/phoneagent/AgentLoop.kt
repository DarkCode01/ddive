package expo.modules.phoneagent

import org.json.JSONObject

/** Lo que el modelo recibe en cada paso. No hay más memoria que esta. */
data class Turn(
  val task: String,
  val history: List<String>,
  /** null cuando lo que se ve es de una app que no marcaste: el modelo no recibe su contenido. */
  val screen: Screen?,
  val apps: List<App>,
  /** Si puede pedir una captura con `look`. */
  val canLook: Boolean = false,
  /** La captura, si la hay en este turno. */
  val picture: Picture? = null
)

/** Lo que el modelo pidió. `args` es null si no mandó JSON válido, y `tool` es "" si no llamó a ninguna. */
data class Decision(val tool: String, val args: JSONObject?, val costUsd: Double)

/** Algo falló al hablar con el modelo. El mensaje es para mostrártelo. */
class BrainError(message: String) : Exception(message)

interface Brain {
  fun next(turn: Turn): Decision
}

/** Un paso terminado, como se muestra en la app. */
data class Line(val what: String, val result: String, val ok: Boolean)

enum class Status { DONE, FAILED, STOPPED }

data class Outcome(
  val status: Status,
  val message: String,
  val steps: Int,
  val costUsd: Double,
  val seconds: Double
)

class Limits(val steps: Int = 25, val seconds: Int = 300, val costUsd: Double = 0.50)

/** El ciclo: mirar, preguntar al modelo, revisar los frenos, actuar, y otra vez. */
class AgentLoop(
  private val phone: Phone,
  private val human: Human,
  private val brain: Brain,
  private val gate: Gate,
  private val apps: List<App>,
  private val limits: Limits = Limits(),
  /** Permite capturas. Hace falta que el modelo acepte imágenes. */
  private val canLook: Boolean = false,
  private val clock: () -> Long = System::currentTimeMillis,
  /** Recibe cada paso terminado. */
  private val log: (Line) -> Unit = {},
  /** Recibe lo que está por hacer, para mostrarlo en vivo. */
  private val announce: (String) -> Unit = {}
) {
  private val steps = Steps(phone, gate, human)
  private val history = mutableListOf<String>()
  private val seenBefore = mutableMapOf<String, Int>()
  private var startedAt = 0L
  private var stepCount = 0
  private var costUsd = 0.0
  private var failuresInARow = 0
  private var askedToLook = false

  fun run(task: String): Outcome {
    startedAt = clock()
    while (true) {
      limitReached()?.let { return end(Status.FAILED, it) }
      phone.settle()
      if (human.stopped) return stopped()
      // Mientras una app se abre no hay nada que leer por un momento: eso no es un fallo.
      val seen = phone.readPatiently(human, READ_TRIES)
      if (human.stopped) return stopped()
      if (phone.locked) return end(Status.FAILED, "El teléfono está bloqueado. Desbloquéalo y empieza otra vez.")
      val screen = seen ?: NOTHING

      stepCount++
      val visible = if (gate.canSee(screen)) screen else null
      val picture = visible?.let(::pictureOf)
      val decision = try {
        brain.next(Turn(task, history, visible, apps, canLook, picture))
      } catch (error: BrainError) {
        return if (human.stopped) stopped() else end(Status.FAILED, error.message.orEmpty())
      }
      costUsd += decision.costUsd
      if (human.stopped) return stopped()

      val action = try {
        understand(decision, picture)
      } catch (error: BadAction) {
        remember(decision, "Paso inválido", error.message.orEmpty(), failed = true)
        continue
      }

      if (action is Action.Done) return end(if (action.success) Status.DONE else Status.FAILED, action.summary)
      if (goingInCircles(action, screen)) return end(Status.FAILED, "Me quedé dando vueltas en el mismo paso.")
      when (action) {
        is Action.AskUser -> {
          val answer = human.choose(action.question, action.options)
          if (human.stopped) return stopped()
          remember(decision, action.describe(null), answer?.let { "respondió \"$it\"" } ?: "no respondió", answer == null)
          continue
        }
        Action.Look -> {
          val possible = canLook && visible != null && !visible.hasPassword
          askedToLook = possible
          remember(decision, action.describe(null), if (possible) "va en este turno" else "aquí no se puede", !possible)
          continue
        }
        else -> {}
      }

      val what = action.describe(visible)
      announce(what)
      when (val result = steps.run(action, screen)) {
        StepResult.Done -> remember(decision, what, "hecho", failed = false)
        is StepResult.NotDone -> remember(decision, what, "no se pudo: ${result.why}", failed = true)
        is StepResult.Denied -> remember(decision, what, "bloqueado: ${result.why}", failed = true)
        StepResult.Refused -> remember(decision, what, "la persona dijo que no", failed = true)
        StepResult.Stopped -> return stopped()
      }
    }
  }

  /** La captura cuesta más que el texto: va solo si el modelo la pidió o si la lista viene casi vacía. */
  private fun pictureOf(screen: Screen): Picture? {
    val named = screen.elements.count { it.label.isNotEmpty() }
    val wanted = canLook && !screen.hasPassword && (askedToLook || named < FEW_NAMES)
    askedToLook = false
    return if (wanted) phone.capture() else null
  }

  private fun understand(decision: Decision, picture: Picture?): Action {
    if (decision.tool.isEmpty()) throw BadAction("Hay que responder llamando a una herramienta.")
    val args = decision.args ?: throw BadAction("Los argumentos no son JSON válido.")
    val action = parseAction(decision.tool, args, apps)
    if (action !is Action.TapAt) return action
    if (picture == null) throw BadAction("tap_at necesita una captura. Pídela con look.")
    val (x, y) = picture.toScreen(action.x, action.y) ?: throw BadAction("Ese punto está fuera de la captura.")
    return action.copy(x = x, y = y)
  }

  private fun limitReached(): String? = when {
    stepCount >= limits.steps -> "Llegué al máximo de ${limits.steps} pasos sin terminar."
    clock() - startedAt > limits.seconds * 1000L -> "Pasaron ${limits.seconds / 60} minutos sin terminar."
    costUsd >= limits.costUsd -> "Llegué al tope de gasto de esta tarea."
    failuresInARow >= 5 -> "Fallé cinco pasos seguidos."
    else -> null
  }

  private fun goingInCircles(action: Action, screen: Screen): Boolean {
    // Esperar o deslizar varias veces en la misma pantalla es normal.
    if (action is Action.Wait || action is Action.Scroll) return false
    val key = "$action\n${screen.asText()}"
    val times = (seenBefore[key] ?: 0) + 1
    seenBefore[key] = times
    return times > 3
  }

  private fun remember(decision: Decision, what: String, result: String, failed: Boolean) {
    failuresInARow = if (failed) failuresInARow + 1 else 0
    val note = decision.args?.optString("note").orEmpty().trim()
    history += "$what: $result" + if (note.isEmpty()) "" else " (nota: ${note.take(300)})"
    log(Line(what, result, ok = !failed))
  }

  private fun stopped() = end(Status.STOPPED, "Lo paraste.")

  private fun end(status: Status, message: String) =
    Outcome(status, message, stepCount, costUsd, (clock() - startedAt) / 1000.0)

  private companion object {
    const val FEW_NAMES = 4

    /** Con la pausa de `rest`, unos seis segundos. */
    const val READ_TRIES = 20

    /** Cuando no hay ninguna app al frente. Cuenta como oculta: solo se puede abrir otra o ir atrás. */
    val NOTHING = Screen("", "ninguna app", emptyList())
  }
}
