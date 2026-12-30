package expo.modules.phoneagent

// Dónde se pone la barra que va encima de las otras apps. No usa nada de Android, para poder probarlo.

/** El espacio que hay para la barra, en píxeles. `bottom` es donde empieza el teclado, o la barra de Android. */
data class Room(
  val top: Int,
  val bottom: Int,
  /** Lo que se está usando y no se debe tapar. */
  val avoid: List<Bounds> = emptyList(),
  /** Donde está por tocar. Si no hay lugar para todo, esto es lo que cuenta. */
  val target: Bounds? = null
)

/**
 * El borde de arriba de la barra. Descansa a `rest` del fondo, y sube lo justo si ahí estorba.
 * Si no cabe en ninguna parte se queda en su lugar: el gesto del agente la atraviesa de todos modos.
 */
fun placeBar(room: Room, height: Int, rest: Int, gap: Int): Int {
  val usual = maxOf(room.top, room.bottom - rest - height)
  return climb(room, room.avoid + listOfNotNull(room.target), usual, height, gap)
    ?: climb(room, listOfNotNull(room.target), usual, height, gap)
    ?: usual
}

private fun climb(room: Room, avoid: List<Bounds>, usual: Int, height: Int, gap: Int): Int? {
  var top = usual
  while (top >= room.top) {
    // La barra ocupa todo el ancho, así que solo importa la altura.
    val blocking = avoid.filter { it.top < top + height + gap && it.bottom > top - gap }
    if (blocking.isEmpty()) return top
    top = blocking.minOf { it.top } - gap - height
  }
  return null
}

/** Los campos donde se escribe, y lo que está en su misma fila, como el botón de enviar. */
fun Screen.writingRow(): List<Bounds> {
  val height = elements.maxOfOrNull { it.bounds.bottom } ?: 0
  // Una nota o un correo pueden ser un campo que llena la pantalla: a ese no hay cómo esquivarlo.
  val fields = elements.filter { it.role == Role.FIELD && it.bounds.height < height / 3 }.map { it.bounds }
  val beside = elements
    .filter { it.role != Role.FIELD && it.role != Role.LIST && it.bounds.height < height / 6 }
    .map { it.bounds }
    .filter { own -> fields.any { own.centerY in it.top..it.bottom || it.centerY in own.top..own.bottom } }
  return fields + beside
}
