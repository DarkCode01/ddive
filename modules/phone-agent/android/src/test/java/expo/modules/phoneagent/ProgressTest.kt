package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressTest {
  private val spot = Bounds(0, 0, 10, 10)

  private fun screen(vararg labels: String, field: String = "") = Screen(
    "com.chat", "Chat",
    labels.mapIndexed { index, label -> Element(index + 2, Role.TEXT, label, spot) } +
      Element(1, Role.FIELD, "Mensaje", spot, value = field)
  )

  @Test
  fun `la hora no cuenta como un cambio`() {
    assertEquals(NO_CHANGE, changesBetween(screen("9:41", "Ana"), screen("9:42", "Ana")))
  }

  @Test
  fun `cuenta lo que apareció y lo que se vació`() {
    val change = changesBetween(screen("Ana", field = "hola"), screen("Ana", "hola"))
    assertTrue(change, change.contains("el campo quedó vacío") && change.contains("apareció \"hola\""))
    assertTrue(changesBetween(screen(), screen(field = "hola")).contains("el campo dice \"hola\""))
    assertEquals("ahora está abierta Reloj", changesBetween(screen(), Screen("com.reloj", "Reloj", emptyList())))
  }

  @Test
  fun `ir y volver entre las mismas pantallas es no avanzar`() {
    val progress = Progress()
    repeat(3) {
      progress.saw(screen("A"))
      progress.saw(screen("B"))
    }
    assertEquals(4, progress.stale)
    progress.saw(screen("C"))
    assertEquals(0, progress.stale)
  }

  @Test
  fun `un paso sin efecto se corta a la segunda, y tus cambios reinician la cuenta`() {
    val progress = Progress()
    progress.hadNoEffect("x")
    assertFalse(progress.isPointless("x"))
    progress.hadNoEffect("x")
    assertTrue(progress.isPointless("x"))
    progress.reset()
    assertFalse(progress.isPointless("x"))
  }

  @Test
  fun `reconoce el mismo botón aunque cambie de número`() {
    val button = Element(5, Role.BUTTON, "Fotos", spot)
    val one = Screen("com.chat", "Chat", listOf(button))
    val two = Screen("com.chat", "Chat", listOf(button.copy(id = 9)))
    assertEquals(Action.Tap(5).signature(one), Action.Tap(9).signature(two))
  }
}
