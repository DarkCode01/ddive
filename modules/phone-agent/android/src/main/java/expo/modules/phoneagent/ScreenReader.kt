package expo.modules.phoneagent

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/** Convierte el árbol de accesibilidad de Android en una lista corta y numerada. */
class ScreenReader(private val service: AccessibilityService) {

  /** Una lectura: la pantalla que se le muestra al modelo y el nodo real detrás de cada número. */
  class Snapshot(
    val screen: Screen,
    private val nodes: Map<Int, AccessibilityNodeInfo>,
    val windowId: Int,
    val window: Bounds
  ) {
    fun node(id: Int): AccessibilityNodeInfo? = nodes[id]
  }

  fun read(): Snapshot? {
    // `?: return null` sale de la función si no hay nada, como `if (!root) return null`.
    val front = frontWindow() ?: return null
    val root = front.root ?: return null
    val walk = Walk()
    walk.visit(root, depth = 0, insideClickable = false)
    val packageName = root.packageName?.toString().orEmpty()
    val screen = Screen(packageName, appName(packageName), walk.elements, walk.cut)
    val window = Rect().also { front.getBoundsInScreen(it) }.toBounds()
    return Snapshot(screen, walk.nodes, front.id, window)
  }

  /** La ventana de la app que está al frente. Deja fuera el teclado, la barra de estado y nuestro propio botón. */
  private fun frontWindow(): AccessibilityWindowInfo? {
    val apps = service.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
    return apps.firstOrNull { it.isActive } ?: apps.firstOrNull { it.isFocused } ?: apps.maxByOrNull { it.layer }
  }

  /** El paquete de la app que está al frente, cuando ya se puede leer. */
  fun frontPackage(): String? = frontWindow()?.root?.packageName?.toString()

  /** Dónde empieza el teclado, o null si está cerrado. */
  fun keyboardTop(): Int? {
    val window = service.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } ?: return null
    val bounds = Rect().also { window.getBoundsInScreen(it) }
    // Algunos teclados flotan o dicen medidas raras: si no parece uno normal, no cuenta.
    return bounds.top.takeIf { bounds.height() > 0 && it > bounds.bottom / 4 }
  }

  private fun appName(packageName: String): String = try {
    val packages = service.packageManager
    packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString()
  } catch (_: Exception) {
    packageName
  }

  /** Recorre el árbol una vez y va llenando la lista. */
  private class Walk {
    val elements = mutableListOf<Element>()
    val nodes = mutableMapOf<Int, AccessibilityNodeInfo>()
    var cut = false
    private var visited = 0

    fun visit(node: AccessibilityNodeInfo, depth: Int, insideClickable: Boolean) {
      if (cut || depth > MAX_DEPTH || !node.isVisibleToUser) return
      if (++visited > MAX_VISITED) {
        cut = true
        return
      }

      val bounds = Rect().also { node.getBoundsInScreen(it) }.toBounds()
      val role = roleOf(node)
      val ownText = clean(node.contentDescription) ?: clean(node.text)
      // El texto dentro de un botón ya sale en el nombre del botón: no se repite.
      val worthShowing = role != Role.TEXT || (ownText != null && !insideClickable)
      if (worthShowing && !bounds.isEmpty) add(node, role, bounds, ownText)

      val clickable = insideClickable || node.isClickable
      for (i in 0 until node.childCount) {
        node.getChild(i)?.let { visit(it, depth + 1, clickable) }
      }
    }

    private fun add(node: AccessibilityNodeInfo, role: Role, bounds: Bounds, ownText: String?) {
      if (elements.size >= MAX_ELEMENTS) {
        cut = true
        return
      }
      val viewId = node.viewIdResourceName?.substringAfterLast('/').orEmpty()
      val id = elements.size + 1
      elements += Element(
        id = id,
        role = role,
        label = labelOf(node, role, ownText),
        bounds = bounds,
        viewId = viewId,
        value = if (role == Role.FIELD && !node.isPassword && !node.isShowingHintText) clean(node.text) else null,
        checked = if (node.isCheckable) node.isChecked else null,
        selected = node.isSelected,
        enabled = node.isEnabled,
        password = node.isPassword,
        scrollable = node.isScrollable
      )
      nodes[id] = node
    }

    // `when` sin argumento es una cadena de if / else if que devuelve un valor.
    private fun roleOf(node: AccessibilityNodeInfo): Role = when {
      node.isEditable -> Role.FIELD
      node.isCheckable -> Role.SWITCH
      node.isClickable && node.className?.endsWith("Button") == true -> Role.BUTTON
      node.isClickable -> Role.ITEM
      node.isScrollable -> Role.LIST
      else -> Role.TEXT
    }

    private fun labelOf(node: AccessibilityNodeInfo, role: Role, ownText: String?): String = when (role) {
      // Nunca se usa lo escrito como nombre del campo: podría ser privado.
      Role.FIELD -> clean(node.hintText) ?: clean(node.contentDescription) ?: ""
      Role.LIST -> clean(node.contentDescription) ?: ""
      else -> ownText ?: insideText(node)
    }

    /** Junta los textos de adentro, para botones hechos con varias piezas. */
    private fun insideText(node: AccessibilityNodeInfo): String {
      val parts = mutableListOf<String>()
      fun collect(current: AccessibilityNodeInfo, depth: Int) {
        if (depth > 6 || parts.size >= 6) return
        for (i in 0 until current.childCount) {
          val child = current.getChild(i) ?: continue
          if (!child.isVisibleToUser || child.isPassword) continue
          (clean(child.contentDescription) ?: clean(child.text))?.let { parts += it }
          collect(child, depth + 1)
        }
      }
      collect(node, 0)
      return parts.distinct().joinToString(" · ").take(MAX_LABEL)
    }

    private fun clean(text: CharSequence?): String? =
      text?.toString()?.replace(Regex("\\s+"), " ")?.trim()?.take(MAX_LABEL)?.ifEmpty { null }
  }

  // `companion object` guarda lo que en TypeScript sería `static`.
  private companion object {
    const val MAX_ELEMENTS = 150
    const val MAX_VISITED = 3000
    const val MAX_DEPTH = 60
    const val MAX_LABEL = 120
  }
}

// Una función de extensión: agrega `.toBounds()` a Rect sin tocar su clase.
private fun Rect.toBounds() = Bounds(left, top, right, bottom)
