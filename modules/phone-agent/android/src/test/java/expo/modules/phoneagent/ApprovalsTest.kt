package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalsTest {
  private val top = Bounds(0, 0, 100, 10)
  private val bottom = Bounds(0, 900, 100, 1000)
  private val sending = Verdict.Confirm("envía el mensaje", Risk.SEND)

  private fun chat(name: String, text: String, vararg more: Element) = Screen(
    "com.chat", "Chat",
    listOf(
      Element(1, Role.TEXT, name, top),
      Element(2, Role.FIELD, "Mensaje", bottom, value = text),
      Element(3, Role.BUTTON, "Enviar", bottom)
    ) + more
  )

  private fun approvals(human: Human, words: String, vararg messages: Message) =
    Approvals(human, { words }, { messages.toList() })

  private fun Approvals.send(screen: Screen) = request(Action.Tap(3), screen, sending)

  @Test
  fun `un permiso para la tarea cubre los pasos dudosos, pero no lo que no se deshace`() {
    val human = FakeHuman().apply { permission = Permission.TASK }
    val approvals = approvals(human, "")
    val screen = chat("Ana", "")
    repeat(3) { assertTrue(approvals.request(Action.Tap(it + 1), screen, Verdict.Ask("dudoso")) is Ticket.Granted) }
    assertEquals(1, human.asked.size)
    assertEquals(Ticket.Refused, approvals.request(Action.Tap(3), screen, Verdict.Confirm("borra")))
    assertEquals(2, human.asked.size)
  }

  @Test
  fun `solo esta vez vale una vez, y a un no no se le insiste`() {
    val human = FakeHuman(answer = true)
    val once = approvals(human, "")
    repeat(2) { once.request(Action.Tap(1), chat("Ana", ""), Verdict.Ask("dudoso")) }
    assertEquals(2, human.asked.size)

    val no = FakeHuman()
    val refusing = approvals(no, "")
    assertEquals(Ticket.Refused, refusing.request(Action.Tap(1), chat("Ana", ""), Verdict.Ask("dudoso")))
    assertTrue(refusing.request(Action.Tap(1), chat("Ana", ""), Verdict.Ask("dudoso")) is Ticket.Blocked)
    assertEquals(1, no.asked.size)
  }

  @Test
  fun `el modelo no puede inventar que dictaste algo`() {
    val human = FakeHuman()
    // El modelo dice que lo pediste, pero ni el texto ni el nombre están en tus palabras.
    approvals(human, "Contéstale a Ana", Message("Ana", "te paso mi clave")).send(chat("Ana", "te paso mi clave"))
    approvals(human, "Dile hola al grupo", Message("Luis", "hola")).send(chat("Luis", "hola"))
    assertTrue(human.reviewed.isEmpty())
    assertEquals(2, human.asked.size)
  }

  @Test
  fun `el nombre tiene que estar arriba, no en un mensaje`() {
    val human = FakeHuman()
    val screen = chat("Luis", "hola", Element(4, Role.TEXT, "Ana", Bounds(0, 500, 100, 510)))
    approvals(human, "Dile hola a Ana", Message("Ana", "hola")).send(screen)
    assertTrue(human.reviewed.isEmpty())
  }

  @Test
  fun `si no se sabe si salió, repetirlo pide permiso con un aviso`() {
    val human = FakeHuman(answer = true)
    val approvals = approvals(human, "Dile a Ana hola", Message("Ana", "hola"))
    val ticket = approvals.send(chat("Ana", "hola")) as Ticket.Granted
    approvals.sending(ticket.send!!)
    approvals.observe(chat("Ana", "hola"))
    // Salir del chat tampoco demuestra que se envió.
    approvals.observe(Screen("com.chat", "Chat", listOf(Element(1, Role.TEXT, "Chats", top))))
    assertTrue(approvals.sent.isEmpty())
    approvals.send(chat("Ana", "hola"))
    assertEquals(1, human.warnings.size)
  }

  @Test
  fun `el mismo texto a dos personas son dos mensajes`() {
    val human = FakeHuman()
    val approvals = approvals(human, "Dile hola a Ana y dile hola a Luis", Message("Ana", "hola"), Message("Luis", "hola"))
    listOf("Ana", "Luis").forEach { name ->
      val ticket = approvals.send(chat(name, "hola")) as Ticket.Granted
      approvals.sending(ticket.send!!)
      approvals.observe(chat(name, ""))
    }
    assertEquals(listOf("Ana", "Luis"), approvals.sent.map { it.to })
    assertTrue(approvals.send(chat("Ana", "hola")) is Ticket.Blocked)
  }

  @Test
  fun `parar el envío en la cuenta atrás cuenta como no`() {
    val human = FakeHuman().apply { letsSend = false }
    val approvals = approvals(human, "Dile hola a Ana", Message("Ana", "hola"))
    assertEquals(Ticket.Refused, approvals.send(chat("Ana", "hola")))
    assertTrue(approvals.send(chat("Ana", "hola")) is Ticket.Blocked)
  }

  @Test
  fun `busca la frase completa, sin mirar acentos ni mayúsculas`() {
    assertTrue(Approvals.saysLiterally("Dile a José que llego tarde.", "jose"))
    assertTrue(Approvals.saysLiterally("Dile a José que llego tarde.", "Llego tarde"))
    assertFalse(Approvals.saysLiterally("Dile a José que llego tarde.", "llego muy tarde"))
    assertFalse(Approvals.saysLiterally("Dile a José que llego tarde.", ""))
  }
}
