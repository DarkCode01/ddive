package expo.modules.phoneagent

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import expo.modules.kotlin.Promise
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import org.json.JSONObject
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// `class A : B()` es `class A extends B` de TypeScript.
class PhoneAgentModule : Module() {

  // Un hilo aparte para lo que espera o tarda, así no se congela la app.
  private val worker = Executors.newSingleThreadExecutor()

  // Bajar una versión tarda, y no debe frenar lo demás.
  private val updates = Executors.newSingleThreadExecutor()

  // `?:` es `??`. Si no hay contexto, lanza un error que llega a TypeScript.
  private val context: Context
    get() = appContext.reactContext ?: throw Exceptions.ReactContextLost()

  // `fun x() = valor` es una función de una sola expresión, como `const x = () => valor`.
  // El bloque de abajo describe qué funciones verá TypeScript.
  override fun definition() = ModuleDefinition {
    Name("PhoneAgent")

    // TypeScript escucha este evento con addListener("onRun", ...).
    Events("onRun")

    OnCreate { Runs.onChange = { json -> sendEvent("onRun", mapOf("run" to json)) } }

    OnDestroy {
      Runs.onChange = null
      worker.shutdownNow()
      updates.shutdownNow()
    }

    Function("getPhoneInfo") {
      // `mapOf("a" to 1)` llega a TypeScript como el objeto `{ a: 1 }`.
      mapOf(
        "appName" to context.applicationInfo.loadLabel(context.packageManager).toString(),
        "manufacturer" to Build.MANUFACTURER,
        "model" to Build.MODEL,
        "androidVersion" to Build.VERSION.RELEASE,
        "apiLevel" to Build.VERSION.SDK_INT,
        "appVersion" to context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
      )
    }

    Function("isServiceOn") { AgentService.instance != null }

    Function("openAccessibilitySettings") {
      context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // Una función con `promise` devuelve una Promise en TypeScript.
    AsyncFunction("readScreen") { delaySeconds: Int, promise: Promise ->
      inBackground(promise) {
        Thread.sleep(delaySeconds * 1000L)
        val screen = service().read() ?: throw IllegalStateException(CANNOT_READ)
        screen.asText()
      }
    }

    AsyncFunction("listApps") { promise: Promise ->
      inBackground(promise) {
        installedApps(context).map {
          mapOf("packageName" to it.packageName, "label" to it.label, "forbidden" to Gate.isForbidden(it))
        }
      }
    }

    AsyncFunction("getAppIcon") { packageName: String, promise: Promise ->
      inBackground(promise, updates) { iconOf(context, packageName) }
    }

    Function("getAllowedApps") { Store(context).allowedPackages.toList() }

    Function("setAllowedApps") { packages: List<String> ->
      Store(context).allowedPackages = packages.toSet()
    }

    Function("getItem") { name: String -> Store(context).get("ui.$name") }

    Function("setItem") { name: String, value: String -> Store(context).set("ui.$name", value) }

    // La llave entra, pero no hay ninguna función que la devuelva.
    Function("hasKey") { KeyVault(context).hasKey }

    Function("saveKey") { key: String -> KeyVault(context).save(key.trim()) }

    Function("clearKey") { KeyVault(context).clear() }

    AsyncFunction("checkKey") { promise: Promise ->
      inBackground(promise) { OpenRouter.checkKey(savedKey()) }
    }

    // La versión nueva que hay en GitHub, como "0.4.1", o null si no hay.
    AsyncFunction("checkUpdate") { promise: Promise ->
      inBackground(promise, updates) { Updater(context).check()?.version }
    }

    AsyncFunction("installUpdate") { promise: Promise ->
      inBackground(promise, updates) {
        Updater(context).install()
        null
      }
    }

    Function("startTask") { task: String, remember: Boolean -> service().startTask(task, remember) }

    // Se llama después de cambiar el ajuste, para que el botón aparezca o se vaya enseguida.
    Function("refreshButton") { AgentService.instance?.refreshButton() }

    Function("stopTask") { AgentService.instance?.stop() }

    Function("getRun") { Runs.json() }

    AsyncFunction("listen") { promise: Promise ->
      Listener(context).listen(
        Store(context).language,
        onText = { promise.resolve(it) },
        onError = { promise.reject("ERR_PHONE_AGENT", it, null) }
      )
    }

    // Prueba una acción sin modelo, pero con los frenos puestos. `request` es JSON, como {"tool":"tap","id":3}.
    AsyncFunction("tryAction") { request: String, delaySeconds: Int, promise: Promise ->
      inBackground(promise) {
        tryAction(JSONObject(request), delaySeconds)
      }
    }
  }

  private fun tryAction(request: JSONObject, delaySeconds: Int): String {
    val service = service()
    if (Runs.running) throw IllegalStateException("Hay una tarea en curso.")
    val allowed = Store(context).allowedPackages
    val action = parseAction(request.optString("tool"), request, installedApps(context))
    val gate = Gate(context.packageName, allowed)
    service.begin("Probando en $delaySeconds segundos")
    try {
      repeat(delaySeconds * 10) {
        if (service.stopped) return "Lo paraste."
        Thread.sleep(100)
      }
      val screen = service.read() ?: throw IllegalStateException(CANNOT_READ)
      val what = action.describe(screen)
      val approvals = Approvals(service, ownWords = { "" }, messagesIn = { emptyList() })
      // `when` guarda en `result` el resultado y elige el mensaje según su tipo.
      return when (val result = Steps(service, gate, service, approvals).run(action, screen)) {
        StepResult.Done -> "Hecho: $what"
        is StepResult.NotDone -> "No se pudo: $what. ${result.why}"
        is StepResult.Denied -> "No permitido: $what, porque ${result.why}."
        StepResult.Refused -> "Dijiste que no: $what"
        StepResult.Stopped -> "Lo paraste."
      }
    } finally {
      service.end()
    }
  }

  private fun savedKey(): String =
    KeyVault(context).read() ?: throw IllegalStateException("Falta tu llave de OpenRouter, en Ajustes.")

  private fun service(): AgentService =
    AgentService.instance ?: throw IllegalStateException("Activa la app en Ajustes > Accesibilidad.")

  /** Corre `work` en el hilo aparte y entrega el resultado, o el error, a TypeScript. */
  private fun inBackground(promise: Promise, thread: ExecutorService = worker, work: () -> Any?) {
    thread.execute {
      try {
        promise.resolve(work())
      } catch (error: Exception) {
        promise.reject("ERR_PHONE_AGENT", error.message ?: "Error desconocido", error)
      }
    }
  }

  private companion object {
    const val CANNOT_READ = "No pude leer la pantalla. ¿Está bloqueado el teléfono?"
  }
}
