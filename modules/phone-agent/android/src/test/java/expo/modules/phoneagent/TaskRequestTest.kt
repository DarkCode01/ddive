package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskRequestTest {
  private val seesImages = """{"id":"a/b","name":"B","images":true,"reasoning":true}"""

  @Test
  fun `usa el modelo y las opciones guardadas`() {
    val request = TaskRequest.of(" Abre el reloj ", seesImages, """{"look":true,"speak":true,"language":"en","preferences":" Sé breve ","speed":"fast","pauseOnTouch":false}""")
    val wanted = TaskRequest(
      "Abre el reloj", "a/b", reasoning = true, look = true, speak = true, language = Language.ENGLISH,
      preferences = "Sé breve", speed = Speed.FAST, pauseOnTouch = false
    )
    assertEquals(wanted, request)
  }

  @Test
  fun `sin opciones guardadas no hay capturas ni voz`() {
    val request = TaskRequest.of("x", seesImages, null)
    assertFalse(request.look || request.speak)
    assertEquals(Language.SPANISH, request.language)
    assertEquals(Speed.NORMAL, request.speed)
    assertTrue(request.pauseOnTouch)
  }

  @Test
  fun `no manda capturas a un modelo que no las acepta`() {
    assertFalse(TaskRequest.of("x", """{"id":"a/b","images":false}""", """{"look":true}""").look)
  }

  @Test
  fun `sin modelo dice qué hacer`() {
    val error = assertThrows(IllegalStateException::class.java) { TaskRequest.of("x", null, null) }
    assertTrue(error.message!!.contains("elige un modelo"))
  }
}
