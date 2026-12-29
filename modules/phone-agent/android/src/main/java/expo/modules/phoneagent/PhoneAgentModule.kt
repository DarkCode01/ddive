package expo.modules.phoneagent

import android.os.Build
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

// `class A : B()` es `class A extends B` de TypeScript.
class PhoneAgentModule : Module() {

  // `fun x() = valor` es una función de una sola expresión, como `const x = () => valor`.
  // El bloque de abajo describe qué funciones verá TypeScript.
  override fun definition() = ModuleDefinition {
    Name("PhoneAgent")

    // `{ who: String -> ... }` es una lambda: `(who: string) => ...`.
    // La última línea es lo que devuelve; no se escribe `return`.
    Function("hello") { who: String ->
      "Hola, $who. Esto viene de Kotlin." // `$who` es `${who}` en TypeScript
    }

    Function("getPhoneInfo") {
      // `?:` es `??`. Si no hay contexto, lanza un error que llega a TypeScript.
      val context = appContext.reactContext ?: throw Exceptions.ReactContextLost()

      // `mapOf("a" to 1)` llega a TypeScript como el objeto `{ a: 1 }`.
      mapOf(
        "appName" to context.applicationInfo.loadLabel(context.packageManager).toString(),
        "manufacturer" to Build.MANUFACTURER,
        "model" to Build.MODEL,
        "androidVersion" to Build.VERSION.RELEASE,
        "apiLevel" to Build.VERSION.SDK_INT
      )
    }
  }
}
