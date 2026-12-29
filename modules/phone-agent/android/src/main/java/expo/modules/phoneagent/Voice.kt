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

  /** Llama a `onText` o a `onError`, una sola vez. */
  fun listen(onText: (String) -> Unit, onError: (String) -> Unit) {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) return onError("Este teléfono no tiene reconocimiento de voz.")
    // Android exige usarlo desde el hilo principal.
    main.post {
      val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
      recognizer.setRecognitionListener(object : RecognitionListener {
        override fun onResults(results: Bundle?) {
          recognizer.destroy()
          val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
          if (text.isEmpty()) onError("No te oí bien.") else onText(text)
        }

        override fun onError(error: Int) {
          recognizer.destroy()
          onError(explain(error))
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
      })
      recognizer.startListening(
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
          .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
          .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
      )
    }
  }

  private fun explain(error: Int): String = when (error) {
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No te oí bien."
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta el permiso del micrófono."
    SpeechRecognizer.ERROR_NETWORK -> "El reconocimiento de voz necesita internet."
    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
      "El idioma de tu teléfono no está disponible para dictar."
    else -> "El reconocimiento de voz falló ($error)."
  }
}

/** Dice frases en voz alta. */
class Speaker(context: Context) {
  private var ready = false
  private var waiting: String? = null

  // El motor tarda en arrancar: lo que se pida antes espera aquí.
  private val engine: TextToSpeech = TextToSpeech(context) { status -> onReady(status == TextToSpeech.SUCCESS) }

  @Synchronized
  fun say(text: String) {
    if (ready) engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "resultado") else waiting = text
  }

  @Synchronized
  private fun onReady(works: Boolean) {
    ready = works
    if (works) waiting?.let { say(it) }
    waiting = null
  }

  fun close() = engine.shutdown()
}
