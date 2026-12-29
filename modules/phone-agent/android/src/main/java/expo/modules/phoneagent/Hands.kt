package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Hace las acciones en el teléfono. Se llama desde un hilo aparte, nunca desde el principal,
 * porque espera a que terminen los gestos.
 */
class Hands(
  private val service: AccessibilityService,
  private val frontPackage: () -> String?,
  private val stopped: () -> Boolean
) {
  /** Hasta cuándo un toque en la pantalla puede ser nuestro y no tuyo. En tiempo de SystemClock. */
  @Volatile
  var touchingUntil = 0L
    private set

  /** null si salió bien; si no, por qué no se pudo. */
  fun perform(action: Action, snapshot: ScreenReader.Snapshot?): String? = when (action) {
    is Action.Tap -> withNode(snapshot, action.id) { tap(it, snapshot?.screen?.find(action.id)?.bounds) }
    is Action.TapAt -> tapAt(action.x, action.y)
    is Action.Type -> withNode(snapshot, action.id) { type(it, action.text) }
    Action.PressEnter -> pressEnter()
    is Action.Scroll -> scroll(action, snapshot)
    Action.Back -> global(AccessibilityService.GLOBAL_ACTION_BACK)
    Action.Home -> global(AccessibilityService.GLOBAL_ACTION_HOME)
    is Action.OpenApp -> open(action.app)
    is Action.Wait -> {
      Thread.sleep(action.seconds * 1000L)
      null
    }
    // Estas no tocan el teléfono: las atiende AgentLoop.
    is Action.AskUser, Action.Look, is Action.Done -> null
  }

  // `inline` copia la función donde se usa; aquí permite pasar la lambda sin costo.
  private inline fun withNode(
    snapshot: ScreenReader.Snapshot?,
    id: Int,
    use: (AccessibilityNodeInfo) -> String?
  ): String? {
    val node = snapshot?.node(id) ?: return "No existe el elemento $id en esta pantalla."
    if (!node.refresh()) return "Ese elemento ya no está."
    return use(node)
  }

  private fun tap(node: AccessibilityNodeInfo, bounds: Bounds?): String? {
    if (!node.isEnabled) return "Ese elemento está inactivo."
    if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return null
    if (bounds == null) return "No se pudo tocar."
    return tapAt(bounds.centerX, bounds.centerY)
  }

  private fun tapAt(x: Int, y: Int): String? {
    val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
    return gesture(path, durationMs = 60)
  }

  private fun type(node: AccessibilityNodeInfo, text: String): String? {
    if (node.isPassword) return "Es un campo de contraseña."
    if (!node.isEditable) return "Ahí no se puede escribir."
    if (!node.isFocused) node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    val args = Bundle().apply {
      putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
    }
    return if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) null else "El campo no aceptó el texto."
  }

  private fun pressEnter(): String? {
    val field = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return "No hay ningún campo activo."
    val enter = AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
    return if (field.performAction(enter)) null else "Ese campo no acepta Enter."
  }

  private fun scroll(action: Action.Scroll, snapshot: ScreenReader.Snapshot?): String? {
    val id = action.id ?: snapshot?.screen?.elements?.firstOrNull { it.scrollable }?.id
    val node = id?.let { snapshot?.node(it) }
    if (node != null && node.refresh() && node.isScrollable) {
      val direction =
        if (action.forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
      return if (node.performAction(direction)) null else "No hay más para deslizar en esa dirección."
    }
    // Sin una lista conocida, se desliza el dedo por el centro de la pantalla.
    val metrics = service.resources.displayMetrics
    val x = metrics.widthPixels / 2f
    val low = metrics.heightPixels * 0.70f
    val high = metrics.heightPixels * 0.35f
    val path = Path().apply {
      moveTo(x, if (action.forward) low else high)
      lineTo(x, if (action.forward) high else low)
    }
    // Despacio, para que se vea y la lista no salga disparada.
    return gesture(path, durationMs = 450)
  }

  private fun open(app: App): String? {
    val intent = service.packageManager.getLaunchIntentForPackage(app.packageName)
      ?: return "${app.label} no se puede abrir."
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // Si ya estaba abierta en otra pantalla, Android la trae como estaba. A veces ignora el primer pedido.
    repeat(2) {
      service.startActivity(intent)
      if (arrives(app)) return null
      if (stopped()) return "Lo paraste."
    }
    return "${app.label} no terminó de abrir. Puede haber un aviso encima."
  }

  /** Espera a que la app esté al frente y se pueda leer. */
  private fun arrives(app: App): Boolean {
    repeat(20) {
      if (stopped()) return false
      if (frontPackage() == app.packageName) return true
      Thread.sleep(200)
    }
    return false
  }

  private fun global(id: Int): String? = if (service.performGlobalAction(id)) null else "Android no aceptó la acción."

  /** Manda un gesto y espera a que Android diga si terminó. */
  private fun gesture(path: Path, durationMs: Long): String? {
    val finished = CountDownLatch(1)
    var completed = false
    // `object : X() {}` crea una clase anónima, como un objeto literal con métodos.
    val callback = object : AccessibilityService.GestureResultCallback() {
      override fun onCompleted(gestureDescription: GestureDescription?) {
        completed = true
        finished.countDown()
      }

      override fun onCancelled(gestureDescription: GestureDescription?) {
        finished.countDown()
      }
    }
    val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
    val description = GestureDescription.Builder().addStroke(stroke).build()
    touchingUntil = SystemClock.uptimeMillis() + durationMs + 2000
    val sent = service.dispatchGesture(description, callback, Handler(Looper.getMainLooper()))
    if (!sent) return "Android no aceptó el gesto."
    finished.await(2, TimeUnit.SECONDS)
    touchingUntil = SystemClock.uptimeMillis() + 500
    return if (completed) null else "El gesto se interrumpió."
  }
}
