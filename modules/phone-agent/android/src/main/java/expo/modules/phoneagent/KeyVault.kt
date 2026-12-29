package expo.modules.phoneagent

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Guarda tu llave de OpenRouter cifrada. La clave que la cifra vive en Android Keystore,
 * de donde no se puede sacar ni copiar a otro teléfono. TypeScript la entrega y no la vuelve a ver.
 */
class KeyVault(context: Context) {
  private val store = Store(context)

  val hasKey: Boolean get() = store.get(NAME) != null

  fun save(key: String) {
    val cipher = Cipher.getInstance(CIPHER)
    cipher.init(Cipher.ENCRYPT_MODE, secretKey())
    val encrypted = cipher.doFinal(key.toByteArray())
    store.set(NAME, encode(cipher.iv) + ":" + encode(encrypted))
  }

  /** null si no hay llave, o si Android ya no puede descifrarla. */
  fun read(): String? {
    val (iv, encrypted) = store.get(NAME)?.split(":")?.map(::decode) ?: return null
    return try {
      val cipher = Cipher.getInstance(CIPHER)
      cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
      String(cipher.doFinal(encrypted))
    } catch (_: GeneralSecurityException) {
      clear()
      null
    }
  }

  fun clear() = store.set(NAME, null)

  private fun secretKey(): SecretKey {
    val keystore = KeyStore.getInstance(PROVIDER).apply { load(null) }
    (keystore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
  }

  private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

  private fun decode(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)

  private companion object {
    const val NAME = "openrouter_key"
    const val ALIAS = "openrouter_key"
    const val PROVIDER = "AndroidKeyStore"
    const val CIPHER = "AES/GCM/NoPadding"
  }
}
