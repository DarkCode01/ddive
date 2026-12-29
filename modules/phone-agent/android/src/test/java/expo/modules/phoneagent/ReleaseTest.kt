package expo.modules.phoneagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseTest {
  private val url = "https://github.com/DarkCode01/ddive/releases/download/v0.4.1-12/ddive.apk"

  private fun json(tag: String = "v0.4.1-12", url: String = this.url, name: String = "ddive.apk", more: String = "") =
    """{"tag_name":"$tag"$more,"assets":[{"name":"notas.txt","browser_download_url":"x"},
      {"name":"$name","browser_download_url":"$url","digest":"sha256:abc"}]}"""

  @Test
  fun `lee la versión publicada`() {
    assertEquals(Release("0.4.1", 12, url, "abc"), Release.parse(json()))
  }

  @Test
  fun `no acepta archivos de otro lugar, borradores ni etiquetas raras`() {
    listOf(
      json(url = "https://github.com/otro/ddive/releases/download/v0.4.1-12/ddive.apk"),
      json(url = "http://github.com/DarkCode01/ddive/releases/download/v0.4.1-12/ddive.apk"),
      json(url = "https://github.com.malo.com/DarkCode01/ddive/releases/download/a/ddive.apk"),
      json(name = "otra.apk"),
      json(tag = "v0.4.1"),
      json(tag = "nueva"),
      json(more = ",\"prerelease\":true"),
      json(more = ",\"draft\":true"),
      "{}",
      "<html>"
    ).forEach { assertNull(it, Release.parse(it)) }
  }

  @Test
  fun `solo se instala encima una versión más nueva de esta app, con la misma llave`() {
    val current = Signed("com.darkcode01.ddive", 11, setOf("a"))
    assertNull(problemUpdating(current, current.copy(build = 12)))
    listOf(
      null,
      current,
      current.copy(build = 10),
      current.copy(build = 12, packageName = "com.otra"),
      current.copy(build = 12, signers = setOf("b")),
      current.copy(build = 12, signers = setOf("a", "b")),
      current.copy(build = 12, signers = emptySet())
    ).forEach { assertNotNull(it.toString(), problemUpdating(current, it)) }
  }

  @Test
  fun `mientras se actualiza no empieza una tarea, ni al revés`() {
    assertEquals(true, Runs.hold())
    assertEquals(false, Runs.start("x", "m"))
    Runs.release()
    assertEquals(true, Runs.start("x", "m"))
    assertEquals(false, Runs.hold())
    Runs.finish(Outcome(Status.DONE, "", 0, 0.0, 0.0))
    assertEquals(true, Runs.hold())
    Runs.release()
  }
}
