package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenTest {
  private val top = Bounds(0, 0, 100, 100)
  private val bottom = Bounds(0, 500, 100, 600)

  @Test
  fun `la lista sale numerada y no muestra contraseñas`() {
    val screen = Screen(
      "com.reloj", "Reloj",
      listOf(
        Element(1, Role.BUTTON, "Cronómetro", top, selected = true),
        Element(2, Role.SWITCH, "Alarma", bottom, checked = false),
        Element(3, Role.FIELD, "Clave", bottom, value = "secreta", password = true)
      )
    )
    assertEquals(
      """
      App: Reloj
      [1] botón "Cronómetro" (seleccionado)
      [2] interruptor "Alarma" (desactivado)
      [3] campo "Clave" (contraseña, oculta)
      """.trimIndent(),
      screen.asText()
    )
  }

  @Test
  fun `encuentra el mismo elemento aunque cambie su número`() {
    val seen = Element(1, Role.BUTTON, "Inicio", top)
    val now = Screen("a", "A", listOf(Element(1, Role.TEXT, "Aviso", top), Element(2, Role.BUTTON, "Inicio", bottom)))
    assertEquals(2, now.sameAs(seen)?.id)
  }

  @Test
  fun `si hay dos iguales y ninguno está en el mismo sitio, no adivina`() {
    val seen = Element(1, Role.BUTTON, "Borrar", Bounds(5, 5, 9, 9))
    val now = Screen("a", "A", listOf(Element(1, Role.BUTTON, "Borrar", top), Element(2, Role.BUTTON, "Borrar", bottom)))
    assertNull(now.sameAs(seen))
  }
}
