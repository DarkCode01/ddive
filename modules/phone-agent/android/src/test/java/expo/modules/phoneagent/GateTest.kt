package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GateTest {
  private val chat = App("com.chat", "Chat")
  private val gate = Gate("com.ddive", setOf(chat.packageName, "com.mibanco.app"))
  private val spot = Bounds(0, 0, 100, 100)

  private fun screen(vararg elements: Element, packageName: String = chat.packageName) =
    Screen(packageName, "Chat", elements.toList())

  private fun button(label: String, viewId: String = "") = Element(1, Role.BUTTON, label, spot, viewId)

  private fun tap(element: Element) = gate.check(Action.Tap(1), screen(element))

  @Test
  fun `deja pasar lo inofensivo`() {
    assertEquals(Verdict.Allow, tap(button("Cronómetro")))
    assertEquals(Verdict.Allow, gate.check(Action.Home, null))
    assertEquals(Verdict.Allow, gate.check(Action.Scroll(null, true), screen()))
    assertEquals(Verdict.Allow, gate.check(Action.OpenApp(chat), null))
  }

  @Test
  fun `confirma siempre antes de enviar, borrar, llamar o instalar`() {
    listOf("Enviar", "SEND", "Eliminar chat", "Llamar", "Instalar", "Publicar", "Permitir").forEach {
      assertTrue(it, tap(button(it)) is Verdict.Confirm)
    }
  }

  @Test
  fun `lo dudoso pide un permiso que puede valer para toda la tarea`() {
    listOf("Aceptar", "Compartir", "Responder", "Quitar").forEach { assertTrue(it, tap(button(it)) is Verdict.Ask) }
  }

  @Test
  fun `un sí en un aviso de borrar o de condiciones se confirma`() {
    listOf("¿Eliminar esta nota?", "Términos y condiciones").forEach { notice ->
      val dialog = screen(button("Aceptar"), Element(2, Role.TEXT, notice, spot))
      assertTrue(notice, gate.check(Action.Tap(1), dialog) is Verdict.Confirm)
    }
  }

  @Test
  fun `borrar un dígito en una calculadora no pregunta`() {
    val digits = (0..9).map { Element(it + 2, Role.BUTTON, "$it", spot) }
    assertEquals(Verdict.Allow, gate.check(Action.Tap(1), screen(button("Borrar"), *digits.toTypedArray())))
  }

  @Test
  fun `reconoce el botón por su nombre interno aunque no tenga texto`() {
    assertTrue(tap(button("", viewId = "btn_send")) is Verdict.Confirm)
    assertTrue(tap(button("Listo", viewId = "sendMessage")) is Verdict.Confirm)
  }

  @Test
  fun `un botón sin nombre siempre pregunta`() {
    assertTrue(tap(button("")) is Verdict.Ask)
    // Con un mensaje a medio escribir, podría ser el de enviar.
    val chat = screen(button(""), Element(2, Role.FIELD, "Mensaje", spot, value = "hola"))
    assertEquals(Risk.SEND, (gate.check(Action.Tap(1), chat) as Verdict.Confirm).risk)
  }

  @Test
  fun `un mensaje largo en una lista no cuenta como botón de enviar`() {
    val row = Element(1, Role.ITEM, "Ana · mañana te voy a enviar las fotos del viaje", spot)
    assertEquals(Verdict.Allow, tap(row))
  }

  @Test
  fun `abrir una fila no es publicar ni llamar, pero su botón sí`() {
    val row = Element(1, Role.ITEM, "Receta de pan", spot, viewId = "post_title")
    assertEquals(Verdict.Allow, tap(row))
    assertTrue(tap(row.copy(viewId = "call_button")) is Verdict.Confirm)
    assertTrue(tap(row.copy(viewId = "post_delete")) is Verdict.Confirm)
    assertTrue(tap(row.copy(label = "Publicar")) is Verdict.Confirm)
    assertTrue(tap(button("Listo", viewId = "post")) is Verdict.Confirm)
  }

  @Test
  fun `nunca paga ni compra`() {
    listOf("Pagar", "Comprar ahora", "Buy now", "Transferir", "Suscribirme").forEach {
      assertTrue(it, tap(button(it)) is Verdict.Deny)
    }
  }

  @Test
  fun `no toca ni lee apps que no marcaste`() {
    val other = screen(button("Hola"), packageName = "com.otra")
    assertTrue(gate.check(Action.Tap(1), other) is Verdict.Deny)
    assertFalse(gate.canSee(other))
    assertTrue(gate.check(Action.OpenApp(App("com.otra", "Otra")), null) is Verdict.Deny)
  }

  @Test
  fun `no se da permisos a sí mismo`() {
    val own = Gate("com.ddive", setOf("com.ddive"))
    assertTrue(own.check(Action.Tap(1), screen(button("Permitir"), packageName = "com.ddive")) is Verdict.Deny)
  }

  @Test
  fun `bancos, claves y ajustes están prohibidos aunque los marques`() {
    listOf(
      App("com.mibanco.app", "Mi Banco"),
      App("com.android.settings", "Ajustes"),
      App("com.google.android.permissioncontroller", "Permisos"),
      App("com.x8bit.bitwarden", "Bitwarden"),
      App("com.google.android.apps.walletnfcrel", "Billetera"),
      App("com.algo", "PayPal")
    ).forEach { assertTrue(it.label, Gate.isForbidden(it)) }
    assertTrue(gate.check(Action.OpenApp(App("com.mibanco.app", "Mi Banco")), null) is Verdict.Deny)
    assertFalse(Gate.isForbidden(App("com.google.android.deskclock", "Reloj")))
    assertFalse(Gate.isForbidden(App("com.google.android.apps.maps", "Maps")))
    assertFalse(Gate.isForbidden(App("com.google.android.keep", "Notas de Keep")))
    assertFalse(Gate.isForbidden(App("com.sec.android.app.popupcalculator", "Calculadora")))
  }

  @Test
  fun `no escribe contraseñas, códigos ni tarjetas`() {
    val normal = Element(1, Role.FIELD, "Mensaje", spot)
    assertEquals(Verdict.Allow, gate.check(Action.Type(1, "hola"), screen(normal)))
    assertTrue(gate.check(Action.Type(1, "4111 1111 1111 1111"), screen(normal)) is Verdict.Deny)
    assertTrue(gate.check(Action.Type(1, "1"), screen(normal.copy(label = "Código PIN"))) is Verdict.Deny)
    assertTrue(gate.check(Action.Type(1, "1"), screen(normal.copy(password = true))) is Verdict.Deny)
    val login = screen(button("Entrar"), Element(2, Role.FIELD, "Clave", spot, password = true))
    assertTrue(gate.check(Action.Tap(1), login) is Verdict.Deny)
  }

  @Test
  fun `Enter pasa sin preguntar solo en un buscador`() {
    val search = Element(1, Role.FIELD, "Buscar aquí", spot)
    val message = Element(2, Role.FIELD, "Mensaje", spot)
    assertEquals(Verdict.Allow, gate.check(Action.PressEnter, screen(search)))
    assertTrue(gate.check(Action.PressEnter, screen(search, message)) is Verdict.Ask)
    assertTrue(gate.check(Action.PressEnter, screen()) is Verdict.Ask)
    assertTrue(gate.check(Action.PressEnter, screen(message.copy(value = "hola"))) is Verdict.Confirm)
  }

  @Test
  fun `un teléfono no parece una tarjeta`() {
    assertFalse(Gate.looksLikeCard("809-555-1234"))
  }
}
