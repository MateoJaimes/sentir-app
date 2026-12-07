package com.example.sentir_app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.sentir_app.domain.Session
import com.example.sentir_app.domain.ApiEndpoint
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Solo la sesión se persiste. Los tokens se cifran con una clave no exportable de Android Keystore. */
class SessionStore(context: Context, name: String = "sentir_session") {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    init {
        // An installed APK may still contain the former default URL and its encrypted tokens.
        // Change both atomically so credentials are never sent to the wrong server.
        if (ApiEndpoint.needsMigration(prefs.getString("base", null))) {
            check(prefs.edit().putString("base", DEFAULT_BASE).remove("session").commit())
        }
    }
    var baseUrl: String
        get() = prefs.getString("base", DEFAULT_BASE) ?: DEFAULT_BASE
        set(value) {
            if (value != baseUrl) check(prefs.edit().putString("base", value).remove("session").commit())
        }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("sentir_session_key", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("sentir_session_key", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    fun save(session: Session) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(Json.session(session).toString().toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString("session", Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)).commit())
    }

    fun load(): Session? = runCatching {
        val value = prefs.getString("session", null) ?: return null
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }
        Json.session(org.json.JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)))
    }.getOrElse { clear(); null }

    fun clear() { prefs.edit().remove("session").commit() }

    companion object { const val DEFAULT_BASE = ApiEndpoint.DEFAULT_BASE }
}
