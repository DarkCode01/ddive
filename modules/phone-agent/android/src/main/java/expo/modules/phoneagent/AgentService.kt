package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import kotlin.concurrent.thread

/**
 * El servicio que Android conecta cuando activas la app en Ajustes > Accesibilidad.
 * Vive aunque la pantalla de la app esté cerrada, y por eso aquí va todo lo que usa el teléfono.
 */
class AgentService : AccessibilityService(), Phone, Human {
  // `by lazy` crea el valor la primera vez que se usa.
  private val reader by lazy { ScreenReader(this) }
  private val hands by lazy { Hands(this, frontPackage = { reader.frontPackage() }, stopped = { stopped }) }

  private val camera by lazy { Camera(this) }
  private val speaker = lazy { Speaker(this) }

  private val overlay by lazy { Overlay(this) { stop() } }
  private val launcher by lazy { Launcher(this) { startTask(it) } }

  // Con el teléfono bloqueado no hay botón: aparecería encima del bloqueo. Al apagar la pantalla se quita
  // siempre, porque Android puede tardar unos segundos en bloquear.
  private val screenWatcher = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      if (intent.action == Intent.ACTION_SCREEN_OFF) launcher.show(false) else refreshButton()
    }
  }

  // true mientras hay una tarea o una prueba, para que el botón no estorbe.
  @Volatile
  private var busy = false

  // La última lectura: los números de una acción se refieren a ella.
  private var snapshot: ScreenReader.Snapshot? = null

  @Volatile
  override var stopped = false
    private set

  @Volatile
  private var brain: OpenRouter? = null

  // `@Volatile` hace que todos los hilos vean el último valor.
  @Volatile
  private var lastChange = 0L

  override fun onServiceConnected() {
    instance = this
    val changes = IntentFilter().apply {
      addAction(Intent.ACTION_SCREEN_OFF)
      addAction(Intent.ACTION_SCREEN_ON)
      addAction(Intent.ACTION_USER_PRESENT)
    }
    registerReceiver(screenWatcher, changes)
    refreshButton()
  }

  override fun onUnbind(intent: Intent?): Boolean {
    instance = null
    unregisterReceiver(screenWatcher)
    stop()
    end()
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    instance = null
    if (speaker.isInitialized()) speaker.value.close()
    super.onDestroy()
  }

  /** Android avisa aquí cada vez que cambia algo en pantalla. */
  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event?.packageName?.toString() != packageName) lastChange = SystemClock.uptimeMillis()
  }

  override fun onInterrupt() {}

  /** Empieza un trabajo: aparece la barra con el botón Parar. */
  fun begin(status: String) {
    stopped = false
    busy = true
    refreshButton()
    overlay.showStatus(status)
  }

  /** Termina el trabajo y quita la barra. */
  fun end() {
    overlay.hide()
    busy = false
    refreshButton()
  }

  /** Muestra u oculta el botón flotante, según Ajustes y lo que esté pasando. */
  fun refreshButton() {
    launcher.show(instance != null && Store(this).buttonOn && !busy && !locked)
  }

  override val locked: Boolean get() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

  override fun rest() = Thread.sleep(300)

  override fun pointAt(place: Bounds) = overlay.pointAt(place)

  /** Lo llama el botón Parar. El hilo que trabaja lo ve antes de su próximo paso. */
  fun stop() {
    stopped = true
    // La llamada en curso se corta en otro hilo: Android no deja usar la red desde el principal.
    brain?.let { thread { it.cancel() } }
  }

  /** Corre la tarea en su propio hilo, con lo elegido en Ajustes. Lo que va pasando queda en Runs. */
  fun startTask(task: String) {
    val request = Store(this).let { TaskRequest.of(task, it.get("ui.model"), it.get("ui.options")) }
    val key = KeyVault(this).read() ?: throw IllegalStateException("Falta tu llave de OpenRouter, en Ajustes.")
    if (!Runs.start(request.task, request.model)) throw IllegalStateException("Ya hay una tarea en curso.")
    begin("Empezando")
    thread(name = "agente") {
      val outcome = try {
        val allowed = Store(this).allowedPackages
        val apps = installedApps(this).filter { it.packageName in allowed && !Gate.isForbidden(it) }
        val openRouter = OpenRouter(key, request.model, request.reasoning).also { brain = it }
        val gate = Gate(packageName, allowed)
        val loop = AgentLoop(this, this, openRouter, gate, apps, canLook = request.look, log = Runs::add, announce = overlay::showStatus)
        loop.run(request.task)
      } catch (error: Exception) {
        // Pase lo que pase, la tarea se cierra y la barra se quita.
        if (stopped) Outcome(Status.STOPPED, "Lo paraste.", 0, 0.0, 0.0)
        else Outcome(Status.FAILED, "Algo falló en la app: ${error.message ?: error.javaClass.simpleName}", 0, 0.0, 0.0)
      }
      brain = null
      Runs.finish(outcome)
      overlay.showResult(outcome.message, good = outcome.status == Status.DONE)
      busy = false
      refreshButton()
      if (request.speak) speaker.value.say(outcome.message, request.language)
    }
  }

  override fun choose(question: String, options: List<String>): String? =
    overlay.ask("Necesito saber algo", question, options) { stopped }?.let { options[it] }

  override fun approve(what: String, reason: String): Boolean {
    val answer = overlay.ask("¿Me das permiso?", "$what: $reason.", listOf("Permitir", "No")) { stopped }
    // La tarjeta tarda un momento en irse, y un gesto no debe caer sobre ella.
    Thread.sleep(300)
    return answer == 0
  }

  /** null si el teléfono está bloqueado o no hay una app al frente. */
  override fun read(): Screen? {
    snapshot = if (locked) null else reader.read()
    return snapshot?.screen
  }

  override fun capture(): Picture? = snapshot?.let { camera.capture(it.windowId, it.window) }

  override fun perform(action: Action): String? = hands.perform(action, snapshot)

  /** Espera a que la pantalla se quede quieta, con un tope para apps que nunca paran de moverse. */
  override fun settle() {
    val start = SystemClock.uptimeMillis()
    Thread.sleep(300)
    while (SystemClock.uptimeMillis() - lastChange < 400 && SystemClock.uptimeMillis() - start < 3000) {
      Thread.sleep(50)
    }
  }

  companion object {
    /** El servicio conectado, o null si no está activado. Android decide cuándo crearlo. */
    @Volatile
    var instance: AgentService? = null
      private set
  }
}
