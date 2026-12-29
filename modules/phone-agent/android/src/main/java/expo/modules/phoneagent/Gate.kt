package expo.modules.phoneagent

/** Lo que la compuerta responde sobre una acción. */
sealed interface Verdict {
  data object Allow : Verdict

  /** Hace falta tu permiso. `reason` completa la frase "Quiero ... porque ...". */
  data class Ask(val reason: String) : Verdict

  /** No se hace, ni con permiso. */
  data class Deny(val reason: String) : Verdict
}

/**
 * Los frenos. Son reglas fijas en código: el modelo no las ve ni las puede cambiar,
 * y un texto en pantalla tampoco.
 *
 * Ante la duda, pregunta. No es infalible: decide por el nombre de los botones,
 * y una app puede llamar a los suyos como quiera.
 */
class Gate(private val ownPackage: String, private val allowed: Set<String>) {

  /** Si el contenido de esta app se puede leer y mandar al modelo. */
  fun canSee(screen: Screen): Boolean =
    screen.packageName in allowed && !isForbidden(App(screen.packageName, screen.appName))

  fun check(action: Action, screen: Screen?): Verdict {
    // Estas no dependen de lo que haya en pantalla.
    when (action) {
      Action.Back, Action.Home, is Action.Wait -> return Verdict.Allow
      is Action.OpenApp ->
        return if (action.app.packageName in allowed && !isForbidden(action.app)) Verdict.Allow
        else Verdict.Deny("${action.app.label} no está entre las apps permitidas")
      else -> {}
    }

    if (screen == null) return Verdict.Deny("no se pudo leer la pantalla")
    if (screen.packageName == ownPackage) return Verdict.Deny("no puedo usar mi propia app")
    if (!canSee(screen)) return Verdict.Deny("${screen.appName} no está entre las apps permitidas")
    if (action is Action.Scroll) return Verdict.Allow
    if (screen.hasPassword) return Verdict.Deny("es una pantalla de contraseña, y eso te toca a ti")

    return when (action) {
      is Action.PressEnter -> checkEnter(screen)
      is Action.Type -> checkType(action, screen)
      is Action.Tap -> checkTap(action, screen)
      is Action.TapAt -> checkTapAt(action, screen)
      else -> Verdict.Allow
    }
  }

  // Enter puede mandar un mensaje. Solo es inofensivo si lo único que hay es un buscador.
  private fun checkEnter(screen: Screen): Verdict {
    val fields = screen.elements.filter { it.role == Role.FIELD }
    val onlySearch = fields.isNotEmpty() && fields.all { hasWord(it, SEARCH) }
    return if (onlySearch) Verdict.Allow else Verdict.Ask("Enter puede enviar lo que está escrito")
  }

  private fun checkType(action: Action.Type, screen: Screen): Verdict {
    val field = screen.find(action.id) ?: return Verdict.Deny("ese elemento no existe")
    if (field.password || hasWord(field, SECRET)) return Verdict.Deny("ese campo pide un dato secreto")
    if (looksLikeCard(action.text)) return Verdict.Deny("el texto parece un número de tarjeta")
    return Verdict.Allow
  }

  private fun checkTap(action: Action.Tap, screen: Screen): Verdict {
    val target = screen.find(action.id) ?: return Verdict.Deny("ese elemento no existe")
    if (hasWord(target, MONEY)) return Verdict.Deny("parece un pago o una compra")
    if (hasWord(target, DELICATE)) return Verdict.Ask("puede enviar, borrar, publicar o aceptar algo")
    if (target.label.isEmpty() && target.role != Role.FIELD) return Verdict.Ask("ese botón no tiene nombre")
    return Verdict.Allow
  }

  // En una captura no hay nombres que revisar, así que siempre pregunta.
  private fun checkTapAt(action: Action.TapAt, screen: Screen): Verdict {
    val money = screen.elements.any { it.bounds.contains(action.x, action.y) && hasWord(it, MONEY) }
    if (money || wordsOf(action.what).any { it in MONEY }) return Verdict.Deny("parece un pago o una compra")
    return Verdict.Ask("es un botón que no puedo identificar")
  }

