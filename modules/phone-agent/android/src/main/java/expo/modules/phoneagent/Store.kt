package expo.modules.phoneagent

import android.content.Context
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

  private companion object {
    const val ALLOWED = "allowed_packages"
  }
}
