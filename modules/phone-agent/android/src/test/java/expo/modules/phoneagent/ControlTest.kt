package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlTest {
  private var now = 10_000L
  private val control = Control { now }.apply { begin() }

  @Test
  fun `solo la tarjeta de corregir lo hace esperar, y cerrarla siempre lo suelta`() {
    assertFalse(control.paused)
    assertTrue(control.openCorrection())
    assertTrue(control.paused)
    // Tocar la barra otra vez no abre una segunda.
    assertFalse(control.openCorrection())
    control.closeCorrection()
    assertFalse(control.paused)
  }

  @Test
  fun `parar gana, y no deja nada esperando`() {
    control.openCorrection()
    control.stop()
    assertTrue(control.stopped)
    assertFalse(control.paused)
    assertFalse(control.openCorrection())
  }

  @Test
  fun `cada cambio se entrega una vez, y no pasa a la tarea siguiente`() {
    control.correct("uno")
    control.correct("dos")
    assertEquals(listOf("uno", "dos"), control.takeCorrections())
    assertTrue(control.takeCorrections().isEmpty())
    control.correct("tarde")
    control.begin()
    assertTrue(control.takeCorrections().isEmpty())
  }

  @Test
  fun `un toque tuyo espera un momento y se suelta solo`() {
    assertTrue(control.touched())
    assertTrue(control.paused)
    now += Control.YIELD_MS - 1
    // Si sigues tocando, sigue esperando.
    assertTrue(control.touched())
    now += Control.YIELD_MS - 1
    assertTrue(control.paused)
    now += 1
    assertFalse(control.paused)
  }

  @Test
  fun `los gestos del agente no lo detienen, ni los avisos que llegan tarde`() {
    val result = control.asOwn {
      assertFalse(control.touched())
      "listo"
    }
    assertEquals("listo", result)
    now += 300
    assertFalse(control.touched())
    assertFalse(control.paused)
    now += 300
    assertTrue(control.touched())
  }

  @Test
  fun `escribir en la tarjeta no alarga la espera`() {
    control.openCorrection()
    assertFalse(control.touched())
    control.closeCorrection()
    assertFalse(control.paused)
  }
}
