# Ddive

Agente personal para Android: lee la pantalla y toca por ti, con el modelo de IA que elijas. Usa OpenRouter con la llave de cada quien; el repo no lleva ninguna.

**Estado: fase 3 de 7.** Lee la pantalla y puede tocar, escribir y deslizar desde la pantalla de depuración. Todavía no llama a ningún modelo.

## Correrla en tu teléfono

Necesitas Node 22.13 o más nuevo, y Android Studio abierto al menos una vez para que instale el SDK de Android.

1. En el teléfono, activa **Opciones de desarrollador** (toca 7 veces el número de compilación) y luego **Depuración por USB**.
2. Conéctalo por USB y acepta el aviso que sale en su pantalla.
3. En la computadora:

```sh
npm install
npm run android
```

La primera compilación es la más lenta. Si dice que no encuentra el SDK, define `ANDROID_HOME` con la carpeta que muestra Android Studio en **Settings > Languages & Frameworks > Android SDK**.

**La fase 3 pasa si** lees el Reloj, anotas el número de «Cronómetro», lo escribes en **Manos**, tocas **Tocar en 5 segundos**, vuelves al Reloj y se abre solo.

Después de cambiar un archivo `.kt` hay que correr `npm run android` otra vez. Los cambios en TypeScript se ven solos con `npm start`.

## Dónde está cada cosa

- `app.config.ts`: nombre de la app e identificador de Android.
- `src/`: la interfaz, en TypeScript.
- `modules/phone-agent/src/PhoneAgentModule.ts`: lo que TypeScript puede pedirle a Kotlin.
- `modules/phone-agent/android/.../`: el lado de Kotlin, con comentarios que lo comparan con TypeScript.
  - `PhoneAgentModule.kt`: las funciones que ve TypeScript.
  - `AgentService.kt`: el servicio de accesibilidad.
  - `Action.kt` y `Hands.kt`: las acciones y cómo se hacen.
  - `ScreenReader.kt` y `Screen.kt`: convierten la pantalla en la lista.
- `android/`: la genera Expo en cada compilación y no se sube. No la edites a mano.
