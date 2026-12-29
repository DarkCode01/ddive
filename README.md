# Ddive

Agente personal para Android: lee la pantalla y toca por ti, con el modelo de IA que elijas. Usa OpenRouter con la llave de cada quien; el repo no lleva ninguna.

**Estado: fase 4 de 7.** Lee la pantalla y puede tocar, escribir y deslizar desde la pantalla de depuración, con los frenos puestos. Todavía no llama a ningún modelo.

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

**La fase 4 pasa si**, con el Reloj marcado en **Ajustes**:

- Al tocar un número en **Manos**, sale arriba una barra con **Parar**, y ese botón corta la espera.
- Al tocar un botón como «Eliminar» de una alarma, te pide permiso antes de hacerlo.
- En una app que no marcaste, no hace nada.

Después de cambiar un archivo `.kt` hay que correr `npm run android` otra vez. Los cambios en TypeScript se ven solos con `npm start`.

Las pruebas de Kotlin corren en la computadora, sin teléfono: `cd android && ./gradlew :phone-agent:testDebugUnitTest`, después de haber compilado una vez.

## Los frenos

Están en `Gate.kt`, en código. El modelo no los ve ni los puede cambiar.

- **Sin preguntar:** leer, deslizar, ir atrás y tocar en las apps que marcaste.
- **Pregunta siempre:** enviar, publicar, borrar, llamar, compartir, instalar, aceptar, y cualquier botón sin nombre.
- **Nunca:** pagos y compras, contraseñas, tarjetas y códigos, bancos, gestores de claves, los ajustes de Android y los permisos.

Deciden por el nombre de los botones, así que no son infalibles: una app puede llamar «Listo» a su botón de enviar. Marca solo apps donde un toque de más no te haga daño.

## Dónde está cada cosa

- `app.config.ts`: nombre de la app e identificador de Android.
- `src/`: la interfaz, en TypeScript.
- `modules/phone-agent/src/PhoneAgentModule.ts`: lo que TypeScript puede pedirle a Kotlin.
- `modules/phone-agent/android/.../`: el lado de Kotlin, con comentarios que lo comparan con TypeScript.
  - `PhoneAgentModule.kt`: las funciones que ve TypeScript.
  - `AgentService.kt`: el servicio de accesibilidad.
  - `Gate.kt`, `Steps.kt` y `Overlay.kt`: los frenos, el paso completo y lo que se ve encima de otras apps.
  - `Action.kt` y `Hands.kt`: las acciones y cómo se hacen.
  - `ScreenReader.kt` y `Screen.kt`: convierten la pantalla en la lista.
- `android/`: la genera Expo en cada compilación y no se sube. No la edites a mano.
