package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * El servicio que Android conecta cuando activas la app en Ajustes > Accesibilidad.
 * Vive aunque la pantalla de la app esté cerrada, y por eso aquí va todo lo que usa el teléfono.
 */
class AgentService : AccessibilityService() {
  // `by lazy` crea el valor la primera vez que se usa.
  private val reader by lazy { ScreenReader(this) }

  override fun onServiceConnected() {
    instance = this
  }

  override fun onUnbind(intent: Intent?): Boolean {
    instance = null
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    instance = null
    super.onDestroy()
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

  override fun onInterrupt() {}

  /** null si el teléfono está bloqueado o no hay una app al frente. */
  fun readScreen(): ScreenReader.Snapshot? {
    if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return null
    return reader.read()
  }

  companion object {
    /** El servicio conectado, o null si no está activado. Android decide cuándo crearlo. */
    @Volatile
    var instance: AgentService? = null
      private set
  }
}
