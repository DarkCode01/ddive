package expo.modules.phoneagent

import org.json.JSONObject

/** Una tarea con el modelo y los ajustes que elegiste, venga de la app o del botón flotante. */
data class TaskRequest(
  val task: String,
  val model: String,
  /** Si el modelo acepta el ajuste de razonamiento. */
  val reasoning: Boolean,
  /** Permite capturas. */
  val look: Boolean,
  /** Dice el resultado en voz alta. */
  val speak: Boolean,
  /** El idioma de la voz. */
  val language: Language
) {
  companion object {
    /** `model` y `options` son el JSON que guarda la pantalla de Ajustes. null si nunca se guardaron. */
    fun of(task: String, model: String?, options: String?): TaskRequest {
      val chosen = JSONObject(model ?: throw IllegalStateException("Abre la app y elige un modelo en Ajustes."))
      val wanted = JSONObject(options ?: "{}")
      return TaskRequest(
        task = task.trim(),
        model = chosen.getString("id"),
        reasoning = chosen.optBoolean("reasoning"),
        look = wanted.optBoolean("look") && chosen.optBoolean("images"),
        speak = wanted.optBoolean("speak"),
        language = languageOf(wanted.optString("language"))
      )
    }
  }
}
