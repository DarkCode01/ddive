package expo.modules.phoneagent

// Este archivo no usa nada de Android, así que se puede probar sin teléfono.

// `data class` es como un `type` de objeto que además trae comparación por valor:
// dos Bounds con los mismos números son iguales con `==`.
data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
  // Una propiedad calculada, como `get centerX() {}` en una clase de TypeScript.
  val centerX get() = (left + right) / 2
  val centerY get() = (top + bottom) / 2
  val height get() = bottom - top
  val isEmpty get() = right <= left || bottom <= top

  fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
}

enum class Role(val word: String) {
  BUTTON("botón"),
  ITEM("elemento"),
  FIELD("campo"),
  SWITCH("interruptor"),
  LIST("lista"),
  TEXT("texto")
}

/** Una cosa de la pantalla que se puede leer o tocar. `id` es el número que usa el modelo. */
data class Element(
  val id: Int,
  val role: Role,
  val label: String,
  val bounds: Bounds,
  /** Nombre interno que le dio quien hizo la app, como "send_button". Puede venir vacío. */
  val viewId: String = "",
  /** Texto escrito en un campo. */
  val value: String? = null,
  // `Boolean?` es `boolean | null`: null significa que no es algo que se marque.
  val checked: Boolean? = null,
  val selected: Boolean = false,
  val enabled: Boolean = true,
  val password: Boolean = false,
  val scrollable: Boolean = false
) {
  fun describe(): String = buildString {
    append("[$id] ${role.word}")
    if (label.isNotEmpty()) append(" \"$label\"")
    if (password) append(" (contraseña, oculta)")
    else if (!value.isNullOrEmpty()) append(" con el texto \"$value\"")
    if (checked != null) append(if (checked) " (activado)" else " (desactivado)")
    if (selected) append(" (seleccionado)")
    if (scrollable && role != Role.LIST) append(" (se desliza)")
    if (!enabled) append(" (inactivo)")
  }
}

/** Lo que se ve en un momento dado. */
data class Screen(
  val packageName: String,
  val appName: String,
  val elements: List<Element>,
  /** true si había más elementos de los que caben en la lista. */
  val cut: Boolean = false
) {
  val hasPassword get() = elements.any { it.password }

  // `it` es el parámetro de una lambda de un solo argumento: `(it) => it.id === id`.
  fun find(id: Int): Element? = elements.firstOrNull { it.id == id }

  fun asText(): String = buildString {
    appendLine("App: $appName")
    elements.forEach { appendLine(it.describe()) }
    if (cut) appendLine("(hay más elementos; desliza para verlos)")
  }.trimEnd()

  /** Lo que está escrito y sin mandar. Un buscador no cuenta. */
  fun draft(): String = elements
    .filter { it.role == Role.FIELD && !it.value.isNullOrEmpty() }
    .filterNot { field -> Gate.wordsOf("${field.label} ${field.viewId}").any { it in Gate.SEARCH } }
    .joinToString("\n") { it.value.orEmpty() }

  /** Los títulos de arriba, donde un chat dice con quién es. De arriba hacia abajo. */
  fun titles(): List<String> {
    val top = (elements.maxOfOrNull { it.bounds.bottom } ?: 0) * 18 / 100
    return elements
      .filter { (it.role == Role.TEXT || it.role == Role.ITEM) && it.bounds.centerY <= top && it.label.isNotEmpty() }
      .sortedBy { it.bounds.centerY }
      .map { it.label.substringBefore(" · ") }
      .filterNot { title -> Gate.wordsOf(title).any { it in NOT_A_TITLE } }
      .distinct()
  }

  /** Una calculadora o un marcador: ahí "borrar" quita un dígito. */
  val hasKeypad get() = elements.count { it.label.length == 1 && it.label[0].isDigit() } >= 9

  /**
   * Busca en esta pantalla el mismo elemento que se vio en otra lectura.
   * Los números cambian entre lecturas, por eso se compara lo que es y dónde está.
   */
  fun sameAs(seen: Element): Element? {
    val alike = elements.filter {
      it.role == seen.role && it.label == seen.label && it.viewId == seen.viewId && it.password == seen.password
    }
    return alike.firstOrNull { it.bounds == seen.bounds } ?: alike.singleOrNull()
  }

  private companion object {
    /** Botones y estados que comparten la franja de arriba con el nombre del chat. */
    val NOT_A_TITLE = setOf(
      "atras", "volver", "navegar", "back", "navigate", "up", "menu", "opciones", "options", "more", "mas", "buscar",
      "search", "llamada", "llamar", "call", "videollamada", "video", "linea", "online", "escribiendo", "typing",
      "ult", "ultima", "vez", "seen", "redactar", "compose"
    )
  }
}
