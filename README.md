# Ddive

Agente personal para Android: lee la pantalla y toca por ti, con el modelo de IA que elijas. Usa OpenRouter con la llave de cada quien; el repo no lleva ninguna.

**Estado: en pruebas en un teléfono real.** Escribes o dictas qué quieres, y el modelo elige cada paso.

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

## Instalarla sin computadora

GitHub compila la app con cada cambio en `main` y publica una versión. En el teléfono, abre **Releases** en este repo, baja `ddive.apk` y ábrelo. Android te pedirá permitir instalaciones desde el navegador.

Después se actualiza sola: al abrirse busca una versión nueva y muestra **Actualizar**. La primera vez tienes que permitir que Ddive instale apps. También puedes buscar en **Ajustes > Versión**.

Solo instala versiones más nuevas, publicadas en este repo y firmadas con la misma llave que la que tienes. No se actualiza en medio de una tarea.

### La llave de firma

Se crea una sola vez, en tu computadora, con `bash scripts/crear-llave.sh`. Queda en `~/.ddive`, fuera del repo, y en los secretos de GitHub. Guarda una copia: sin ella, las versiones nuevas no se pueden instalar encima de la que tienes.

Mientras el repo no tenga la llave, GitHub no publica versiones. Deja el APK en **Actions > APK > Artifacts**, firmado con la llave de prueba de Expo, que es pública. Para pasar de una llave a otra hay que desinstalar la app una vez.

## La primera tarea

1. La app te lleva por tres pasos: el permiso de accesibilidad, tu llave de OpenRouter y las apps que puede usar. Marca el Reloj.
2. Toca el micrófono y di «Pon una alarma para mañana a las 7», o escríbelo. Revisa el texto y toca **Empezar**.
3. Mira cómo lo hace. La barra de abajo dice cada paso, y **Parar** lo corta.

El modelo se cambia en **Ajustes > Modelo**. Las últimas tareas quedan en el inicio, y tocar una la repite.

Crea la llave solo para esta app y ponle un tope de gasto en OpenRouter. Cada tarea se detiene sola a los 25 pasos, a los 5 minutos o a los US$0.50.

**La fase 5 pasa si** la alarma queda puesta y, al pedirle que use una app que no marcaste, dice que no puede.

## El botón flotante

Se activa en **Ajustes > Botón flotante**. Queda encima de cualquier app: tócalo, habla o escribe la tarea y toca **Empezar**. Puedes arrastrarlo, y se esconde mientras Ddive trabaja y con el teléfono bloqueado.

Usa el mismo modelo, los mismos frenos y los mismos topes que la app. Mientras trabaja sigue usando tu pantalla.

## Mientras trabaja

- **Corregirlo:** toca la barra, escribe o dicta el cambio y toca **Decirle**. Espera mientras la tarjeta está abierta, y al cerrarla sigue solo.
- **Tocar la pantalla:** te cede el paso unos 2 segundos desde tu último toque, vuelve a mirar y sigue solo.
- **Pararlo:** toca **Parar**.
- **Velocidad y preferencias:** en **Ajustes**. Lo que escribas en preferencias va con cada tarea.

La barra va abajo y se aparta del teclado, del campo donde se escribe, del botón de enviar y de lo que Ddive esté por tocar. Si no hay lugar, el gesto la atraviesa.

Después de cada paso, Ddive compara la pantalla de antes con la de ahora y le cuenta al modelo qué cambió. Si un paso no cambia nada dos veces, ya no lo repite, y si pasan varios turnos sin nada nuevo, termina y lo dice.

## Voz y capturas

- **Dictar:** llena el texto con el reconocedor de voz de tu teléfono, que puede mandar el audio a su proveedor. No empieza nada hasta que tocas **Empezar**.
- **Idioma:** se elige en **Ajustes > Voz** y no depende del idioma del teléfono. Si falta en el teléfono, se baja en los ajustes de voz de la app de Google.
- **Decir el resultado:** se activa en **Ajustes > Voz**.
- **Capturas:** vienen apagadas, piden Android 14 y se activan en **Ajustes > Modelo**. Solo se mandan de apps que marcaste, cuando el texto no alcanza, y nunca en una pantalla con contraseña. Tocar un punto de una captura te pide permiso, como cualquier paso dudoso.

## Comparar modelos

En **Ajustes > Comparar modelos** corres las mismas 10 tareas (`evals/tasks.json`) con el modelo que tengas elegido. Al terminar cada una, tú dices si lo logró, porque el modelo a veces dice «listo» sin serlo. Luego cambias de modelo y repites.

