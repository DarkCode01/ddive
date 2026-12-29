package expo.modules.phoneagent

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import expo.modules.kotlin.Promise
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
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
        val snapshot = service().readScreen() ?: throw IllegalStateException("No pude leer la pantalla. ¿Está bloqueado el teléfono?")
        snapshot.screen.asText()
      }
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
}
