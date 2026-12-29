package expo.modules.phoneagent

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Escucha una frase y la devuelve como texto, con el reconocedor que tenga el teléfono. */
class Listener(private val context: Context) {
  private val main = Handler(Looper.getMainLooper())
  private var active: SpeechRecognizer? = null

  /**
   * Llama a `onText` o a `onError`, una sola vez, o a ninguno si se cancela.
   * `onPartial` recibe lo que va entendiendo mientras hablas.
   */
  fun listen(
    language: Language,
    onPartial: (String) -> Unit = {},
    onText: (String) -> Unit,
    onError: (String) -> Unit
  ) {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) return onError("Este teléfono no tiene reconocimiento de voz.")
    // Android exige usarlo desde el hilo principal.
    main.post { attempt(speechTags(language, Locale.getDefault().country), language, onPartial, onText, onError) }
  }

  /** Prueba la primera variante del idioma. Si el teléfono no la tiene, sigue con la próxima. */
  private fun attempt(
    tags: List<String>,
    language: Language,
    onPartial: (String) -> Unit,
    onText: (String) -> Unit,
    onError: (String) -> Unit
  ) {
    stop()
    val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
    active = recognizer
    recognizer.setRecognitionListener(object : RecognitionListener {
      // Uno que ya se soltó puede avisar tarde: no se le hace caso.
      private val current get() = active === recognizer

      override fun onPartialResults(partialResults: Bundle?) {
        val text = textOf(partialResults)
        if (current && text.isNotEmpty()) onPartial(text)
      }

      override fun onResults(results: Bundle?) {
        if (!current) return
        stop()
        val text = textOf(results)
        if (text.isEmpty()) onError(explainSpeechError(SpeechRecognizer.ERROR_NO_MATCH, language)) else onText(text)
      }

      override fun onError(error: Int) {
        if (!current) return
        stop()
        val rest = tags.drop(1)
        if (isLanguageProblem(error) && rest.isNotEmpty()) attempt(rest, language, onPartial, onText, onError)
        else onError(explainSpeechError(error, language))
      }

      override fun onReadyForSpeech(params: Bundle?) {}
      override fun onBeginningOfSpeech() {}
      override fun onRmsChanged(rmsdB: Float) {}
      override fun onBufferReceived(buffer: ByteArray?) {}
      override fun onEndOfSpeech() {}
      override fun onEvent(eventType: Int, params: Bundle?) {}
    })
    recognizer.startListening(
      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tags.first())
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    )
  }

  /** Deja de escuchar y suelta el micrófono. */
  fun cancel() {
    main.post { stop() }
  }

  private fun stop() {
    active?.destroy()
    active = null
  }

  private fun textOf(results: Bundle?): String =
    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
}

/** Dice frases en voz alta. */
class Speaker(context: Context) {
  private var ready = false
  private var waiting: Pair<String, Language>? = null

  // El motor tarda en arrancar: lo que se pida antes espera aquí.
  private val engine: TextToSpeech = TextToSpeech(context) { status -> onReady(status == TextToSpeech.SUCCESS) }

  @Synchronized
  fun say(text: String, language: Language) {
    if (!ready) {
      waiting = text to language
      return
    }
    // La primera voz que el teléfono tenga para ese idioma. Si no hay ninguna, usa la que tenía puesta.
    speechTags(language, Locale.getDefault().country).firstOrNull {
      engine.setLanguage(Locale.forLanguageTag(it)) >= TextToSpeech.LANG_AVAILABLE
    }
    engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "resultado")
  }

  @Synchronized
  private fun onReady(works: Boolean) {
    ready = works
    val pending = waiting
    waiting = null
    if (works && pending != null) say(pending.first, pending.second)
  }

  fun close() = engine.shutdown()
}
