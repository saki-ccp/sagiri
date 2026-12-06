package me.atri.data.datastore

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object ApiKeyCipher {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "saki.model-api-key"
    private const val VERSION = "v1:"
    private const val NONCE_SIZE = 12
    private const val TAG_BITS = 128

    fun encrypt(value: String, origin: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        check(cipher.iv.size == NONCE_SIZE)
        cipher.updateAAD(origin.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return VERSION + Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    fun decrypt(value: String, origin: String): String {
        require(value.startsWith(VERSION))
        val bytes = Base64.decode(value.removePrefix(VERSION), Base64.NO_WRAP)
        require(bytes.size > NONCE_SIZE + TAG_BITS / 8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val parameters = GCMParameterSpec(TAG_BITS, bytes, 0, NONCE_SIZE)
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), parameters)
        cipher.updateAAD(origin.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(bytes, NONCE_SIZE, bytes.size - NONCE_SIZE).toString(Charsets.UTF_8)
    }

    @Synchronized
    private fun key(create: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance(STORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "API Key encryption key is unavailable" }
        val parameters = KeyGenParameterSpec.Builder(
            ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
            init(parameters)
        }.generateKey()
    }
}