La tabla ordena por aciertos, y después por costo. Son tareas inofensivas en Reloj, Calculadora, Notas y Maps, pero crean una alarma y dos notas: bórralas antes de pasar al siguiente modelo.

Después de cambiar un archivo `.kt` hay que correr `npm run android` otra vez. Los cambios en TypeScript se ven solos con `npm start`.

Las pruebas de Kotlin corren en la computadora, sin teléfono: `cd android && ./gradlew :phone-agent:testDebugUnitTest`, después de haber compilado una vez.

## Ver las pantallas en un emulador

`.github/workflows/pantallas.yml` abre la app en un Android de GitHub, fotografía cada pantalla en claro y oscuro, y corre una tarea entera con un modelo de mentira. Se corre a mano desde **Actions**, o al subir una rama que empiece por `prueba-`. Para eso compila con `-Pescaparate`, que agrega `src/escaparate`. Ese código no entra en la app que se instala.

## Los frenos

Están en `Gate.kt`, en código. El modelo no los ve ni los puede cambiar.

- **Sin preguntar:** leer, deslizar, ir atrás y tocar en las apps que marcaste.
- **Una vez por tarea:** lo dudoso, como «Aceptar», «Compartir» o un botón sin nombre. Puedes decir que sí para toda la tarea.
- **Cada vez:** enviar algo que no dictaste, borrar, publicar, llamar, instalar y aceptar condiciones.
- **Nunca:** pagos y compras, contraseñas, tarjetas y códigos, bancos, gestores de claves, los ajustes de Android y los permisos.

**Mensajes:** si dijiste a quién y qué texto, y el chat abierto tiene ese nombre, solo se muestra 4 segundos antes de salir. Toca **No enviar** para pararlo, o cualquier otra parte de la pantalla para detener la cuenta y decidir con calma. Ddive compara el nombre y el texto con tus palabras, no con lo que diga el modelo ni la pantalla. Un mensaje que ya salió no se manda otra vez, y si no está claro si salió, te pregunta.

Deciden por el nombre de los botones, así que no son infalibles: una app puede llamar «Listo» a su botón de enviar. Marca solo apps donde un toque de más no te haga daño.

## Qué sale de tu teléfono

En cada paso se manda a OpenRouter la tarea, lo que ya se hizo y el texto que se ve en la app abierta, solo si la marcaste. Con las capturas activadas, a veces va también una imagen de esa app. La app pide proveedores que no recolecten datos. La llave se guarda cifrada con Android Keystore y ninguna función la devuelve a TypeScript.

## Dónde está cada cosa

- `app.config.ts`: nombre de la app e identificador de Android.
- `src/`: la interfaz, en TypeScript. El inicio está en `src/screens/` y Ajustes en `src/pages/`. Los colores están en `src/theme.ts`, y repetidos en `Pieces.kt`.
- `evals/tasks.json`: las 10 tareas de medición.
- `modules/phone-agent/src/PhoneAgentModule.ts`: lo que TypeScript puede pedirle a Kotlin.
- `modules/phone-agent/android/.../`: el lado de Kotlin, con comentarios que lo comparan con TypeScript.
  - `PhoneAgentModule.kt`: las funciones que ve TypeScript.
  - `AgentService.kt`: el servicio de accesibilidad.
  - `AgentLoop.kt`: el ciclo de mirar, preguntar al modelo, revisar los frenos y actuar.
  - `OpenRouter.kt`: lo que se le manda al modelo y cómo se lee su respuesta.
  - `KeyVault.kt` y `Runs.kt`: la llave cifrada y la tarea en curso.
  - `Voice.kt`, `Speech.kt` y `Camera.kt`: dictar, hablar y tomar capturas.
  - `Release.kt` y `Updater.kt`: buscar, revisar e instalar versiones nuevas.
  - `Launcher.kt`: el botón flotante, y la tarjeta para dar o corregir una tarea.
  - `Gate.kt`, `Approvals.kt` y `Steps.kt`: los frenos, tus permisos y el paso completo.
  - `Control.kt`: Parar, y cuándo te cede el paso.
  - `Progress.kt`: qué cambió después de cada paso, y cuándo está dando vueltas.
  - `Overlay.kt`, `Pointer.kt` y `Pieces.kt`: la barra, las preguntas, la gota y sus colores.
  - `BarPlace.kt`: dónde se pone la barra para no estorbar.
  - `assets/fonts/`: la letra Gabarito, con licencia SIL Open Font.
  - `Action.kt` y `Hands.kt`: las acciones y cómo se hacen.
  - `ScreenReader.kt` y `Screen.kt`: convierten la pantalla en la lista.
- `android/`: la genera Expo en cada compilación y no se sube. No la edites a mano.
