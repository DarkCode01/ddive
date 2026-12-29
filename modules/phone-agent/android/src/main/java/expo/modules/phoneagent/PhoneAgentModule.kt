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
import java.util.concurrent.Executors

// `class A : B()` es `class A extends B` de TypeScript.
class PhoneAgentModule : Module() {

  // Un hilo aparte para lo que espera o tarda, así no se congela la app.
  private val worker = Executors.newSingleThreadExecutor()

  // `?:` es `??`. Si no hay contexto, lanza un error que llega a TypeScript.
  private val context: Context
    get() = appContext.reactContext ?: throw Exceptions.ReactContextLost()

  // `fun x() = valor` es una función de una sola expresión, como `const x = () => valor`.
  // El bloque de abajo describe qué funciones verá TypeScript.
  override fun definition() = ModuleDefinition {
    Name("PhoneAgent")

    OnDestroy { worker.shutdownNow() }

    Function("getPhoneInfo") {
      // `mapOf("a" to 1)` llega a TypeScript como el objeto `{ a: 1 }`.
      mapOf(
        "appName" to context.applicationInfo.loadLabel(context.packageManager).toString(),
        "manufacturer" to Build.MANUFACTURER,
        "model" to Build.MODEL,
        "androidVersion" to Build.VERSION.RELEASE,
        "apiLevel" to Build.VERSION.SDK_INT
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

    Function("getAllowedApps") { Store(context).allowedPackages.toList() }

    Function("setAllowedApps") { packages: List<String> ->
      Store(context).allowedPackages = packages.toSet()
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
      // `when` guarda en `result` el resultado y elige el mensaje según su tipo.
      return when (val result = Steps(service, gate, service).run(action, screen)) {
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

  private fun service(): AgentService =
    AgentService.instance ?: throw IllegalStateException("Activa la app en Ajustes > Accesibilidad.")

  /** Corre `work` en el hilo aparte y entrega el resultado, o el error, a TypeScript. */
  private fun inBackground(promise: Promise, work: () -> Any?) {
    worker.execute {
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
