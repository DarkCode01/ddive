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
  /** Todo lo que te preguntó. Los envíos que solo se anuncian van en `reviewed`. */
  val asked = mutableListOf<String>()
  val reviewed = mutableListOf<Send>()
  val warnings = mutableListOf<String>()

  var permission = if (answer) Permission.ONCE else Permission.NO
  var letsSend = true

  /** Cuántas veces responde que está en pausa. */
  var pausedFor = 0
  override val paused: Boolean get() = (pausedFor > 0).also { if (it) pausedFor-- }

  val corrections = ArrayDeque<String>()
  override fun takeCorrections(): List<String> = corrections.toList().also { corrections.clear() }

  var choice: String? = null

  override fun choose(question: String, options: List<String>): String? {
    asked += question
    return choice
  }

  override fun askPermission(what: String, reason: String): Permission {
    asked += what
    return permission
  }

  override fun confirm(what: String, reason: String): Boolean {
    asked += what
    return answer
  }

  override fun confirmSend(send: Send, warning: String?): Boolean {
    asked += send.text
    if (warning != null) warnings += warning
    return answer
  }

  override fun reviewSend(send: Send): Boolean {
    reviewed += send
    return letsSend
  }
}

class StepsTest {
  private val gate = Gate("com.ddive", setOf("com.chat"))
  private val spot = Bounds(0, 0, 10, 10)
  private val other = Bounds(0, 20, 10, 30)

  private fun button(id: Int, label: String, bounds: Bounds = spot) = Element(id, Role.BUTTON, label, bounds)

  private fun steps(phone: Phone, human: Human) = Steps(phone, gate, human, Approvals(human, { "" }, { emptyList() }))

  private fun screen(vararg elements: Element, packageName: String = "com.chat") =
    Screen(packageName, "Chat", elements.toList())

  @Test
  fun `lo inofensivo se hace sin preguntar`() {
    val seen = screen(button(1, "Fotos"))
    val phone = FakePhone(seen)
    val human = FakeHuman()
    assertEquals(StepResult.Done, steps(phone, human).run(Action.Tap(1), seen))
    assertEquals(listOf<Action>(Action.Tap(1)), phone.done)
    assertTrue(human.asked.isEmpty())
  }

  @Test
  fun `enviar espera tu permiso`() {
    val seen = screen(button(1, "Enviar"))
    val refused = FakePhone(seen)
    assertEquals(StepResult.Refused, steps(refused, FakeHuman(answer = false)).run(Action.Tap(1), seen))
    assertTrue(refused.done.isEmpty())

    val approved = FakePhone(seen)
    assertEquals(StepResult.Done, steps(approved, FakeHuman(answer = true)).run(Action.Tap(1), seen))
    assertEquals(1, approved.done.size)
  }

  @Test
  fun `si el botón se movió, toca el nuevo número`() {
    val seen = screen(button(1, "Fotos"))
    val phone = FakePhone(screen(button(1, "Aviso"), button(2, "Fotos", other)))
    assertEquals(StepResult.Done, steps(phone, FakeHuman()).run(Action.Tap(1), seen))
    assertEquals(listOf<Action>(Action.Tap(2)), phone.done)
  }

  @Test
  fun `si el botón ya no está, o se abrió otra app, no toca nada`() {
    val seen = screen(button(1, "Fotos"))
    listOf(screen(button(1, "Enviar")), screen(button(1, "Fotos"), packageName = "com.otra"), null).forEach { now ->
      val phone = FakePhone(now)
      assertTrue(steps(phone, FakeHuman(answer = true)).run(Action.Tap(1), seen) is StepResult.NotDone)
      assertTrue(phone.done.isEmpty())
    }
  }

  @Test
  fun `no manda Enter si el texto cambió después de tu permiso`() {
    fun chat(text: String) = screen(Element(1, Role.FIELD, "Mensaje", spot, value = text))
    val phone = FakePhone(chat("otra cosa"))
    val result = steps(phone, FakeHuman(answer = true)).run(Action.PressEnter, chat("hola"))
    assertTrue(result is StepResult.NotDone)
    assertTrue(phone.done.isEmpty())
  }

  @Test
  fun `parar corta antes de actuar`() {
    val seen = screen(button(1, "Fotos"))
    val phone = FakePhone(seen)
    assertEquals(StepResult.Stopped, steps(phone, FakeHuman(stopped = true)).run(Action.Tap(1), seen))
    assertTrue(phone.done.isEmpty())
  }

  @Test
  fun `cuenta por qué falló`() {
    val seen = screen(button(1, "Fotos"))
    val phone = FakePhone(seen).apply { problem = "Ese elemento está inactivo." }
    assertEquals(
      StepResult.NotDone("Ese elemento está inactivo."),
      steps(phone, FakeHuman()).run(Action.Tap(1), seen)
    )
  }

  @Test
  fun `lo aprobado no vale si el botón se volvió más delicado`() {
    val before = screen(button(1, "Confirmar"), Element(2, Role.TEXT, "Tu alarma", other))
    val after = screen(button(1, "Confirmar"), Element(2, Role.TEXT, "¿Eliminar el chat?", other))
    val phone = FakePhone(after)
    val result = steps(phone, FakeHuman(answer = true)).run(Action.Tap(1), before)
    assertTrue(result is StepResult.NotDone)
    assertTrue(phone.done.isEmpty())
  }

  @Test
  fun `no envía si el texto o el chat cambió después de aprobarlo`() {
    fun chat(name: String, text: String) = screen(
      Element(1, Role.TEXT, name, Bounds(0, 0, 100, 10)),
      Element(2, Role.FIELD, "Mensaje", Bounds(0, 900, 80, 1000), value = text),
      Element(3, Role.BUTTON, "Enviar", Bounds(80, 900, 100, 1000))
    )
    listOf(chat("Ana", "otra cosa"), chat("Luis", "hola")).forEach { now ->
      val phone = FakePhone(now)
      assertTrue(steps(phone, FakeHuman(answer = true)).run(Action.Tap(3), chat("Ana", "hola")) is StepResult.NotDone)
      assertTrue(phone.done.isEmpty())
    }
  }

  @Test
  fun `si tomas el control en medio de un paso, no toca nada`() {
    val seen = screen(button(1, "Fotos"))
    val phone = FakePhone(seen)
    assertTrue(steps(phone, FakeHuman().apply { pausedFor = 1 }).run(Action.Tap(1), seen) is StepResult.NotDone)
    assertTrue(phone.done.isEmpty())
  }
}
