package expo.modules.phoneagent

// Las decisiones sobre la voz, sin nada de Android, para poder probarlas.

/** El idioma en que hablas con Ddive. No depende del idioma del teléfono. */
enum class Language(val code: String) { SPANISH("es"), ENGLISH("en") }

fun languageOf(code: String?): Language = Language.entries.firstOrNull { it.code == code } ?: Language.SPANISH

private val SPANISH_COUNTRIES = setOf(
  "AR", "BO", "CL", "CO", "CR", "DO", "EC", "ES", "GT", "HN", "MX", "NI", "PA", "PE", "PR", "PY", "SV", "US", "UY", "VE"
)

/** Las variantes que se prueban, en orden: la de tu país, las más comunes y el idioma a secas. */
fun speechTags(language: Language, country: String): List<String> = when (language) {
  Language.SPANISH ->
    listOfNotNull("es-$country".takeIf { country in SPANISH_COUNTRIES }, "es-US", "es-ES", "es-MX", "es")
  Language.ENGLISH -> listOf("en-US", "en-GB", "en")
}.distinct()

/** Android dice con estos códigos que esa variante no está; con otra puede funcionar. */
fun isLanguageProblem(code: Int): Boolean = code == 12 || code == 13

/** Un mensaje para cada código de SpeechRecognizer. El número queda a la vista para poder rastrearlo. */
fun explainSpeechError(code: Int, language: Language): String {
  val name = if (language == Language.SPANISH) "español" else "inglés"
  return when (code) {
    1, 2 -> "No hay conexión para reconocer la voz ($code). Revisa el internet."
    3 -> "No pude usar el micrófono. Puede que otra app lo tenga ocupado ($code)."
    4, 11 -> "El servicio de voz del teléfono falló. Prueba otra vez ($code)."
    5 -> "El dictado se cortó. Prueba otra vez ($code)."
    6 -> "No oí nada. Toca Dictar y habla enseguida."
    7 -> "No te entendí. Prueba otra vez."
    8 -> "El dictado sigue ocupado. Espera un segundo y prueba otra vez ($code)."
    9 -> "Falta el permiso del micrófono, para Ddive o para la app de voz del teléfono ($code)."
    10 -> "Demasiados intentos seguidos. Espera un momento ($code)."
    12, 13 ->
      "Tu teléfono no tiene el $name para dictar ($code). Bájalo en los ajustes de voz de la app de Google, o cambia el idioma en Ajustes."
    else -> "El dictado falló ($code)."
  }
}
