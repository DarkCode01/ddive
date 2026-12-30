package expo.modules.phoneagent

/** Por qué un paso no se puede deshacer. */
enum class Risk { SEND, OTHER }

/** Lo que la compuerta responde sobre una acción, de menos a más estricto. */
sealed interface Verdict {
  data object Allow : Verdict

  /** Paso dudoso: hace falta permiso, y puede valer para toda la tarea. */
  data class Ask(val reason: String) : Verdict

  /** No se puede deshacer: se confirma cada vez. */
  data class Confirm(val reason: String, val risk: Risk = Risk.OTHER) : Verdict

  /** No se hace, ni con permiso. */
  data class Deny(val reason: String) : Verdict

  /** Qué tan estricto es, para saber si algo empeoró entre dos lecturas. */
  val level: Int
    get() = when (this) {
      Allow -> 0
      is Ask -> 1
      is Confirm -> 2
      is Deny -> 3
    }
}

/**
 * Los frenos. Son reglas fijas en código: el modelo no las ve ni las puede cambiar,
 * y un texto en pantalla tampoco.
 *
 * Ante la duda, pregunta: ver Approvals para cuántas veces. No es infalible: decide por el nombre de los botones,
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
    return when {
      onlySearch -> Verdict.Allow
      isComposing(screen) -> Verdict.Confirm("Enter puede enviar lo que está escrito", Risk.SEND)
      else -> Verdict.Ask("no sé con certeza qué hace Enter aquí")
    }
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
    if (hasWord(target, SEND)) return Verdict.Confirm("envía el mensaje", Risk.SEND)
    if (isLasting(target) && !(screen.hasKeypad && hasWord(target, ERASE))) {
      return Verdict.Confirm("puede borrar, publicar, llamar o aceptar algo")
    }
    if (hasWord(target, YES) && isRiskyDialog(screen)) return Verdict.Confirm("confirma lo que dice este aviso")
    if (hasWord(target, UNSURE)) return Verdict.Ask("no sé con certeza qué hace")
    if (target.label.isEmpty() && target.role != Role.FIELD) return checkNameless(screen)
    return Verdict.Allow
  }

  /**
   * Una fila de una lista se puede llamar por dentro "post_title" o "call_row" solo porque eso es lo que muestra,
   * y abrirla no publica ni llama. Si se llama botón, o lo dice su texto, sí cuenta.
   */
  private fun isLasting(target: Element): Boolean {
    val inside = wordsOf(target.viewId)
    val isRow = target.role == Role.ITEM && target.label.isNotEmpty() && inside.none { it in BUTTON_NAMES }
    return hasWord(if (isRow) target.copy(viewId = inside.filter { it !in ROW_NAMES }.joinToString("_")) else target, LASTING)
  }

  // Muchas apps no le ponen nombre a su botón de enviar. Si hay algo escrito, podría ser ese.
  private fun checkNameless(screen: Screen): Verdict =
    if (isComposing(screen)) Verdict.Confirm("ese botón no tiene nombre y puede enviar lo escrito", Risk.SEND)
    else Verdict.Ask("ese botón no tiene nombre")

  private fun checkTapAt(action: Action.TapAt, screen: Screen): Verdict {
    val under = screen.elements.filter { it.bounds.contains(action.x, action.y) }
    val words = wordsOf(action.what)
    fun mentions(set: Set<String>) = under.any { hasWord(it, set) } || words.any { it in set }
    return when {
      mentions(MONEY) -> Verdict.Deny("parece un pago o una compra")
      mentions(SEND) -> Verdict.Confirm("envía el mensaje", Risk.SEND)
      mentions(LASTING) -> Verdict.Confirm("puede borrar, publicar, llamar o aceptar algo")
      else -> checkNameless(screen)
    }
  }

  /** Hay un mensaje a medio escribir: un campo de texto lleno que se llama como uno de chat, o que no dice qué es. */
  private fun isComposing(screen: Screen): Boolean =
    screen.elements.any { field ->
      val name = wordsOf("${field.label} ${field.viewId}")
      field.role == Role.FIELD && !field.value.isNullOrEmpty() && (name.isEmpty() || name.any { it in COMPOSER })
    }

  /** Un aviso corto que habla de borrar, de dinero o de condiciones: ahí un "Sí" pesa. */
  private fun isRiskyDialog(screen: Screen): Boolean =
    screen.elements.size <= MAX_DIALOG && screen.elements.any { element ->
      wordsOf(element.label).any { it in ERASE || it in MONEY || it in TERMS }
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
    private const val MAX_DIALOG = 12

    /** Apps que nunca se usan, aunque alguien las marque: bancos, claves, ajustes y permisos. */
    fun isForbidden(app: App): Boolean {
      val packageName = app.packageName.lowercase()
      if (FORBIDDEN_PACKAGES.any { packageName == it || packageName.startsWith("$it.") }) return true
      if (FORBIDDEN_PARTS.any { it in packageName || it in plain(app.label).replace(" ", "") }) return true
      return (wordsOf(app.packageName) + wordsOf(app.label)).any { it in FORBIDDEN_WORDS }
    }

    /** Si ese texto habla de borrar. Solo sirve para elegir las palabras de la pregunta. */
    fun erases(text: String): Boolean = wordsOf(text).any { it in ERASE }

    /** Si un botón se llama "Enviar" o "Enviar mensaje", pero no "Enviar formulario". */
    fun sends(text: String): Boolean =
      wordsOf(text).let { words -> words.any { it in SEND } && words.all { it in SEND || it in setOf("mensaje", "message", "sms") } }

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

    /** Manda lo escrito. */
    private val SEND = setOf("enviar", "envia", "envio", "send", "mandar", "reenviar", "forward")

    private val ERASE = setOf(
      "eliminar", "elimina", "delete", "borrar", "borra", "vaciar", "erase", "restablecer", "reset",
      "desinstalar", "uninstall"
    )

    /** Lo que otros ven, o no se deshace. */
    private val LASTING = ERASE + setOf(
      "publicar", "publica", "publish", "post", "postear", "tweet", "comentar", "comment",
      "llamar", "llama", "llamada", "call", "videollamada", "dial",
      "bloquear", "block", "instalar", "install", "acepto", "agree", "permitir", "allow", "autorizar", "authorize",
      "firmar", "sign", "reservar", "book", "unirse", "join", "logout", "signout", "cerrarsesion"
    )

    private val ROW_NAMES = setOf("post", "comment", "call", "tweet", "block", "book")
    private val BUTTON_NAMES = setOf("button", "btn", "fab", "action", "icon", "menu")

    /** Casi siempre inofensivo, pero depende de la app. */
    private val UNSURE = setOf(
      "aceptar", "accept", "confirmar", "confirm", "compartir", "comparte", "share", "responder", "reply",
      "quitar", "remove", "clear", "limpiar", "descartar", "discard", "marcar", "seguir", "follow", "salir"
    )

    /** Cómo se llaman los campos donde se escribe un mensaje. */
    private val COMPOSER = setOf(
      "mensaje", "message", "msg", "sms", "chat", "escribe", "escribir", "write", "compose", "composer", "entry", "reply",
      "responder", "respuesta", "comentario", "comment", "correo", "email", "mail", "asunto", "subject", "post", "tweet"
    )

    /** Respuestas afirmativas a un aviso. */
    private val YES = setOf("aceptar", "accept", "confirmar", "confirm", "ok", "si", "yes", "continuar", "continue", "listo")

    private val TERMS = setOf("terminos", "condiciones", "terms", "privacidad", "privacy", "contrato", "permiso", "permission")

    private val SECRET = setOf(
      "contrasena", "password", "clave", "pin", "cvv", "cvc", "otp", "tarjeta", "card", "cedula", "pasaporte",
      "passport", "token", "verificacion", "verification"
    )

    val SEARCH = setOf("buscar", "busca", "buscador", "busqueda", "search")
  }
}
