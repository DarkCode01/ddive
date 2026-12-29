package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * El servicio que Android conecta cuando activas la app en Ajustes > Accesibilidad.
 * Vive aunque la pantalla de la app esté cerrada, y por eso aquí va todo lo que usa el teléfono.
 */
class AgentService : AccessibilityService(), Phone, Human {
  // `by lazy` crea el valor la primera vez que se usa.
  private val reader by lazy { ScreenReader(this) }
  private val hands by lazy { Hands(this) }

  private val overlay by lazy { Overlay(this) { stop() } }

  // La última lectura: los números de una acción se refieren a ella.
  private var snapshot: ScreenReader.Snapshot? = null

  @Volatile
  override var stopped = false
    private set

  // `@Volatile` hace que todos los hilos vean el último valor.
  @Volatile
  private var lastChange = 0L

  override fun onServiceConnected() {
    instance = this
  }

  override fun onUnbind(intent: Intent?): Boolean {
    stop()
    end()
    instance = null
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    instance = null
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
    overlay.showStatus(status)
  }

  fun showStatus(text: String) = overlay.showStatus(text)

  /** Termina el trabajo y quita la barra. */
  fun end() = overlay.hide()

  /** Lo llama el botón Parar. El hilo que trabaja lo ve antes de su próximo paso. */
  fun stop() {
    stopped = true
  }

  override fun approve(what: String, reason: String): Boolean =
    overlay.ask("¿Me das permiso?", "$what: $reason.", listOf("Permitir", "No")) { stopped } == 0

  /** null si el teléfono está bloqueado o no hay una app al frente. */
  override fun read(): Screen? {
    val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
    snapshot = if (locked) null else reader.read()
    return snapshot?.screen
  }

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
