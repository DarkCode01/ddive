package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarPlaceTest {
  private val height = 200
  private fun place(room: Room) = placeBar(room, height, rest = 150, gap = 20)
  private fun overlaps(top: Int, other: Bounds) = other.top < top + height && other.bottom > top

  @Test
  fun `descansa abajo, separada del fondo`() {
    assertEquals(2300 - 150 - height, place(Room(top = 100, bottom = 2300)))
  }

  @Test
  fun `sube por encima del campo y del botón de enviar`() {
    val field = Bounds(0, 2050, 800, 2200)
    val top = place(Room(100, 2300, avoid = listOf(field, Bounds(820, 2060, 1000, 2190))))
    assertFalse(overlaps(top, field))
    assertEquals(field.top - 20 - height, top)
  }

  @Test
  fun `con el teclado abierto queda encima del teclado y del campo`() {
    val field = Bounds(0, 1250, 1000, 1400)
    val top = place(Room(100, 1400, avoid = listOf(field)))
    assertTrue(top + height <= field.top)
  }

  @Test
  fun `sigue subiendo si el siguiente lugar también estorba`() {
    val field = Bounds(0, 2050, 1000, 2200)
    val target = Bounds(0, 1700, 1000, 1900)
    val top = place(Room(100, 2300, avoid = listOf(field), target = target))
    assertFalse(overlaps(top, field))
    assertFalse(overlaps(top, target))
  }

  @Test
  fun `si no cabe todo, al menos no tapa donde va a tocar`() {
    val everywhere = (0..11).map { Bounds(0, it * 200, 1000, it * 200 + 190) }
    val target = Bounds(0, 2000, 1000, 2100)
    assertFalse(overlaps(place(Room(100, 2300, everywhere, target)), target))
  }

  @Test
  fun `si no hay ningún lugar, se queda donde siempre`() {
    assertEquals(2300 - 150 - height, place(Room(100, 2300, target = Bounds(0, 0, 1000, 2300))))
  }

  @Test
  fun `la fila donde se escribe incluye el botón de enviar y no el resto`() {
    val screen = Screen(
      "chat", "Chat",
      listOf(
        Element(1, Role.LIST, "", Bounds(0, 0, 1000, 2000)),
        Element(2, Role.TEXT, "Hola", Bounds(0, 1700, 300, 1800)),
        Element(3, Role.FIELD, "Mensaje", Bounds(0, 2050, 800, 2200)),
        Element(4, Role.BUTTON, "Enviar", Bounds(820, 2060, 1000, 2190)),
        Element(5, Role.TEXT, "Ana", Bounds(0, 2400, 10, 2400))
      )
    )
    assertEquals(listOf(Bounds(0, 2050, 800, 2200), Bounds(820, 2060, 1000, 2190)), screen.writingRow())
  }

  @Test
  fun `un campo que llena la pantalla no cuenta`() {
    val screen = Screen("notas", "Notas", listOf(Element(1, Role.FIELD, "Nota", Bounds(0, 200, 1000, 2300))))
    assertTrue(screen.writingRow().isEmpty())
  }
}
