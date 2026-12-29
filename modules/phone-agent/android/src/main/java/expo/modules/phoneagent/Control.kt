package expo.modules.phoneagent

import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Cuándo el agente te cede el paso. Ninguna espera necesita que le digas que siga:
 *
 * - Si tocas la pantalla, espera un momento, vuelve a mirar y sigue.
 * - Si tocas la barra para corregir algo, espera hasta que cierres la tarjeta.
 *
 * `clock` da milisegundos que solo avanzan.
 */
class Control(private val clock: () -> Long) {
  // `@Volatile` hace que todos los hilos vean el último valor.
  @Volatile
  var stopped = false
    private set

  @Volatile
  private var correcting = false

  @Volatile
  private var yieldUntil = 0L

  // Android avisa de los gestos del agente igual que de tus toques, así que hay que descontarlos.
  @Volatile
  private var ownGesture = false

  @Volatile
  private var ownUntil = 0L

  /** true mientras te cede el paso. */
  val paused: Boolean get() = correcting || clock() < yieldUntil

  private val corrections = ConcurrentLinkedQueue<String>()

  fun begin() {
    stopped = false
    correcting = false
    yieldUntil = 0
    corrections.clear()
  }

  fun stop() {
    stopped = true
    correcting = false
    yieldUntil = 0
  }

  /** Alguien tocó la pantalla. true si fuiste tú y ahora espera. Solo se sabe cuándo empieza un toque, no cuándo termina. */
  fun touched(): Boolean {
    if (stopped || correcting || ownGesture || clock() < ownUntil) return false
    yieldUntil = clock() + YIELD_MS
    return true
  }

  /** Hace un gesto del agente. Lo que Android avise mientras tanto, o justo después, no cuenta como tuyo. */
  fun <T> asOwn(gesture: () -> T): T {
    ownGesture = true
    try {
      return gesture()
    } finally {
      ownUntil = clock() + LATE_MS
      ownGesture = false
    }
  }

  /** Se abrió la tarjeta para corregir. false si no hacía falta abrirla. */
  fun openCorrection(): Boolean {
    if (stopped || correcting) return false
    correcting = true
    return true
  }

  fun correct(change: String) {
    corrections += change
  }

  /** Se cerró la tarjeta, hayas dicho algo o no. */
  fun closeCorrection() {
    correcting = false
  }

  fun takeCorrections(): List<String> = generateSequence { corrections.poll() }.toList()

  companion object {
    /** Lo que espera desde tu último toque. */
    const val YIELD_MS = 2000L
    private const val LATE_MS = 500L
  }
}
