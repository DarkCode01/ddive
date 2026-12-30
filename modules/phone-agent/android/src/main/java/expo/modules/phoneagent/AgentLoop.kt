package expo.modules.phoneagent

import org.json.JSONObject

/** Lo que el modelo recibe en cada turno. No hay más memoria que esta. */
data class Turn(
  val task: String,
  val history: List<String>,
  /** null cuando lo que se ve es de una app que no marcaste: el modelo no recibe su contenido. */
  val screen: Screen?,
  val apps: List<App>,
  /** Lo que le dijiste mientras trabajaba. Manda sobre la tarea. */
  val corrections: List<String> = emptyList(),
  /** Lo que el modelo escribió en su turno anterior sobre qué falta. */
  val plan: String = "",
  /** Un aviso de que se está atascando. */
  val warning: String? = null,
  /** Si puede pedir una captura con `look`. */
  val canLook: Boolean = false,
  /** La captura, si la hay en este turno. */
  val picture: Picture? = null
)

/** Una herramienta que el modelo pidió. `args` es null si no mandó JSON válido. */
data class Call(val tool: String, val args: JSONObject?)

/** Lo que el modelo pidió en un turno: uno o varios pasos seguidos. */
data class Decision(val calls: List<Call>, val costUsd: Double)

/** Algo falló al hablar con el modelo. El mensaje es para mostrártelo. */
class BrainError(message: String) : Exception(message)

interface Brain {
  fun next(turn: Turn): Decision

  /** Los mensajes que alguien pide mandar en `words`. Se llama sin nada de la pantalla. */
  fun messagesIn(words: String): Dictated
}

/** Los mensajes que dictaste, y lo que costó sacarlos de la tarea. */
data class Dictated(val messages: List<Message>, val costUsd: Double)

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

/** `steps` son turnos del modelo: en cada uno puede hacer varias cosas. */
class Limits(val steps: Int = 25, val seconds: Int = 300, val costUsd: Double = 0.50)

