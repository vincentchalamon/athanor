package fr.vincent.monpoele

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import fr.vincent.monpoele.core.Store
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Mémoire de l'application. Le compte et la session sont chiffrés par une clé qui ne quitte pas le téléphone. */
class PhoneStore(context: Context) : Store {
    private val preferences = context.getSharedPreferences("stove", Context.MODE_PRIVATE)

    override fun get(key: String): String? {
        val value = preferences.getString(key, null) ?: return null
        return if (key in SECRET) decrypt(value) else value
    }

    override fun set(key: String, value: String?) = preferences.edit(commit = true) {
        if (value == null) remove(key) else putString(key, if (key in SECRET) encrypt(value) else value)
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(ALGORITHM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(text: String): String? = try {
        val bytes = Base64.decode(text, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
        cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE).decodeToString()
    } catch (_: GeneralSecurityException) {
        null // clé perdue : il faudra se reconnecter
    }

    private fun key(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey("stove", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder("stove", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val ALGORITHM = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        val SECRET = setOf("account", "session")
    }
}
