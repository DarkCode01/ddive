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

  private val names = listOf("Alarma", "Reloj", "Temporizador", "Cronómetro")
  private val full = open.copy(elements = names.mapIndexed { index, name -> Element(index + 1, Role.BUTTON, name, spot) })
  private val drawing = open.copy(elements = emptyList())
  private val picture = Picture("AAAA", 100, 200, Bounds(0, 0, 1000, 2000))

  private fun seeing(phone: FakePhone, brain: Brain, human: Human = FakeHuman()): AgentLoop {
    phone.picture = picture
    return AgentLoop(phone, human, brain, gate, listOf(clock), canLook = true)
  }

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
    val brain = FakeBrain("home" to "{}")
    val outcome = loop(FakePhone(open).apply { locked = true }, brain).run("Algo")
    assertEquals(Status.FAILED, outcome.status)
    assertTrue(outcome.message.contains("bloqueado"))
    assertTrue(brain.turns.isEmpty())
  }

  @Test
  fun `una app que tarda en abrir no termina la tarea`() {
    // Después de pedir que se abra, hay un rato en que no se puede leer nada.
    val phone = FakePhone(own, own, null, null, null, open)
    val brain = FakeBrain("open_app" to """{"name": "Reloj"}""", "done" to """{"success": true, "summary": "Abierta."}""")
    val outcome = loop(phone, brain).run("Abre el reloj")
    assertEquals(Status.DONE, outcome.status)
    assertEquals(3, phone.rests)
    assertEquals(open, brain.turns.last().screen)
  }

  @Test
  fun `si nunca hay nada al frente, el modelo puede abrir otra app`() {
    val phone = FakePhone(null)
    val brain = FakeBrain("open_app" to """{"name": "Reloj"}""", "done" to """{"success": false, "summary": "No."}""")
    loop(phone, brain).run("Abre el reloj")
    assertNull(brain.turns.first().screen)
    assertEquals(listOf<Action>(Action.OpenApp(clock)), phone.done)
  }

  @Test
  fun `insistir en leer no salta los frenos`() {
    val shop = open.copy(elements = listOf(Element(1, Role.BUTTON, "Pagar", spot)))
    val phone = FakePhone(null, null, shop)
    loop(phone, FakeBrain("tap" to """{"id": 1}""", "done" to """{"success": false, "summary": "No."}""")).run("Paga")
    assertTrue(phone.done.isEmpty())
    assertTrue(phone.pointed.isEmpty())
  }

  @Test
  fun `el puntero va a donde toca`() {
    val phone = FakePhone(open)
    loop(phone, FakeBrain("tap" to """{"id": 1}""", "done" to """{"success": true, "summary": "Sí."}""")).run("Toca")
    assertEquals(listOf(spot), phone.pointed)
  }

  @Test
  fun `sin permiso de capturas no se toma ninguna`() {
    val phone = FakePhone(drawing).apply { picture = this@AgentLoopTest.picture }
    val brain = FakeBrain("look" to "{}", "done" to """{"success": false, "summary": "No."}""")
    loop(phone, brain).run("Mira")
    assertEquals(0, phone.captures)
    assertTrue(brain.turns.all { it.picture == null })
  }

  @Test
  fun `la captura va cuando la pide, y solo en ese turno`() {
    val phone = FakePhone(full)
    val brain = FakeBrain("look" to "{}", "scroll" to """{"direction": "down"}""", "done" to """{"success": true, "summary": "Sí."}""")
    seeing(phone, brain).run("Mira")
    assertEquals(listOf(false, true, false), brain.turns.map { it.picture != null })
  }

  @Test
  fun `nunca captura una pantalla con contraseña ni una app que no marcaste`() {
    val login = open.copy(elements = listOf(Element(1, Role.FIELD, "Clave", spot, password = true)))
    val brain = FakeBrain("look" to "{}", "done" to """{"success": false, "summary": "No."}""")
    val phone = FakePhone(login)
    seeing(phone, brain).run("Entra")
    val other = FakePhone(own)
    seeing(other, FakeBrain("look" to "{}", "done" to """{"success": false, "summary": "No."}""")).run("Mira")
    assertEquals(0, phone.captures + other.captures)
  }

  @Test
  fun `tocar un punto siempre pide permiso y usa las medidas reales`() {
    val touch = "tap_at" to """{"x": 50, "y": 20, "what": "ficha roja"}"""
    val done = "done" to """{"success": true, "summary": "Sí."}"""
    val refused = FakePhone(drawing)
    val human = FakeHuman()
    seeing(refused, FakeBrain(touch, done), human).run("Juega")
    assertTrue(refused.done.isEmpty())
    assertEquals(1, human.asked.size)

    val approved = FakePhone(drawing)
    seeing(approved, FakeBrain(touch, done), FakeHuman(answer = true)).run("Juega")
    assertEquals(listOf(Action.TapAt(500, 200, "ficha roja")), approved.done)
  }

  @Test
  fun `no toca un punto fuera de la captura, sin captura, ni donde dice pagar`() {
    val done = "done" to """{"success": false, "summary": "No."}"""
    val yes = FakeHuman(answer = true)
    val outside = FakePhone(drawing)
    seeing(outside, FakeBrain("tap_at" to """{"x": 500, "y": 20, "what": "a"}""", done), yes).run("Toca")
    val blind = FakePhone(drawing)
    loop(blind, FakeBrain("tap_at" to """{"x": 5, "y": 20, "what": "a"}""", done), yes).run("Toca")
    val shop = FakePhone(drawing)
    seeing(shop, FakeBrain("tap_at" to """{"x": 5, "y": 20, "what": "botón Pagar"}""", done), yes).run("Toca")
    assertTrue((outside.done + blind.done + shop.done).isEmpty())
    assertTrue(yes.asked.isEmpty())
  }
}
