package mx.atoledo.musica.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Guarda la sesion. La contrasena se cifra con una llave del Android Keystore. */
class CredentialStore(context: Context) {
    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
    private val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun session(): Session? {
        val server = prefs.getString("server", null) ?: return null
        return Session(
            server = server,
            username = prefs.getString("user", "") ?: "",
            jwt = prefs.getString("jwt", "") ?: "",
            salt = prefs.getString("salt", "") ?: "",
            token = prefs.getString("stoken", "") ?: "",
        )
    }

    fun save(s: Session, password: String) {
        prefs.edit()
            .putString("server", s.server)
            .putString("user", s.username)
            .putString("jwt", s.jwt)
            .putString("salt", s.salt)
            .putString("stoken", s.token)
            .putString("pwd", CryptoBox.encrypt(password))
            .apply()
    }

    fun updateJwt(jwt: String) = prefs.edit().putString("jwt", jwt).apply()

    fun password(): String? = prefs.getString("pwd", null)?.let { CryptoBox.decrypt(it) }

    fun lastServer(): String? = settings.getString("lastServer", null)
    fun lastUser(): String? = settings.getString("lastUser", null)

    fun clear() {
        session()?.let {
            settings.edit().putString("lastServer", it.server).putString("lastUser", it.username).apply()
        }
        prefs.edit().clear().apply()
    }

    var mixFolders: Set<String>
        get() = settings.getStringSet("mixFolders", null) ?: setOf("MIX")
        set(v) = settings.edit().putStringSet("mixFolders", v).apply()
}

private object CryptoBox {
    private const val ALIAS = "mimusica_cred"
    private const val TRANSFORM = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    fun decrypt(data: String): String? = runCatching {
        val b = Base64.decode(data, Base64.NO_WRAP)
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
        String(c.doFinal(b, 12, b.size - 12))
    }.getOrNull()
}
