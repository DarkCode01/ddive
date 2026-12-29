package expo.modules.phoneagent

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Un modelo de mentira que contesta lo que se le diga, en orden. La última respuesta se repite. */
class FakeBrain(vararg replies: Pair<String, String>) : Brain {
  private val replies = ArrayDeque(replies.toList())
  val turns = mutableListOf<Turn>()

  override fun next(turn: Turn): Decision {
    turns += turn.copy(history = turn.history.toList())
    val (tool, args) = if (replies.size > 1) replies.removeFirst() else replies.first()
    return Decision(tool, JSONObject(args), 0.01)
  }
}

class AgentLoopTest {
  private val clock = App("com.reloj", "Reloj")
  private val gate = Gate("com.ddive", setOf(clock.packageName))
  private val spot = Bounds(0, 0, 10, 10)
  private val own = Screen("com.ddive", "Ddive", listOf(Element(1, Role.BUTTON, "Mi llave", spot)))
  private val open = Screen(clock.packageName, "Reloj", listOf(Element(1, Role.BUTTON, "Cronómetro", spot)))

  private fun loop(phone: Phone, brain: Brain, human: Human = FakeHuman(), limits: Limits = Limits()) =
    AgentLoop(phone, human, brain, gate, listOf(clock), limits)

  @Test
  fun `abre la app, toca y termina`() {
    val phone = FakePhone(own, own, open, open)
    val brain = FakeBrain(
      "open_app" to """{"name": "Reloj"}""",
      "tap" to """{"id": 1, "note": "ya está abierto"}""",
      "done" to """{"success": true, "summary": "Cronómetro abierto."}"""
    )
    val outcome = loop(phone, brain).run("Abre el cronómetro")
    assertEquals(Status.DONE, outcome.status)
    assertEquals("Cronómetro abierto.", outcome.message)
    assertEquals(3, outcome.steps)
    assertEquals(0.03, outcome.costUsd, 0.0001)
    assertEquals(listOf(Action.OpenApp(clock), Action.Tap(1)), phone.done)
    assertEquals(
      listOf("Abrir Reloj: hecho", "Tocar \"Cronómetro\": hecho (nota: ya está abierto)"),
      brain.turns.last().history
    )
  }

  @Test
  fun `el modelo no recibe la pantalla de una app que no marcaste`() {
    val brain = FakeBrain("done" to """{"success": false, "summary": "No."}""")
    loop(FakePhone(own), brain).run("Lee mi llave")
    assertNull(brain.turns.single().screen)
  }

  @Test
  fun `si le bloquean un paso, se entera y no se hace`() {
    val shop = open.copy(elements = listOf(Element(1, Role.BUTTON, "Comprar", spot)))
    val phone = FakePhone(shop)
    val brain = FakeBrain("tap" to """{"id": 1}""", "done" to """{"success": false, "summary": "Bloqueado."}""")
    val outcome = loop(phone, brain).run("Compra algo")
    assertEquals(Status.FAILED, outcome.status)
    assertTrue(phone.done.isEmpty())
    assertTrue(brain.turns.last().history.single().contains("bloqueado"))
  }

  @Test
  fun `no da vueltas para siempre`() {
    val outcome = loop(FakePhone(open), FakeBrain("tap" to """{"id": 1}""")).run("Toca")
    assertEquals(Status.FAILED, outcome.status)
    assertTrue(outcome.steps < 6)
  }

  @Test
  fun `respeta el máximo de pasos y el tope de gasto`() {
    val scroll = "scroll" to """{"direction": "down"}"""
    assertEquals(7, loop(FakePhone(open), FakeBrain(scroll), limits = Limits(steps = 7)).run("Baja").steps)
    assertEquals(3, loop(FakePhone(open), FakeBrain(scroll), limits = Limits(costUsd = 0.03)).run("Baja").steps)
  }

  @Test
  fun `cinco pasos inválidos seguidos terminan la tarea`() {
    val outcome = loop(FakePhone(open), FakeBrain("" to "{}")).run("Algo")
    assertEquals(Status.FAILED, outcome.status)
    assertEquals(5, outcome.steps)
  }

  @Test
  fun `te pregunta y le cuenta tu respuesta`() {
    val human = FakeHuman().apply { choice = "7:00" }
    val brain = FakeBrain(
      "ask_user" to """{"question": "¿A qué hora?", "options": ["6:00", "7:00"]}""",
      "done" to """{"success": true, "summary": "Listo."}"""
    )
    loop(FakePhone(open), brain, human).run("Pon una alarma")
    assertEquals(listOf("¿A qué hora?"), human.asked)
    assertTrue(brain.turns.last().history.single().contains("respondió \"7:00\""))
  }

  @Test
  fun `parar termina sin llamar al modelo`() {
    val brain = FakeBrain("home" to "{}")
    val outcome = loop(FakePhone(open), brain, FakeHuman(stopped = true)).run("Algo")
    assertEquals(Status.STOPPED, outcome.status)
    assertTrue(brain.turns.isEmpty())
  }

  @Test
  fun `un fallo del modelo se cuenta tal cual`() {
    val broken = object : Brain {
      override fun next(turn: Turn): Decision = throw BrainError("Sin saldo.")
    }
    val outcome = loop(FakePhone(open), broken).run("Algo")
    assertEquals(Status.FAILED, outcome.status)
    assertEquals("Sin saldo.", outcome.message)
  }

  @Test
  fun `teléfono bloqueado`() {
    assertEquals(Status.FAILED, loop(FakePhone(null), FakeBrain("home" to "{}")).run("Algo").status)
  }
}
