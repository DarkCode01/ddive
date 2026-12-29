package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Un teléfono de mentira: devuelve las pantallas en orden y anota lo que se hizo. */
class FakePhone(vararg screens: Screen?) : Phone {
  private val screens = ArrayDeque(screens.toList())
  val done = mutableListOf<Action>()
  var problem: String? = null

  override fun read(): Screen? = if (screens.size > 1) screens.removeFirst() else screens.first()

  override fun perform(action: Action): String? {
    if (problem == null) done += action
    return problem
  }

  override fun settle() {}

  override var locked = false
  var rests = 0
  val pointed = mutableListOf<Bounds>()

  override fun rest() {
    rests++
  }

  override fun pointAt(place: Bounds) {
    pointed += place
  }

  var picture: Picture? = null
  var captures = 0

  override fun capture(): Picture? {
    captures++
    return picture
  }
}

class FakeHuman(private val answer: Boolean = false, override var stopped: Boolean = false) : Human {
  val asked = mutableListOf<String>()

  var choice: String? = null

  override fun choose(question: String, options: List<String>): String? {
    asked += question
    return choice
  }

  override fun approve(what: String, reason: String): Boolean {
    asked += what
    return answer
  }
}

class StepsTest {
  private val gate = Gate("com.ddive", setOf("com.chat"))
  private val spot = Bounds(0, 0, 10, 10)
  private val other = Bounds(0, 20, 10, 30)

  private fun button(id: Int, label: String, bounds: Bounds = spot) = Element(id, Role.BUTTON, label, bounds)

  private fun screen(vararg elements: Element, packageName: String = "com.chat") =
    Screen(packageName, "Chat", elements.toList())

  @Test
  fun `lo inofensivo se hace sin preguntar`() {
    val seen = screen(button(1, "Fotos"))
    val phone = FakePhone(seen)
    val human = FakeHuman()
    assertEquals(StepResult.Done, Steps(phone, gate, human).run(Action.Tap(1), seen))
    assertEquals(listOf<Action>(Action.Tap(1)), phone.done)
    assertTrue(human.asked.isEmpty())
  }

  @Test
  fun `enviar espera tu permiso`() {
    val seen = screen(button(1, "Enviar"))
    val refused = FakePhone(seen)
    assertEquals(StepResult.Refused, Steps(refused, gate, FakeHuman(answer = false)).run(Action.Tap(1), seen))
    assertTrue(refused.done.isEmpty())

    val approved = FakePhone(seen)
    assertEquals(StepResult.Done, Steps(approved, gate, FakeHuman(answer = true)).run(Action.Tap(1), seen))
    assertEquals(1, approved.done.size)
  }

  @Test
  fun `si el botón se movió, toca el nuevo número`() {
    val seen = screen(button(1, "Fotos"))
    val phone = FakePhone(screen(button(1, "Aviso"), button(2, "Fotos", other)))
    assertEquals(StepResult.Done, Steps(phone, gate, FakeHuman()).run(Action.Tap(1), seen))
    assertEquals(listOf<Action>(Action.Tap(2)), phone.done)
  }

  @Test
  fun `si el botón ya no está, o se abrió otra app, no toca nada`() {
    val seen = screen(button(1, "Fotos"))
    listOf(screen(button(1, "Enviar")), screen(button(1, "Fotos"), packageName = "com.otra"), null).forEach { now ->
      val phone = FakePhone(now)
      assertTrue(Steps(phone, gate, FakeHuman(answer = true)).run(Action.Tap(1), seen) is StepResult.NotDone)
      assertTrue(phone.done.isEmpty())
    }
  }

  @Test
  fun `no manda Enter si el texto cambió después de tu permiso`() {
    fun chat(text: String) = screen(Element(1, Role.FIELD, "Mensaje", spot, value = text))
    val phone = FakePhone(chat("otra cosa"))
    val result = Steps(phone, gate, FakeHuman(answer = true)).run(Action.PressEnter, chat("hola"))
    assertTrue(result is StepResult.NotDone)
    assertTrue(phone.done.isEmpty())
  }

  @Test
  fun `parar corta antes de actuar`() {
    val seen = screen(button(1, "Fotos"))
    val phone = FakePhone(seen)
    assertEquals(StepResult.Stopped, Steps(phone, gate, FakeHuman(stopped = true)).run(Action.Tap(1), seen))
    assertTrue(phone.done.isEmpty())
  }

  @Test
  fun `cuenta por qué falló`() {
    val seen = screen(button(1, "Fotos"))
    val phone = FakePhone(seen).apply { problem = "Ese elemento está inactivo." }
    assertEquals(
      StepResult.NotDone("Ese elemento está inactivo."),
      Steps(phone, gate, FakeHuman()).run(Action.Tap(1), seen)
    )
  }
}