  /**
   * Busca palabras completas en el nombre visible y en el nombre interno.
   * Un texto largo, como el mensaje de alguien en una lista, no cuenta como nombre de botón.
   */
  private fun hasWord(element: Element, words: Set<String>): Boolean {
    val label = wordsOf(element.label)
    val shortLabel = if (label.size <= MAX_BUTTON_WORDS || element.role == Role.BUTTON) label else emptyList()
    return (shortLabel + wordsOf(element.viewId)).any { it in words }
  }

  companion object {
    private const val MAX_BUTTON_WORDS = 6

    /** Apps que nunca se usan, aunque alguien las marque: bancos, claves, ajustes y permisos. */
    fun isForbidden(app: App): Boolean {
      val packageName = app.packageName.lowercase()
      if (FORBIDDEN_PACKAGES.any { packageName == it || packageName.startsWith("$it.") }) return true
      if (FORBIDDEN_PARTS.any { it in packageName || it in plain(app.label).replace(" ", "") }) return true
      return (wordsOf(app.packageName) + wordsOf(app.label)).any { it in FORBIDDEN_WORDS }
    }

    /** Separa "btnSend_now" o "Enviar ahora" en palabras en minúsculas y sin acentos. */
    fun wordsOf(text: String): List<String> =
      plain(text.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2"))
        .split(Regex("[^a-z0-9]+"))
        .filter { it.isNotEmpty() }

    /** Entre 13 y 19 dígitos que pasan la suma de control de las tarjetas (Luhn). */
    fun looksLikeCard(text: String): Boolean =
      Regex("(?:\\d[ -]?){13,19}").findAll(text).any { match ->
        val digits = match.value.filter { it.isDigit() }.map { it - '0' }
        val sum = digits.reversed().withIndex().sumOf { (index, digit) ->
          if (index % 2 == 0) digit else (digit * 2).let { if (it > 9) it - 9 else it }
        }
        sum % 10 == 0
      }

    private val FORBIDDEN_PACKAGES = setOf(
      "com.android.settings",
      "com.android.permissioncontroller",
      "com.google.android.permissioncontroller",
      "com.android.packageinstaller",
      "com.google.android.packageinstaller",
      "com.samsung.android.spay",
      "com.google.android.apps.walletnfcrel",
      "com.google.android.apps.authenticator2"
    )

    private val FORBIDDEN_PARTS = setOf(
      "banco", "banreservas", "bhdleon", "scotiabank", "paypal", "mercadopago", "binance", "coinbase",
      "bitwarden", "lastpass", "1password", "onepassword", "keepass", "dashlane", "authenticator", "password"
    )

    private val FORBIDDEN_WORDS = setOf(
      "bank", "banking", "banca", "bhd", "popular", "wallet", "billetera", "cartera", "pay", "crypto", "venmo", "zelle",
      "settings", "ajustes", "configuracion"
    )

    private val MONEY = setOf(
      "pagar", "pago", "pagos", "pay", "payment", "comprar", "compra", "buy", "purchase", "checkout", "transferir",
      "transferencia", "transfer", "donar", "donate", "suscribir", "suscribirse", "suscribirme", "subscribe",
      "pedido", "order", "carrito", "cart", "apostar", "bet"
    )

    private val DELICATE = setOf(
      // Enviar y publicar
      "enviar", "envia", "envio", "send", "mandar", "publicar", "publica", "publish", "post", "postear", "tweet",
      "compartir", "comparte", "share", "responder", "reply", "comentar", "comment", "reenviar", "forward",
      // Borrar
      "eliminar", "elimina", "delete", "borrar", "borra", "quitar", "remove", "vaciar", "erase", "clear", "limpiar",
      "descartar", "discard", "restablecer", "reset", "bloquear", "block",
      // Llamar
      "llamar", "llama", "llamada", "call", "videollamada", "dial", "marcar",
      // Instalar, aceptar y dar acceso
      "instalar", "install", "desinstalar", "uninstall", "aceptar", "acepto", "accept", "agree", "confirmar",
      "confirm", "permitir", "allow", "autorizar", "authorize", "firmar", "sign", "reservar", "book", "unirse", "join",
      "seguir", "follow", "salir", "logout", "signout", "cerrarsesion"
    )

    private val SECRET = setOf(
      "contrasena", "password", "clave", "pin", "cvv", "cvc", "otp", "tarjeta", "card", "cedula", "pasaporte",
      "passport", "token", "verificacion", "verification"
    )

    private val SEARCH = setOf("buscar", "busca", "buscador", "busqueda", "search")
  }
}
