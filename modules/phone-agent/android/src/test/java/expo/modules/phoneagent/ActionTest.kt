package expo.modules.phoneagent

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ActionTest {
  private val clock = App("com.reloj", "Reloj")

  private fun parse(tool: String, args: String = "{}") = parseAction(tool, JSONObject(args), listOf(clock))

  @Test
  fun `entiende las acciones`() {
    assertEquals(Action.Tap(3), parse("tap", """{"id": 3}"""))
    assertEquals(Action.Type(2, "hola"), parse("type", """{"id": 2, "text": "hola"}"""))
    assertEquals(Action.Scroll(null, forward = true), parse("scroll"))
    assertEquals(Action.Scroll(4, forward = false), parse("scroll", """{"id": 4, "direction": "up"}"""))
    assertEquals(Action.OpenApp(clock), parse("open_app", """{"name": "reloj"}"""))
    assertEquals(Action.Wait(5), parse("wait", """{"seconds": 90}"""))
  }

  @Test
  fun `rechaza lo que no entiende`() {
    assertThrows(BadAction::class.java) { parse("tap") }
    assertThrows(BadAction::class.java) { parse("scroll", """{"direction": "left"}""") }
    assertThrows(BadAction::class.java) { parse("open_app", """{"name": "Banco"}""") }
    assertThrows(BadAction::class.java) { parse("format_phone") }
  }

  @Test
  fun `la barra dice cada paso corto y en primera persona`() {
    val anywhere = Bounds(0, 0, 10, 10)
    val names = listOf("Enviar", "Cronómetro", "Enviar formulario")
    val screen = Screen("a", "A", names.mapIndexed { index, name -> Element(index + 1, Role.BUTTON, name, anywhere) })
    assertEquals("Envío el mensaje", Action.Tap(1).saying(screen))
    assertEquals("Toco “Cronómetro”", Action.Tap(2).saying(screen))
    assertEquals("Toco “Enviar formulario”", Action.Tap(3).saying(screen))
    assertEquals("Toco un botón", Action.Tap(9).saying(screen))
    assertEquals("Escribo el texto", Action.Type(2, "hola").saying(screen))
  }
}
