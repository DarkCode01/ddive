package expo.modules.phoneagent

import org.json.JSONObject

/** Lo que el modelo recibe en cada paso. No hay más memoria que esta. */
data class Turn(
  val task: String,
  val history: List<String>,
  /** null cuando lo que se ve es de una app que no marcaste: el modelo no recibe su contenido. */
  val screen: Screen?,
  val apps: List<App>
)

/** Lo que el modelo pidió. `args` es null si no mandó JSON válido, y `tool` es "" si no llamó a ninguna. */
data class Decision(val tool: String, val args: JSONObject?, val costUsd: Double)

/** Algo falló al hablar con el modelo. El mensaje es para mostrártelo. */
class BrainError(message: String) : Exception(message)

interface Brain {
  fun next(turn: Turn): Decision
}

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
  private val clock: () -> Long = System::currentTimeMillis,
  /** Recibe una línea por cada cosa que pasa, para mostrarla en vivo. */
  private val log: (String) -> Unit = {}
) {
  private val steps = Steps(phone, gate, human)
  private val history = mutableListOf<String>()
  private val seenBefore = mutableMapOf<String, Int>()
  private var startedAt = 0L
  private var stepCount = 0
  private var costUsd = 0.0
  private var failuresInARow = 0

  fun run(task: String): Outcome {
    startedAt = clock()
    while (true) {
      limitReached()?.let { return end(Status.FAILED, it) }
      phone.settle()
      if (human.stopped) return stopped()
      val screen = phone.read() ?: return end(Status.FAILED, "No pude leer la pantalla. ¿Se bloqueó el teléfono?")

      stepCount++
      val visible = if (gate.canSee(screen)) screen else null
      val decision = try {
        brain.next(Turn(task, history, visible, apps))
      } catch (error: BrainError) {
        return if (human.stopped) stopped() else end(Status.FAILED, error.message.orEmpty())
      }
      costUsd += decision.costUsd
      if (human.stopped) return stopped()

      val action = try {
        understand(decision)
      } catch (error: BadAction) {
        remember(decision, "Paso inválido", error.message.orEmpty(), failed = true)
        continue
      }

      when (action) {
        is Action.Done -> return end(if (action.success) Status.DONE else Status.FAILED, action.summary)
        is Action.AskUser -> {
          log(action.describe(null))
          val answer = human.choose(action.question, action.options)
          if (human.stopped) return stopped()
          remember(decision, action.describe(null), answer?.let { "respondió \"$it\"" } ?: "no respondió", answer == null)
          continue
        }
        else -> {}
      }

      if (goingInCircles(action, screen)) return end(Status.FAILED, "Me quedé dando vueltas en el mismo paso.")
      val what = action.describe(visible)
      when (val result = steps.run(action, screen)) {
        StepResult.Done -> remember(decision, what, "hecho", failed = false)
        is StepResult.NotDone -> remember(decision, what, "no se pudo: ${result.why}", failed = true)
        is StepResult.Denied -> remember(decision, what, "bloqueado: ${result.why}", failed = true)
        StepResult.Refused -> remember(decision, what, "la persona dijo que no", failed = true)
        StepResult.Stopped -> return stopped()
      }
    }
  }

  private fun understand(decision: Decision): Action {
    if (decision.tool.isEmpty()) throw BadAction("Hay que responder llamando a una herramienta.")
    val args = decision.args ?: throw BadAction("Los argumentos no son JSON válido.")
    return parseAction(decision.tool, args, apps)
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
    log("$what: $result")
  }

  private fun stopped() = end(Status.STOPPED, "Lo paraste.")

  private fun end(status: Status, message: String) =
    Outcome(status, message, stepCount, costUsd, (clock() - startedAt) / 1000.0)
}
