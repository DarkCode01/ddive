package expo.modules.phoneagent

// Dos interfaces para que esta lógica no dependa de Android y se pueda probar con versiones de mentira.

interface Phone {
  /** Lo que se ve ahora, o null si no se puede leer. Pasa un momento mientras una app se abre. */
  fun read(): Screen?

  val locked: Boolean

  /** Una pausa corta, para volver a intentar algo. */
  fun rest()

  /** Lleva el puntero hasta ahí, para que veas dónde va a tocar. */
  fun pointAt(place: Bounds)

  /** Hace la acción sobre la última lectura. null si salió bien; si no, por qué no. */
  fun perform(action: Action): String?

  fun settle()

  /** Una captura de la última lectura, o null si no se puede. */
  fun capture(): Picture?
}

interface Human {
  /** true cuando tocaste Parar. */
  val stopped: Boolean

  /** Pide permiso y espera. Sin respuesta cuenta como no. */
  fun approve(what: String, reason: String): Boolean

  /** Te hace una pregunta con botones. null si no respondiste. */
  fun choose(question: String, options: List<String>): String?
}

sealed interface StepResult {
  data object Done : StepResult

  /** No se hizo. `why` se le cuenta al modelo para que busque otro camino. */
  data class NotDone(val why: String) : StepResult

  /** La compuerta dijo que no. */
  data class Denied(val why: String) : StepResult

  /** Tú dijiste que no. */
  data object Refused : StepResult

  data object Stopped : StepResult
}

/** Lee la pantalla, y si no se puede todavía, insiste un rato. null si nunca se pudo o si hay que dejarlo. */
fun Phone.readPatiently(human: Human, tries: Int): Screen? {
  repeat(tries) {
    if (human.stopped || locked) return null
    read()?.let { return it }
    rest()
  }
  return null
}

/** Un paso completo: revisa los frenos, pide permiso si toca, comprueba que nada cambió y actúa. */
class Steps(private val phone: Phone, private val gate: Gate, private val human: Human) {

  fun run(action: Action, seen: Screen?): StepResult {
    val verdict = gate.check(action, seen)
    if (verdict is Verdict.Deny) return StepResult.Denied(verdict.reason)
    if (verdict is Verdict.Ask && !human.approve(action.describe(seen), verdict.reason)) {
      return if (human.stopped) StepResult.Stopped else StepResult.Refused
    }

    // Entre que se leyó la pantalla y ahora pudo pasar un rato: se lee otra vez
    // y se busca el mismo elemento, para no tocar otra cosa que quedó en su lugar.
    placeOf(action, seen)?.let(phone::pointAt)
    val now = phone.readPatiently(human, tries = 5)
    if (human.stopped) return StepResult.Stopped
    val current = relocate(action, seen, now) ?: return StepResult.NotDone("La pantalla cambió antes de actuar.")
    val again = gate.check(current, now)
    if (again is Verdict.Deny) return StepResult.Denied(again.reason)
    if (again is Verdict.Ask && verdict !is Verdict.Ask) {
      return StepResult.NotDone("La pantalla cambió antes de actuar.")
    }

    val problem = phone.perform(current)
    return if (problem == null) StepResult.Done else StepResult.NotDone(problem)
  }

  private fun placeOf(action: Action, seen: Screen?): Bounds? = when (action) {
    is Action.TapAt -> Bounds(action.x, action.y, action.x, action.y)
    is Action.Tap, is Action.Type -> action.targetId?.let { seen?.find(it) }?.bounds
    else -> null
  }

  /** La misma acción sobre la pantalla de ahora, o null si ya no aplica. */
  private fun relocate(action: Action, seen: Screen?, now: Screen?): Action? {
    when (action) {
      Action.Back, Action.Home, is Action.OpenApp, is Action.Wait -> return action
      else -> {}
    }
    if (seen == null || now == null || seen.packageName != now.packageName) return null
    if (action is Action.PressEnter) return action.takeIf { fieldsOf(seen) == fieldsOf(now) }
    if (action is Action.TapAt) return action.takeIf { seen.elements == now.elements }
    val id = action.targetId ?: return action
    val target = seen.find(id) ?: return null
    return now.sameAs(target)?.let { action.withTarget(it.id) }
  }

  private fun fieldsOf(screen: Screen) =
    screen.elements.filter { it.role == Role.FIELD }.map { it.label to it.value }
}
