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
class AgentService : AccessibilityService(), Phone, Human, Overlay.Events {
  // `by lazy` crea el valor la primera vez que se usa.
  internal val reader by lazy { ScreenReader(this) }
  private val hands by lazy { Hands(this, frontPackage = { reader.frontPackage() }, stopped = { stopped }, around = ::ownGesture) }

  private val camera by lazy { Camera(this) }
  private val speaker = lazy { Speaker(this) }

  internal val overlay by lazy { Overlay(this, this) }
  internal val launcher by lazy { Launcher(this) { startTask(it) } }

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

  // Los campos de esa lectura, para que la barra no los tape.
  @Volatile
  internal var writingRow = emptyList<Bounds>()
    private set

  // La última lectura: los números de una acción se refieren a ella.
  private var snapshot: ScreenReader.Snapshot? = null

  private val control = Control(SystemClock::uptimeMillis)
  override val stopped: Boolean get() = control.stopped
  override val paused: Boolean get() = control.paused
  override fun takeCorrections(): List<String> = control.takeCorrections()

  @Volatile
  private var brain: OpenRouter? = null

  // La de la tarea en curso.
  @Volatile
  private var speed = Speed.NORMAL

  @Volatile
  private var lastChange = 0L

  private var watching = false

  override fun onServiceConnected() {
    instance = this
    val changes = IntentFilter().apply {
      addAction(Intent.ACTION_SCREEN_OFF)
      addAction(Intent.ACTION_SCREEN_ON)
      addAction(Intent.ACTION_USER_PRESENT)
    }
    registerReceiver(screenWatcher, changes)
    watching = true
    refreshButton()
  }

  override fun onUnbind(intent: Intent?): Boolean {
    instance = null
    // Android puede soltar el servicio antes de terminar de conectarlo.
    if (watching) unregisterReceiver(screenWatcher)
    watching = false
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
    // Se abrió o se cerró una ventana, por ejemplo el teclado.
    if (event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
      launcher.keyboardAt(reader.keyboardTop())
      if (busy) overlay.arrange(room())
    }
  }

  override fun onInterrupt() {}