/** El ciclo: mirar, preguntar al modelo, revisar los frenos, actuar, ver qué cambió, y otra vez. */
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
  private var task = ""
  private val corrections = mutableListOf<String>()
  private val approvals = Approvals(human, ownWords = { (listOf(task) + corrections).joinToString("\n") }, ::messagesIn)
  private val steps = Steps(phone, gate, human, approvals)
  private val progress = Progress()
  private val history = mutableListOf<String>()
  private var plan = ""
  private var note = ""
  private var turns = 0
  private var costUsd = 0.0
  private var startedAt = 0L
  private var pausedMs = 0L
  private var failuresInARow = 0
  private var askedToLook = false

  /** Lo último que se hizo, para contarle al modelo qué cambió cuando se vuelva a mirar. */
  private class Pending(val before: Screen, val signature: String)

  private var pending: Pending? = null

  fun run(newTask: String): Outcome {
    task = newTask
    startedAt = clock()
    while (true) {
      limitReached()?.let { return end(Status.FAILED, it) }
      phone.settle()
      waitWhilePaused()
      if (human.stopped) return stopped()
      // Mientras una app se abre no hay nada que leer por un momento: eso no es un fallo.
      val seen = phone.readPatiently(human, READ_TRIES)
      if (human.stopped) return stopped()
      if (phone.locked) return end(Status.FAILED, "El teléfono está bloqueado. Desbloquéalo y empieza otra vez.")
      val screen = seen ?: NOTHING

      turns++
      val visible = if (gate.canSee(screen)) screen else null
      if (visible != null) checkSent(visible)
      reportChange(visible)
      progress.saw(screen)
      if (progress.stale >= GIVE_UP_AFTER) return end(Status.FAILED, "Me quedé dando vueltas en el mismo paso.")

      val picture = visible?.let(::pictureOf)
      val warning = if (progress.stale >= WARN_AFTER) {
        "Llevas ${progress.stale} turnos sin que cambie nada. Si la tarea ya está hecha, termina con done. " +
          "Si no, prueba un camino distinto o termina con success en false."
      } else null
      val decision = try {
        brain.next(Turn(task, history, visible, apps, corrections, plan, warning, canLook, picture))
      } catch (error: BrainError) {
        return if (human.stopped) stopped() else end(Status.FAILED, error.message.orEmpty())
      }
      costUsd += decision.costUsd
      if (human.stopped) return stopped()
      // Lo decidió viendo una pantalla que tú pudiste cambiar: se vuelve a mirar.
      if (human.paused || hearCorrections()) {
        turns--
        continue
      }

      follow(decision, screen, picture)?.let { return it }
    }
  }

  /** Hace los pasos del turno, en orden. Devuelve un resultado solo si la tarea terminó. */
  private fun follow(decision: Decision, seen: Screen, picture: Picture?): Outcome? {
    if (decision.calls.isEmpty()) {
      remember("Paso inválido", "Hay que responder llamando a una herramienta.", failed = true)
      return null
    }
    var screen = seen
    decision.calls.take(MAX_CALLS).forEachIndexed { index, call ->
      var action = try {
        understand(call, picture)
      } catch (error: BadAction) {
        remember("Paso inválido", error.message.orEmpty(), failed = true)
        return null
      }
      if (index > 0) {
        // Los números de este paso son de la primera pantalla: se busca lo mismo en la de ahora.
        screen = nextScreen(action, screen) ?: return null
        action = if (action is Action.PressEnter) action else steps.relocate(action, seen, screen) ?: run {
          remember(action.describe(seen), "no se hizo: la pantalla cambió con el paso anterior", failed = false)
          return null
        }
      }
      if (human.stopped) return stopped()
      if (action is Action.Done) return end(if (action.success) Status.DONE else Status.FAILED, action.summary)
      if (!attempt(action, screen)) return if (human.stopped) stopped() else null
    }
    return null
  }

  /** La pantalla para el siguiente paso del mismo turno, o null si es mejor que el modelo mire antes de seguir. */
  private fun nextScreen(action: Action, before: Screen): Screen? {
    if (action is Action.Done || action is Action.AskUser || action is Action.Look || action is Action.OpenApp || action is Action.TapAt) return null
    phone.settle()
    if (human.paused) return null
    val now = phone.readPatiently(human, tries = 5) ?: return null
    if (now.packageName != before.packageName || !gate.canSee(now)) return null
    checkSent(now)
    reportChange(now)
    return now
  }

  /** true si se hizo y se puede seguir con el próximo paso del turno. */
  private fun attempt(action: Action, screen: Screen): Boolean {
    val visible = if (gate.canSee(screen)) screen else null
    val signature = action.signature(screen)
    val what = action.describe(visible)
    if (action !is Action.Wait && progress.isPointless(signature)) {
      remember(what, "no se hizo: ya se probó dos veces y no cambió nada", failed = true)
      return false
    }
    val done = when (action) {
      is Action.AskUser -> askUser(action, signature)
      Action.Look -> look(visible)
      else -> {
        announce(action.saying(visible))
        act(action, what, screen)
      }
    }
    if (done) pending = Pending(screen, signature)
    return done && !human.stopped
  }

  private fun act(action: Action, what: String, screen: Screen): Boolean {
    val result = steps.run(action, screen)
    when (result) {
      StepResult.Done -> remember(what, "hecho", failed = false)
      is StepResult.NotDone -> remember(what, "no se pudo: ${result.why}", failed = true)
      is StepResult.Denied -> remember(what, "bloqueado: ${result.why}", failed = true)
      StepResult.Refused -> remember(what, "la persona dijo que no", failed = true)
      StepResult.Stopped -> {}
    }
    return result == StepResult.Done
  }

  private fun askUser(action: Action.AskUser, signature: String): Boolean {
    val answer = human.choose(action.question, action.options)
    if (!human.stopped) {
      remember(action.describe(null), answer?.let { "respondió \"$it\"" } ?: "no respondió", answer == null)
      // Preguntar lo mismo otra vez no sirve.
      repeat(2) { progress.hadNoEffect(signature) }
    }
    return false
  }

  private fun look(visible: Screen?): Boolean {
    askedToLook = canLook && visible != null && !visible.hasPassword
    remember("Mirar una captura", if (askedToLook) "va en este turno" else "aquí no se puede", !askedToLook)
    return false
  }

  /** Le agrega al último paso lo que se ve que cambió. Sin esto, el modelo no sabe si sirvió y lo repite. */
  private fun reportChange(visible: Screen?) {
    val last = pending ?: return
    pending = null
    val change = if (visible == null) "ahora hay una app que no puedes ver" else changesBetween(last.before, visible)
    if (change == NO_CHANGE) progress.hadNoEffect(last.signature)
    history[history.lastIndex] += "; $change"
  }

  private fun checkSent(visible: Screen) {
    val before = approvals.sent.size
    approvals.observe(visible)
    if (approvals.sent.size > before && history.isNotEmpty()) history[history.lastIndex] += "; el mensaje se envió"
  }

  private fun waitWhilePaused() {
    if (!human.paused) return
    val since = clock()
    while (human.paused && !human.stopped) phone.rest()
    pausedMs += clock() - since
    pending = null
    failuresInARow = 0
    progress.reset()
    hearCorrections()
    if (!human.stopped) history += "La persona usó el teléfono un momento y pudo cambiar algo. Mira la pantalla otra vez"
  }

  /** true si le dijiste algo nuevo. */
  private fun hearCorrections(): Boolean {
    val fresh = human.takeCorrections()
    if (fresh.isEmpty()) return false
    corrections += fresh
    fresh.forEach { log(Line("Me dijiste: $it", "", ok = true)) }
    progress.reset()
    return true
  }

  private fun messagesIn(words: String): List<Message> = try {
    brain.messagesIn(words).also { costUsd += it.costUsd }.messages
  } catch (_: BrainError) {
    // Sin esto solo se pregunta más: no hace falta parar.
    emptyList()
  }

  /** La captura cuesta más que el texto: va solo si el modelo la pidió o si la lista viene casi vacía. */
  private fun pictureOf(screen: Screen): Picture? {
    val named = screen.elements.count { it.label.isNotEmpty() }
    val wanted = canLook && !screen.hasPassword && (askedToLook || named < FEW_NAMES)
    askedToLook = false
    return if (wanted) phone.capture() else null
  }

  private fun understand(call: Call, picture: Picture?): Action {
    val args = call.args ?: throw BadAction("Los argumentos no son JSON válido.")
    args.optString("plan").trim().takeIf { it.isNotEmpty() }?.let { plan = it.take(400) }
    note = args.optString("note").trim().take(300)
    val action = parseAction(call.tool, args, apps)
    if (action !is Action.TapAt) return action
    if (picture == null) throw BadAction("tap_at necesita una captura. Pídela con look.")
    val (x, y) = picture.toScreen(action.x, action.y) ?: throw BadAction("Ese punto está fuera de la captura.")
    return action.copy(x = x, y = y)
  }

  private fun limitReached(): String? = when {
    turns >= limits.steps -> "Llegué al máximo de ${limits.steps} pasos sin terminar."
    clock() - startedAt - pausedMs > limits.seconds * 1000L -> "Pasaron ${limits.seconds / 60} minutos sin terminar."
    costUsd >= limits.costUsd -> "Llegué al tope de gasto de esta tarea."
    failuresInARow >= 5 -> "Fallé cinco pasos seguidos."
    else -> null
  }

  private fun remember(what: String, result: String, failed: Boolean) {
    failuresInARow = if (failed) failuresInARow + 1 else 0
    pending = null
    history += "$what: $result" + if (note.isEmpty()) "" else " (nota: $note)"
    note = ""
    log(Line(what, result, ok = !failed))
  }

  private fun stopped() = end(Status.STOPPED, "Lo paraste.")

  private fun end(status: Status, message: String): Outcome {
    // Si no terminó bien, hay que decir qué mensajes sí salieron.
    val sent = approvals.sent
    val note = if (status == Status.DONE || sent.isEmpty()) "" else
      " Esto sí salió: " + sent.joinToString(", ") { "\"${it.text.take(60)}\"" + if (it.to.isEmpty()) "" else " a ${it.to}" } + "."
    return Outcome(status, message + note, turns, costUsd, (clock() - startedAt - pausedMs) / 1000.0)
  }

  private companion object {
    const val FEW_NAMES = 4
    const val MAX_CALLS = 6

    /** Turnos sin ver nada nuevo antes de avisarle al modelo, y antes de rendirse. */
    const val WARN_AFTER = 3
    const val GIVE_UP_AFTER = 7

    /** Con la pausa de `rest`, unos seis segundos. */
    const val READ_TRIES = 20

    /** Cuando no hay ninguna app al frente. Cuenta como oculta: solo se puede abrir otra o ir atrás. */
    val NOTHING = Screen("", "ninguna app", emptyList())
  }
}
