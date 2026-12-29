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

  var messages = emptyList<Message>()

  /** Se llama en cada turno, para que algo pase mientras el modelo piensa. */
  var whileThinking: (Int) -> Unit = {}

  /** Un turno con varias herramientas se escribe como "tap+tap" y los argumentos separados por líneas. */
  override fun next(turn: Turn): Decision {
    turns += turn.copy(history = turn.history.toList(), corrections = turn.corrections.toList())
    whileThinking(turns.size)
    val (tools, args) = if (replies.size > 1) replies.removeFirst() else replies.first()
    return Decision(tools.split("+").zip(args.lines()).map { (tool, one) -> Call(tool, JSONObject(one)) }, 0.01)
  }

  override fun messagesIn(words: String) = Dictated(messages, 0.0)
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
      listOf(
        "Abrir Reloj: hecho; ahora está abierta Reloj",
        "Tocar \"Cronómetro\": hecho (nota: ya está abierto); la pantalla no cambió"
      ),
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
    val phone = FakePhone(open)
    val outcome = loop(phone, FakeBrain("tap" to """{"id": 1}""")).run("Toca")
    assertEquals(Status.FAILED, outcome.status)
    assertTrue(outcome.steps < 9)
    // Dos intentos sin efecto bastan: el tercero ya no se hace.
    assertEquals(2, phone.done.size)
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
      override fun messagesIn(words: String) = Dictated(emptyList(), 0.0)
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
  fun `tocar un punto pide permiso y usa las medidas reales`() {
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

  private val chatApp = App("com.chat", "Chat")
  private val done = "done" to """{"success": true, "summary": "Listo."}"""

  /** Un chat de mentira que se comporta como uno real: escribir llena el campo y enviar lo vacía. */
  private inner class Chat(private val name: String = "Ana", private val clears: Boolean = true) : Phone {
    var text = ""
    val sent = mutableListOf<String>()
    var minute = 10

    override fun read() = Screen(
      chatApp.packageName, "Chat",
      listOf(
        Element(1, Role.TEXT, name, Bounds(0, 0, 100, 10)),
        // La hora cambia en cada lectura, como en un teléfono.
        Element(2, Role.TEXT, "9:${minute++}", Bounds(0, 300, 100, 310))
      ) + sent.mapIndexed { index, it -> Element(3 + index, Role.TEXT, it, Bounds(0, 400 + index, 100, 410 + index)) } +
        listOf(
          Element(20, Role.FIELD, "Mensaje", Bounds(0, 900, 80, 1000), value = text),
          Element(21, Role.BUTTON, "Enviar", Bounds(80, 900, 100, 1000))
        )
    )

    override fun perform(action: Action): String? {
      if (action is Action.Type) text = action.text
      if (action == Action.Tap(21)) {
        sent += text
        if (clears) text = ""
      }
      return null
    }

    override val locked = false
    override fun rest() {}
    override fun pointAt(place: Bounds) {}
    override fun settle() {}
    override fun capture(): Picture? = null
  }

  private fun chatLoop(phone: Phone, brain: Brain, human: Human) =
    AgentLoop(phone, human, brain, Gate("com.ddive", setOf(chatApp.packageName)), listOf(chatApp))

  private val write = "type" to """{"id": 20, "text": "llego tarde"}"""
  private val send = "tap" to """{"id": 21}"""

  @Test
  fun `un mensaje dictado sale una sola vez aunque el modelo insista`() {
    val phone = Chat()
    val human = FakeHuman()
    val brain = FakeBrain(write, send, write, send, done).apply { messages = listOf(Message("Ana", "llego tarde")) }
    val outcome = chatLoop(phone, brain, human).run("Dile a Ana que llego tarde")
    assertEquals(listOf("llego tarde"), phone.sent)
    assertEquals(Status.DONE, outcome.status)
    assertEquals(1, human.reviewed.size)
    assertTrue(human.asked.isEmpty())
    assertTrue(brain.turns[2].history.last().contains("el mensaje se envió"))
    assertTrue(brain.turns.last().history.last().contains("ya se envió"))
  }

  @Test
  fun `escribir y enviar caben en un turno`() {
    val phone = Chat()
    val brain = FakeBrain("type+tap" to "{\"id\": 20, \"text\": \"llego tarde\"}\n{\"id\": 21}", done)
    brain.messages = listOf(Message("Ana", "llego tarde"))
    val outcome = chatLoop(phone, brain, FakeHuman()).run("Dile a Ana que llego tarde")
    assertEquals(listOf("llego tarde"), phone.sent)
    assertEquals(2, outcome.steps)
  }

  @Test
  fun `un mensaje que no dictaste, o en otro chat, espera tu sí`() {
    val invented = Chat()
    val human = FakeHuman()
    chatLoop(invented, FakeBrain(write, send, done), human).run("Contéstale algo a Ana")
    assertTrue(invented.sent.isEmpty())
    assertEquals(listOf("llego tarde"), human.asked)

    val wrongChat = Chat(name = "Luis")
    val other = FakeHuman()
    val brain = FakeBrain(write, send, done).apply { messages = listOf(Message("Ana", "llego tarde")) }
    chatLoop(wrongChat, brain, other).run("Dile a Ana que llego tarde")
    assertTrue(wrongChat.sent.isEmpty())
    assertTrue(other.reviewed.isEmpty())
    assertEquals(1, other.asked.size)
  }

  @Test
  fun `si no terminó bien, dice qué mensajes sí salieron`() {
    val brain = FakeBrain(write, send, "done" to """{"success": false, "summary": "No pude seguir."}""")
    brain.messages = listOf(Message("Ana", "llego tarde"))
    val outcome = chatLoop(Chat(), brain, FakeHuman()).run("Dile a Ana que llego tarde")
    assertTrue(outcome.message, outcome.message.contains("Esto sí salió: \"llego tarde\" a Ana"))
  }

  @Test
  fun `varios pasos en un turno, y se corta si la pantalla ya no es la misma`() {
    val three = "tap+tap+tap" to "{\"id\": 1}\n{\"id\": 2}\n{\"id\": 3}"
    val phone = FakePhone(full)
    loop(phone, FakeBrain(three, done)).run("Toca tres")
    assertEquals(listOf<Action>(Action.Tap(1), Action.Tap(2), Action.Tap(3)), phone.done)

    // Después del primer toque queda otra pantalla, donde esos botones no están.
    val moved = FakePhone(full, full, open.copy(elements = listOf(Element(1, Role.BUTTON, "Otra cosa", spot))))
    loop(moved, FakeBrain(three, done)).run("Toca tres")
    assertEquals(listOf<Action>(Action.Tap(1)), moved.done)
  }

  @Test
  fun `lo que le dices a mitad de camino llega al modelo, y lo que pensaba se descarta`() {
    val phone = FakePhone(open)
    val human = FakeHuman()
    val brain = FakeBrain("tap" to """{"id": 1}""", done)
    brain.whileThinking = { if (it == 1) human.corrections += "mejor no toques nada" }
    loop(phone, brain, human).run("Toca")
    assertTrue(phone.done.isEmpty())
    assertEquals(listOf("mejor no toques nada"), brain.turns.last().corrections)
  }

  @Test
  fun `en pausa espera, y después vuelve a mirar`() {
    val phone = FakePhone(open)
    val human = FakeHuman().apply { pausedFor = 4 }
    val brain = FakeBrain(done)
    assertEquals(Status.DONE, loop(phone, brain, human).run("Algo").status)
    assertTrue(phone.rests >= 2)
    assertTrue(brain.turns.single().history.single().contains("pudo cambiar algo"))
  }

  @Test
  fun `avisa al modelo cuando no avanza`() {
    val brain = FakeBrain("wait" to """{"seconds": 1}""")
    val outcome = loop(FakePhone(open), brain).run("Espera")
    assertEquals(Status.FAILED, outcome.status)
    assertNull(brain.turns[2].warning)
    assertTrue(brain.turns[3].warning != null)
  }

  /** Alguien que contesta como FakeHuman, pero con el Control de verdad, el mismo que usa el servicio. */
  private class Holder(val control: Control = Control { 0 }, private val base: Human = FakeHuman()) : Human by base {
    override val stopped get() = control.stopped
    override val paused get() = control.paused
    override fun takeCorrections() = control.takeCorrections()
  }

  @Test
  fun `una tarea completa no se detiene sola en ningún paso`() {
    val human = FakeHuman()
    val holder = Holder(base = human)
    val phone = object : Phone by Chat() {
      val pausesSeen = mutableListOf<Boolean>()
      private val chat = Chat()
      override fun read() = chat.read().also { pausesSeen += holder.paused }
      override fun perform(action: Action) = chat.perform(action).also { pausesSeen += holder.paused }
      override fun rest() = throw AssertionError("Se quedó esperando.")
    }
    val brain = FakeBrain(
      "open_app" to """{"name": "Chat"}""",
      "scroll" to """{"direction": "down"}""",
      "back" to "{}",
      write,
      send,
      "home" to "{}",
      done
    ).apply { messages = listOf(Message("Ana", "llego tarde")) }
    val outcome = chatLoop(phone, brain, holder).run("Dile a Ana que llego tarde")
    assertEquals(Status.DONE, outcome.status)
    assertTrue(phone.pausesSeen.size > 12 && phone.pausesSeen.none { it })
    assertTrue(human.asked.isEmpty())
  }

  @Test
  fun `al cerrar la tarjeta de corregir sigue solo, digas algo o no`() {
    listOf(null, "mejor a Luis").forEach { change ->
      val holder = Holder()
      val phone = object : Phone by FakePhone(open) {
        var rests = 0

        // La tarjeta está abierta un rato, y después la cierras.
        override fun rest() {
          if (++rests == 3) {
            change?.let(holder.control::correct)
            holder.control.closeCorrection()
          }
        }
      }
      val brain = FakeBrain("tap" to """{"id": 1}""", done)
      brain.whileThinking = { if (it == 1) holder.control.openCorrection() }
      assertEquals(Status.DONE, loop(phone, brain, holder).run("Toca").status)
      assertEquals(3, phone.rests)
      assertEquals(listOfNotNull(change), brain.turns.last().corrections)
    }
  }

  @Test
  fun `si tocas mientras piensa, espera, vuelve a mirar y sigue solo`() {
    var now = 0L
    val holder = Holder(Control { now })
    val other = open.copy(elements = listOf(Element(1, Role.BUTTON, "Alarma", spot)))
    var screen = open
    val done = mutableListOf<Action>()
    val phone = object : Phone by FakePhone(open) {
      override fun read() = screen
      override fun perform(action: Action): String? = null.also { done += action }
      override fun rest() { now += 300 }
    }
    val brain = FakeBrain("tap" to """{"id": 1}""", "done" to """{"success": true, "summary": "Sí."}""")
    brain.whileThinking = {
      if (it == 1) {
        holder.control.touched()
        screen = other
      }
    }
    val outcome = loop(phone, brain, holder).run("Toca")
    assertEquals(Status.DONE, outcome.status)
    // Lo que decidió con la pantalla de antes no se hizo, y no gastó un paso.
    assertTrue(done.isEmpty())
    assertEquals(1, outcome.steps)
    assertEquals(other, brain.turns.last().screen)
    assertTrue(now in Control.YIELD_MS..Control.YIELD_MS + 300)
  }

  @Test
  fun `tocar la pantalla no aprueba ni adelanta un envío`() {
    var now = 0L
    val human = FakeHuman()
    val holder = Holder(Control { now }, human)
    val chat = Chat()
    val phone = object : Phone by chat {
      override fun rest() { now += 300 }
      override fun settle() { holder.control.touched() }
    }
    val brain = FakeBrain(write, send, "done" to """{"success": true, "summary": "Sí."}""")
    chatLoop(phone, brain, holder).run("Contéstale algo a Ana")
    assertTrue(chat.sent.isEmpty())
    assertEquals(listOf("llego tarde"), human.asked)
  }
}
