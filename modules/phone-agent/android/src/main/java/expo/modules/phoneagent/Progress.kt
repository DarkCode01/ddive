package expo.modules.phoneagent

// Cómo sabe el agente si un paso sirvió. Todo aquí es puro, para poder probarlo.

/** La hora cambia sola: no cuenta como un cambio. */
private val CLOCK = Regex("\\d{1,2}:\\d{2}(:\\d{2})?")

private fun Element.essence(): String =
  "$role|${label.replace(CLOCK, "#")}|$viewId|${value.orEmpty()}|$checked|$selected|$enabled"

/** Una huella de la pantalla: dos lecturas con la misma huella muestran lo mismo. */
fun Screen.fingerprint(): String = packageName + elements.map { it.essence() }.toSortedSet().joinToString("\n", "\n")

/** Qué cambió entre dos lecturas, contado en una frase para el modelo. */
fun changesBetween(before: Screen, after: Screen): String {
  if (before.packageName != after.packageName) return "ahora está abierta ${after.appName}"
  if (before.fingerprint() == after.fingerprint()) return NO_CHANGE

  val facts = mutableListOf<String>()
  after.elements.filter { it.role == Role.FIELD }.forEach { field ->
    val old = before.elements.firstOrNull { it.role == Role.FIELD && it.viewId == field.viewId && it.label == field.label }
    if (old != null && old.value.orEmpty() != field.value.orEmpty()) {
      facts += if (field.value.isNullOrEmpty()) "el campo quedó vacío" else "el campo dice \"${field.value.take(80)}\""
    }
  }
  val known = before.elements.map { it.label.replace(CLOCK, "#") }.toSet()
  val fresh = after.elements.filter { it.label.isNotEmpty() && it.label.replace(CLOCK, "#") !in known }
  if (fresh.isNotEmpty()) facts += "apareció " + fresh.take(4).joinToString(", ") { "\"${it.label.take(60)}\"" }
  return facts.joinToString("; ").ifEmpty { "la pantalla cambió" }
}

const val NO_CHANGE = "la pantalla no cambió"

/** Lleva la cuenta de lo que ya se intentó, para no dar vueltas. */
class Progress {
  private val fingerprints = mutableSetOf<String>()
  private val useless = mutableMapOf<String, Int>()

  /** Turnos seguidos en que no se vio nada nuevo. */
  var stale = 0
    private set

  fun saw(screen: Screen) {
    if (fingerprints.add(screen.fingerprint())) stale = 0 else stale++
  }

  /** Lo que acabas de decirle puede cambiarlo todo: vuelve a empezar la cuenta. */
  fun reset() {
    stale = 0
    useless.clear()
  }

  fun hadNoEffect(signature: String) {
    useless[signature] = (useless[signature] ?: 0) + 1
  }

  /** true si ese mismo paso ya se hizo dos veces sin que cambiara nada. */
  fun isPointless(signature: String): Boolean = (useless[signature] ?: 0) >= 2
}

/** Identifica un paso por lo que toca, no por su número, que cambia en cada lectura. */
fun Action.signature(screen: Screen): String {
  val target = targetId?.let { screen.find(it) }
  val place = target?.let { "${it.role}|${it.label}|${it.viewId}" }.orEmpty()
  return "${screen.packageName}|$place|${if (target == null) this else withTarget(0)}"
}
