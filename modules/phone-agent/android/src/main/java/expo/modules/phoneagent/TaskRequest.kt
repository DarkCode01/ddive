package expo.modules.phoneagent

import org.json.JSONObject

/** Qué tan rápido se mueve. No cambia lo que tarda el modelo en pensar. */
enum class Speed(val code: String, val pointerMs: Long, val quietMs: Long) {
  CALM("calm", 600, 700),
  NORMAL("normal", 280, 400),
  FAST("fast", 120, 220)
}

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
  val language: Language,
  /** Cómo te gusta que trabaje, en tus palabras. */
  val preferences: String,
  val speed: Speed,
  /** Se detiene si tocas la pantalla. */
  val pauseOnTouch: Boolean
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
        language = languageOf(wanted.optString("language")),
        preferences = wanted.optString("preferences").trim().take(1000),
        speed = Speed.entries.firstOrNull { it.code == wanted.optString("speed") } ?: Speed.NORMAL,
        pauseOnTouch = wanted.optBoolean("pauseOnTouch", true)
      )
    }
  }
}
