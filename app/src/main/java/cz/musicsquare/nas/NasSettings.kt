package cz.musicsquare.nas

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Připojení k NAS přes sdílenou složku sítě (SMB).
 * [host] = IP adresa nebo název počítače, [share] = sdílená složka, [user] prázdné = host (bez hesla).
 */
data class NasConfig(
    val host: String,
    val share: String,
    val user: String = "",
    val password: String = "",
    val domain: String = "",
    /** Připojení obnovené ze zálohy: heslo v ní není, uživatel ho musí zadat znovu. */
    val needsPassword: Boolean = false,
) {
    val label: String get() = "$host/$share"
}

/**
 * Uložení nastavení NAS. Heslo je zašifrované klíčem v systémovém úložišti klíčů Androidu
 * (Android Keystore), takže v souborech aplikace neleží v čitelné podobě.
 */
class NasSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nas", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<NasConfig?> = _config.asStateFlow()

    private fun load(): NasConfig? {
        val host = prefs.getString("host", null)?.takeIf { it.isNotBlank() } ?: return null
        val share = prefs.getString("share", null)?.takeIf { it.isNotBlank() } ?: return null
        // Klíč k heslu zůstává v původním telefonu: po obnově zálohy Androidu heslo přečíst nejde
        val password = prefs.getString("password", null)?.let { runCatching { decrypt(it) }.getOrNull() ?: UNREADABLE }.orEmpty()
        return NasConfig(
            host = host,
            share = share,
            user = prefs.getString("user", "").orEmpty(),
            password = if (password == UNREADABLE) "" else password,
            domain = prefs.getString("domain", "").orEmpty(),
            needsPassword = password == UNREADABLE || prefs.getBoolean("needsPassword", false),
        )
    }

    fun save(config: NasConfig) {
        prefs.edit()
            .putString("host", config.host)
            .putString("share", config.share)
            .putString("user", config.user)
            .putString("domain", config.domain)
            .putBoolean("needsPassword", config.needsPassword)
            .putString("password", if (config.password.isEmpty()) "" else encrypt(config.password))
            .apply()
        _config.value = config
    }

    fun clear() {
        prefs.edit().clear().apply()
        _config.value = null
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return b64(cipher.iv) + ":" + b64(data)
    }

    private fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        val (iv, data) = stored.split(':', limit = 2).map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        }
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private companion object {
        const val UNREADABLE = "\u0000"
        const val KEY_ALIAS = "squareplayer_nas"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
