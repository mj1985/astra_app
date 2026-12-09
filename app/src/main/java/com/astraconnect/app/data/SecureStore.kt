package com.astraconnect.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Schlüssel/Wert-Speicher; Werte werden mit einem AES-Schlüssel aus dem Android Keystore verschlüsselt.
 *
 * Schlüssel und entschlüsselte Werte werden prozessweit zwischengespeichert: Jeder Zugriff auf den Keystore
 * kostet einige Millisekunden, und ein API-Abruf liest mehrere Werte (Client-ID, Land, Token, Ablaufzeit).
 * Prozessweit (nicht je Instanz), weil App, Hintergrund-Job und Widgets eigene Instanzen haben – sonst sähe
 * eine davon nach dem Erneuern noch das alte Refresh-Token.
 */
class SecureStore(context: Context) {
    private val prefs = context.getSharedPreferences("secure_store", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        cachedKey?.let { return it }
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val key = (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: run {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            gen.init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            gen.generateKey()
        }
        cachedKey = key
        return key
    }

    fun put(name: String, value: String?) {
        if (value == null) {
            remove(name)
            return
        }
        synchronized(LOCK) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val enc = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            // commit() statt apply(): Ein frisch ausgetauschtes Refresh-Token muss sofort auf der
            // Platte stehen – der Prozess des Hintergrund-Workers kann direkt danach beendet werden.
            val saved = prefs.edit().putString(name, b64(cipher.iv) + ":" + b64(enc)).commit()
            // Nicht gespeichert: Zwischenspeicher verwerfen, damit der nächste Zugriff liest, was auf der Platte steht
            if (saved) values[name] = value else values.remove(name)
        }
    }

    fun get(name: String): String? {
        synchronized(LOCK) {
            values[name]?.let { return it }
            val stored = prefs.getString(name, null) ?: return null
            return try {
                val parts = stored.split(":")
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, unb64(parts[0])))
                String(cipher.doFinal(unb64(parts[1])), Charsets.UTF_8).also { values[name] = it }
            } catch (e: Exception) {
                null
            }
        }
    }

    fun remove(vararg names: String) {
        synchronized(LOCK) {
            val e = prefs.edit()
            names.forEach { e.remove(it) }
            e.commit()
            names.forEach { values.remove(it) }
        }
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "astra_connect_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"

        /** Eine Sperre für alle Instanzen – sie teilen sich Datei und Zwischenspeicher. */
        val LOCK = Any()
        val values = HashMap<String, String>()
        @Volatile var cachedKey: SecretKey? = null
    }
}
