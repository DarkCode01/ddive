package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTest {
  @Test
  fun `en español, el país del teléfono va primero y no se repite`() {
    assertEquals(listOf("es-DO", "es-US", "es-ES", "es-MX", "es"), speechTags(Language.SPANISH, "DO"))
    assertEquals(listOf("es-US", "es-ES", "es-MX", "es"), speechTags(Language.SPANISH, "US"))
  }

  @Test
  fun `un teléfono en otro idioma o país igual oye español`() {
    listOf("GB", "FR", "").forEach { country ->
      assertTrue(speechTags(Language.SPANISH, country).all { it.startsWith("es") })
    }
  }

  @Test
  fun `el español es el idioma si no elegiste otro`() {
    assertEquals(Language.SPANISH, languageOf(null))
    assertEquals(Language.SPANISH, languageOf("fr"))
    assertEquals(Language.ENGLISH, languageOf("en"))
  }

  @Test
  fun `cada error tiene su mensaje, y solo los de idioma prueban otra variante`() {
    val unknown = explainSpeechError(99, Language.SPANISH)
    (1..13).forEach { assertFalse(explainSpeechError(it, Language.SPANISH) == unknown.replace("99", "$it")) }
    assertEquals(listOf(12, 13), (1..14).filter(::isLanguageProblem))
    assertTrue(explainSpeechError(13, Language.SPANISH).contains("español"))
  }
}
