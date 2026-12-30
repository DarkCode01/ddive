package expo.modules.phoneagent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Guarda cosas pequeñas en el teléfono, como `localStorage`. Se borra al desinstalar. */
class Store(context: Context) {
  private val preferences = context.getSharedPreferences("phone_agent", Context.MODE_PRIVATE)

  fun get(key: String): String? = preferences.getString(key, null)

  fun set(key: String, value: String?) {
    val editor = preferences.edit()
    if (value == null) editor.remove(key) else editor.putString(key, value)
    editor.apply()
  }

  /** Las apps que marcaste. Se guardan los nombres de paquete, uno por línea. */
  var allowedPackages: Set<String>
    get() = get(ALLOWED).orEmpty().lines().filter { it.isNotEmpty() }.toSet()
    set(value) = set(ALLOWED, value.joinToString("\n"))

  /** El idioma en que hablas, según Ajustes. */
  val language: Language get() = languageOf(JSONObject(get("ui.options") ?: "{}").optString("language"))

  /** Si quieres el botón flotante. Lo guarda la pantalla de Ajustes. */
  val buttonOn: Boolean get() = get("ui.button") == "true"

  /** Claro u oscuro, si lo elegiste en Ajustes. null si sigue al teléfono. */
  val night: Boolean?
    get() = when (get("ui.theme")) {
      "\"dark\"" -> true
      "\"light\"" -> false
      else -> null
    }

  /** Pone la tarea de primera entre las últimas que pediste, para repetirlas con un toque. */
  fun remember(task: String) {
    val saved = JSONArray(get(RECENT) ?: "[]")
    val tasks = listOf(task) + (0 until saved.length()).map(saved::getString).filter { it != task }
    set(RECENT, JSONArray(tasks.take(3)).toString())
  }

  private companion object {
    const val RECENT = "ui.recent"
    const val ALLOWED = "allowed_packages"
  }
}
