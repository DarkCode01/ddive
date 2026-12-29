package expo.modules.phoneagent

import org.json.JSONArray
import org.json.JSONObject

/**
 * La tarea en curso, o la última. Vive en Kotlin para que no se pierda si la pantalla de la app se cierra.
 * `object` es un objeto único, como un módulo de TypeScript con estado.
 */
object Runs {
  /** Avisa a TypeScript de cada cambio. */
  @Volatile
  var onChange: ((String) -> Unit)? = null

  private var id = 0
  private var task = ""
  private var model = ""
  @Volatile
  var running = false
    private set
  /** true mientras se instala una versión nueva. */
  private var held = false
  private var outcome: Outcome? = null
  private val lines = mutableListOf<Line>()

  // `@Synchronized` deja entrar a un solo hilo a la vez.
  /** false si ya hay una tarea en curso, o si se está actualizando la app. */
  @Synchronized
  fun start(newTask: String, newModel: String): Boolean {
    if (running || held) return false
    id++
    task = newTask
    model = newModel
    running = true
    outcome = null
    lines.clear()
    tell()
    return true
  }

  /** No deja empezar tareas. false si ya hay una en curso. */
  @Synchronized
  fun hold(): Boolean {
    if (running) return false
    held = true
    return true
  }

  @Synchronized
  fun release() {
    held = false
  }

  @Synchronized
  fun add(line: Line) {
    lines += line
    tell()
  }

  @Synchronized
  fun finish(result: Outcome) {
    running = false
    outcome = result
    tell()
  }

  /** null si no se ha corrido nada. */
  @Synchronized
  fun json(): String? {
    if (id == 0) return null
    val run = JSONObject()
      .put("id", id)
      .put("task", task)
      .put("model", model)
      .put("running", running)
      .put("lines", JSONArray(lines.map { JSONObject().put("what", it.what).put("result", it.result).put("ok", it.ok) }))
    outcome?.let {
      run.put(
        "outcome",
        JSONObject()
          .put("status", it.status.name.lowercase())
          .put("message", it.message)
          .put("steps", it.steps)
          .put("costUsd", it.costUsd)
          .put("seconds", it.seconds)
      )
    }
    return run.toString()
  }

  private fun tell() {
    json()?.let { onChange?.invoke(it) }
  }
}
