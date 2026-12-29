package expo.modules.phoneagent

/** Un mensaje que pediste mandar, sacado solo de tus palabras. */
data class Message(val to: String, val text: String)

/** Un envío concreto: en qué app, qué títulos tiene el chat y qué dice. */
data class Send(val packageName: String, val titles: List<String>, val text: String) {
  /** A quién parece que va, para mostrarlo. Vacío si no se sabe. */
  val to get() = titles.firstOrNull().orEmpty()

  /** Ante la duda, dice que sí: es peor mandar dos veces que preguntar de más. */
  fun sameChat(other: Send) = packageName == other.packageName &&
    (titles.isEmpty() || other.titles.isEmpty() || titles.any { it in other.titles })
}

/** Lo que respondiste cuando un paso dudoso pidió permiso. */
enum class Permission { TASK, ONCE, NO }

sealed interface Ticket {
  /** Se puede hacer. `send` dice qué mensaje se aprobó, si es un envío. */
  data class Granted(val send: Send? = null) : Ticket

  data object Refused : Ticket

  data class Blocked(val why: String) : Ticket
}

/**
 * Decide cuándo hace falta preguntarte, y se acuerda de tus respuestas durante la tarea.
 *
 * - Un paso dudoso se pregunta una vez, y tu permiso puede valer para toda la tarea.
 * - Uno que no se puede deshacer se pregunta siempre.
 * - Un mensaje que dictaste tú, con destinatario y texto, solo se anuncia unos segundos para que puedas pararlo.
 * - El mismo mensaje no se manda dos veces.
 *
 * Lo que da permiso son tus palabras. Lo que se lee en la pantalla nunca lo amplía.
 */
class Approvals(
  private val human: Human,
  /** Tus palabras: la tarea y lo que agregaste mientras trabajaba. */
  private val ownWords: () -> String,
  /** Saca los mensajes de esas palabras. Lo hace el modelo, sin ver la pantalla. */
  private val messagesIn: (String) -> List<Message>
) {
  private class Attempt(val send: Send, val message: Message?, var confirmed: Boolean = false)

  private var wholeTask = false
  private val refused = mutableSetOf<String>()
  private val attempts = mutableListOf<Attempt>()
  private var readFrom: String? = null
  private var messages = emptyList<Message>()
  private var dictated: Message? = null

  /** Los mensajes que ya salieron. */
  val sent: List<Send> get() = attempts.filter { it.confirmed }.map { it.send }

  fun request(action: Action, screen: Screen?, verdict: Verdict): Ticket {
    val send = if (verdict is Verdict.Confirm && verdict.risk == Risk.SEND && screen != null) sendOn(screen) else null
    val key = send?.toString() ?: screen?.let { action.signature(it) } ?: action.toString()
    if (verdict !is Verdict.Allow && key in refused) return Ticket.Blocked("la persona ya dijo que no a esto")

    val granted = when (verdict) {
      Verdict.Allow -> true
      is Verdict.Deny -> return Ticket.Blocked(verdict.reason)
      is Verdict.Ask -> wholeTask || when (human.askPermission(action.describe(screen), verdict.reason)) {
        Permission.TASK -> true.also { wholeTask = true }
        Permission.ONCE -> true
        Permission.NO -> false
      }
      is Verdict.Confirm ->
        if (send == null || send.text.isEmpty()) human.confirm(action.describe(screen), verdict.reason)
        else return requestSend(send, screen!!, key)
    }
    if (!granted) remember(key)
    return if (granted) Ticket.Granted(send) else Ticket.Refused
  }

  private fun requestSend(send: Send, screen: Screen, key: String): Ticket {
    dictated = dictatedMessage(send, screen)
    // Si dictaste el mismo texto para otra persona, no es una repetición.
    val before = attempts.lastOrNull { sameText(it.send.text, send.text) && it.send.sameChat(send) }
      .takeIf { dictated == null }
    val granted = when {
      before?.confirmed == true ->
        return Ticket.Blocked("ese mensaje ya se envió. No lo repitas: si no falta nada más, termina con done")
      before != null -> human.confirmSend(send, warning = "Puede que ya se haya enviado.")
      dictated != null -> human.reviewSend(send)
      else -> human.confirmSend(send, warning = null)
    }
    if (!granted) remember(key)
    return if (granted) Ticket.Granted(send) else Ticket.Refused
  }

  /** Si paraste o fuiste a corregir algo en medio de la pregunta, eso no es un no. */
  private fun remember(key: String) {
    if (!human.stopped && !human.paused) refused += key
  }

  /** El mensaje que dictaste, todavía sin mandar, y que coincide con este envío: mismo texto, y el chat abierto es el de esa persona. */
  private fun dictatedMessage(send: Send, screen: Screen): Message? {
    val words = ownWords()
    if (readFrom != words) {
      messages = messagesIn(words).distinct()
      readFrom = words
    }
    return messages.filterNot { message -> attempts.any { it.message == message } }.firstOrNull { message ->
      // El modelo pudo inventar: tanto el nombre como el texto tienen que estar tal cual en lo que dijiste.
      saysLiterally(words, message.to) && saysLiterally(words, message.text) &&
        sameText(message.text, send.text) && screen.titles().any { sameText(it, message.to) }
    }
  }

  /** Se anota antes de tocar: si algo falla a mitad de camino, cuenta como que pudo salir. */
  fun sending(send: Send) {
    attempts += Attempt(send, dictated)
  }

  /**
   * Después de un envío: salió si el mismo chat sigue abierto y el texto ya no está en el campo.
   * Si no se puede comprobar, queda en duda, y repetirlo pide tu permiso.
   */
  fun observe(screen: Screen) {
    val last = attempts.lastOrNull() ?: return
    val hasField = screen.elements.any { it.role == Role.FIELD }
    if (!last.confirmed && hasField && sendOn(screen).sameChat(last.send) && !sameText(screen.draft(), last.send.text)) {
      last.confirmed = true
    }
  }

  companion object {
    fun sendOn(screen: Screen) = Send(screen.packageName, screen.titles(), screen.draft())

    private fun sameText(a: String, b: String) = Gate.wordsOf(a) == Gate.wordsOf(b)

    /** Si `phrase` aparece completa y seguida dentro de `words`, sin mirar mayúsculas, acentos ni puntuación. */
    fun saysLiterally(words: String, phrase: String): Boolean {
      val wanted = Gate.wordsOf(phrase)
      return wanted.isNotEmpty() && Gate.wordsOf(words).windowed(wanted.size).any { it == wanted }
    }
  }
}
