package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

/**
 * El servicio que Android conecta cuando activas la app en Ajustes > Accesibilidad.
 * Vive aunque la pantalla de la app esté cerrada, y por eso aquí va todo lo que usa el teléfono.
 */
class AgentService : AccessibilityService(), Phone, Human, Overlay.Events {
  // `by lazy` crea el valor la primera vez que se usa.
  private val reader by lazy { ScreenReader(this) }
  private val hands by lazy { Hands(this, frontPackage = { reader.frontPackage() }, stopped = { stopped }) }

  private val camera by lazy { Camera(this) }
  private val speaker = lazy { Speaker(this) }

  private val overlay by lazy { Overlay(this, this) }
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
  override var paused = false
    private set

  private val corrections = ConcurrentLinkedQueue<String>()

  @Volatile
  private var brain: OpenRouter? = null

  // Los de la tarea en curso.
  @Volatile
  private var speed = Speed.NORMAL

  @Volatile
  private var pauseOnTouch = false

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
    paused = false
    corrections.clear()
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

  override fun pointAt(place: Bounds) = overlay.pointAt(place, speed.pointerMs)

  override fun onStop() = stop()

  override fun onResume() {
    if (!paused || brain == null) return
    overlay.showStatus("Sigo donde iba")
    paused = false
  }

  /** Tocaste la barra: se detiene mientras escribes o dictas el cambio. */
  override fun onSteer() {
    if (brain == null) return
    pause()
    launcher.steer { change ->
      if (brain == null) throw IllegalStateException("La tarea ya terminó.")
      corrections += change
      onResume()
    }
  }

  /** Si tocas la pantalla, el control es tuyo hasta que digas que siga. */
  override fun onScreenTouched() {
    if (pauseOnTouch && brain != null && SystemClock.uptimeMillis() > hands.touchingUntil) pause()
  }

  private fun pause() {
    if (stopped) return
    paused = true
    overlay.showPaused()
  }

  override fun takeCorrections(): List<String> = generateSequence { corrections.poll() }.toList()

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
    speed = request.speed
    pauseOnTouch = request.pauseOnTouch
    thread(name = "agente") {
      val outcome = try {
        val allowed = Store(this).allowedPackages
        val apps = installedApps(this).filter { it.packageName in allowed && !Gate.isForbidden(it) }
        val openRouter = OpenRouter(key, request.model, request.reasoning, request.preferences).also { brain = it }
        val gate = Gate(packageName, allowed)
        val loop = AgentLoop(this, this, openRouter, gate, apps, canLook = request.look, log = Runs::add) { text ->
          if (!paused) overlay.showStatus(text)
        }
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
    overlay.ask("Necesito saber algo", question, options) { stopped || paused }?.let { options[it] }

  override fun askPermission(what: String, reason: String): Permission {
    val options = listOf("Sí, en toda esta tarea", "Solo esta vez", "No")
    return when (askThenWait("¿Puedo hacer esto?", "$what: $reason.", options)) {
      0 -> Permission.TASK
      1 -> Permission.ONCE
      else -> Permission.NO
    }
  }

  override fun confirm(what: String, reason: String): Boolean =
    askThenWait("¿Lo hago?", "$what: $reason.", listOf("Sí, hazlo", "No")) == 0

  override fun confirmSend(send: Send, warning: String?): Boolean {
    val to = if (send.to.isEmpty()) "No sé a quién va: revisa el chat." else "En «${send.to}»:"
    val text = listOfNotNull(warning, to, quoted(send.text)).joinToString("\n")
    return askThenWait("¿Envío este mensaje?", text, listOf("Enviar", "No")) == 0
  }

  override fun reviewSend(send: Send): Boolean =
    askThenWait("Enviando en «${send.to}»", quoted(send.text), listOf("Enviar ya", "No enviar"), seconds = 4, countdown = true) == 0

  /** Un texto muy largo empujaría los botones fuera de la pantalla. */
  private fun quoted(text: String) =
    if (text.length <= 400) "«$text»" else "«${text.take(400)}…» Son ${text.length} letras: revisa el resto en el chat."

  private fun askThenWait(
    title: String,
    text: String,
    options: List<String>,
    seconds: Int = 60,
    countdown: Boolean = false
  ): Int? {
    val answer = overlay.ask(title, text, options, seconds, countdown) { stopped || paused }
    // La tarjeta tarda un momento en irse, y un gesto no debe caer sobre ella.
    Thread.sleep(300)
    return answer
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
    Thread.sleep(speed.quietMs * 3 / 4)
    while (SystemClock.uptimeMillis() - lastChange < speed.quietMs && SystemClock.uptimeMillis() - start < 3000) {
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
