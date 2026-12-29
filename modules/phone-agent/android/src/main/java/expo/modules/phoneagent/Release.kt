package expo.modules.phoneagent

import org.json.JSONException
import org.json.JSONObject

// Las reglas para actualizar. Todo aquí es puro, para poder probarlo.

/** Una versión publicada en GitHub. */
data class Release(
  /** Como "0.4.0". */
  val version: String,
  /** Siempre sube. Es lo que Android compara para no volver atrás. */
  val build: Long,
  val url: String,
  /** Lo que GitHub dice que mide el archivo con SHA-256, si lo dice. */
  val sha256: String?
) {
  companion object {
    /** El único lugar de donde se baja una versión. */
    const val REPO = "DarkCode01/ddive"
    private const val DOWNLOADS = "https://github.com/$REPO/releases/download/"
    private const val FILE = "ddive.apk"
    private val TAG = Regex("v(\\d+\\.\\d+\\.\\d+)-(\\d{1,9})")

    /** Lee la respuesta de GitHub. null si no trae un instalador de este repo. */
    fun parse(json: String): Release? {
      val root = try {
        JSONObject(json)
      } catch (_: JSONException) {
        return null
      }
      if (root.optBoolean("draft") || root.optBoolean("prerelease")) return null
      val (version, build) = TAG.matchEntire(root.optString("tag_name"))?.destructured ?: return null
      val assets = root.optJSONArray("assets") ?: return null
      val file = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }.firstOrNull { it.optString("name") == FILE }
      val url = file?.optString("browser_download_url").orEmpty()
      if (!url.startsWith(DOWNLOADS)) return null
      val digest = file?.optString("digest").orEmpty()
      return Release(version, build.toLong(), url, digest.removePrefix("sha256:").takeIf { digest.startsWith("sha256:") })
    }
  }
}

/** Lo que identifica a un instalador: qué app es, qué versión, y con qué llaves está firmado. */
data class Signed(val packageName: String, val build: Long, val signers: Set<String>)

/** Por qué no se puede instalar `next` encima de `current`, o null si se puede. Android revisa lo mismo al final. */
fun problemUpdating(current: Signed, next: Signed?): String? = when {
  next == null -> "El archivo que bajó no es un instalador."
  next.packageName != current.packageName -> "El archivo que bajó es de otra app."
  next.signers.isEmpty() || next.signers != current.signers ->
    "La versión nueva está firmada con otra llave. Hay que instalarla a mano."
  next.build <= current.build -> "Ya tienes esa versión o una más nueva."
  else -> null
}