  /** Empieza un trabajo: aparece la barra con el botón Parar. */
  fun begin(status: String) {
    control.begin()
    busy = true
    refreshButton()
    // Con el teclado ya abierto, la barra tiene que aparecer encima de él.
    writingRow = emptyList()
    overlay.arrange(room())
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

  /** Aparta la barra si está en medio, y desliza la gota hasta ahí. */
  override fun pointAt(place: Bounds) {
    overlay.arrange(room(target = place))
    overlay.pointAt(place, speed.pointerMs)
  }

  private fun room(target: Bounds? = null): Room {
    val edges = Pieces(this).edges()
    val bottom = minOf(edges.bottom, reader.keyboardTop() ?: edges.bottom)
    return Room(edges.top, bottom, writingRow, target)
  }

  override fun onStop() = stop()

  /** Tocaste la barra: espera mientras escribes o dictas el cambio, y al cerrar la tarjeta sigue solo. */
  override fun onSteer() {
    if (brain == null || !control.openCorrection()) return
    overlay.coverBar(true)
    launcher.steer(onChange = control::correct, onStop = ::stop) {
      control.closeCorrection()
      overlay.coverBar(false)
      if (brain != null && !stopped) overlay.showStatus("Sigo")
    }
  }

  /** Si tocas la pantalla te cede el paso un momento, y después vuelve a mirar y sigue. */
  override fun onScreenTouched() {
    if (brain != null && control.touched()) overlay.showStatus("Sigo en un momento")
  }

  private fun ownGesture(x: Int, y: Int, gesture: () -> String?): String? =
    control.asOwn { overlay.underBar(x, y, gesture) }

  /** Lo llama el botón Parar. El hilo que trabaja lo ve antes de su próximo paso. */
  fun stop() {
    control.stop()
    launcher.stopSteering()
    // La llamada en curso se corta en otro hilo: Android no deja usar la red desde el principal.
    brain?.let { thread { it.cancel() } }
  }

  /**
   * Corre la tarea en su propio hilo, con lo elegido en Ajustes. Lo que va pasando queda en Runs.
   * `remember` la deja entre las últimas, para repetirla.
   */
  fun startTask(task: String, remember: Boolean = true) {
    val request = Store(this).let { TaskRequest.of(task, it.get("ui.model"), it.get("ui.options")) }
    val key = KeyVault(this).read() ?: throw IllegalStateException("Falta tu llave de OpenRouter, en Ajustes.")
    if (!Runs.start(request.task, request.model)) throw IllegalStateException("Hay una tarea en curso, o Ddive se está actualizando.")
    if (remember) Store(this).remember(request.task)
    begin("Empezando")
    speed = request.speed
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
    overlay.ask(Card(question, options.map { Option(it) })) { stopped || paused }?.let { options[it] }

  override fun askPermission(what: String, reason: String): Permission {
    val options = listOf(Option("Sí, en toda esta tarea", Option.Look.MAIN), Option("Solo esta vez"), Option("No"))
    return when (askThenWait(Card(asQuestion(what), options, detail = asSentence(reason)))) {
      0 -> Permission.TASK
      1 -> Permission.ONCE
      else -> Permission.NO
    }
  }

  override fun confirm(what: String, reason: String): Boolean {
    val erases = Gate.erases(what)
    val options =
      if (erases) listOf(Option("No, déjalo"), Option("Sí, bórralo", Option.Look.DANGER))
      else listOf(Option("No"), Option("Sí, hazlo", Option.Look.DANGER))
    val icon = if (erases) R.drawable.ddive_trash else R.drawable.ddive_alert
    val detail = asSentence(reason) + " Quizá no se pueda deshacer."
    return askThenWait(Card(asQuestion(what), options, detail, icon = icon)) == 1
  }

  override fun confirmSend(send: Send, warning: String?): Boolean {
    val detail = listOfNotNull(warning, "Revisa el chat antes de enviarlo.".takeIf { send.to.isEmpty() }, lengthOf(send.text))
    val options = listOf(Option("No enviar"), Option("Enviar", Option.Look.MAIN))
    val card = Card(receiverOf(send), options, detail.joinToString(" ").ifEmpty { null }, message = shorten(send.text))
    return askThenWait(card) == 1
  }

  override fun reviewSend(send: Send): Boolean {
    val options = listOf(Option("No enviar"), Option("Enviar ya", Option.Look.MAIN))
    return askThenWait(Card(receiverOf(send), options, lengthOf(send.text), shorten(send.text), countdown = 4)) == 1
  }

  /** De "Tocar "Eliminar"" a "¿Puedo tocar “Eliminar”?". */
  private fun asQuestion(what: String) =
    "¿Puedo ${what.replaceFirstChar { it.lowercase() }.replace(Regex("\"([^\"]*)\""), "“$1”")}?"

  private fun asSentence(reason: String) = reason.replaceFirstChar { it.uppercase() }.trimEnd('.') + "."

  private fun receiverOf(send: Send): String {
    val app = snapshot?.screen?.appName.orEmpty()
    return if (send.to.isEmpty()) "No sé a quién va" else "Para ${send.to}" + if (app.isEmpty()) "" else ", en $app"
  }

  // Un texto muy largo empujaría los botones fuera de la pantalla.
  private fun shorten(text: String) = if (text.length <= MAX_SHOWN) text else "${text.take(MAX_SHOWN)}…"

  private fun lengthOf(text: String): String? =
    if (text.length <= MAX_SHOWN) null else "Son ${text.length} letras: lee el resto en el chat."

  private fun askThenWait(card: Card): Int? {
    val answer = overlay.ask(card) { stopped || paused }
    // La tarjeta tarda un momento en irse, y un gesto no debe caer sobre ella.
    Thread.sleep(300)
    return answer
  }

  /** null si el teléfono está bloqueado o no hay una app al frente. */
  override fun read(): Screen? {
    snapshot = if (locked) null else reader.read()
    val screen = snapshot?.screen
    writingRow = screen?.writingRow().orEmpty()
    if (busy) overlay.arrange(room())
    return screen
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
    private const val MAX_SHOWN = 400

    /** El servicio conectado, o null si no está activado. Android decide cuándo crearlo. */
    @Volatile
    var instance: AgentService? = null
      private set
  }
}
