package com.example.socialbot.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.socialbot.domain.Credentials
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.io.File
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

interface CredentialVault {
    fun save(identifier: CharArray, password: CharArray)
    fun load(): Credentials?
    fun clear()
    fun hasCredentials(): Boolean
}

@Singleton
class KeystoreCredentialVault @Inject constructor(
    @ApplicationContext context: Context
) : CredentialVault {
    private val storage = File(context.noBackupFilesDir, "credentials.bin")
    private val alias = "instagram_credentials_aes_v1"
    private val separator = '\u001f'

    override fun save(identifier: CharArray, password: CharArray) {
        require(identifier.isNotEmpty() && password.isNotEmpty())
        val plain = (identifier.concatToString() + separator + password.concatToString()).encodeToByteArray()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val encrypted = cipher.doFinal(plain)
            val iv = cipher.iv
            storage.writeBytes(ByteBuffer.allocate(4 + iv.size + encrypted.size)
                .putInt(iv.size).put(iv).put(encrypted).array())
        } finally { plain.fill(0) }
    }

    override fun load(): Credentials? {
        if (!storage.exists()) return null
        val buffer = ByteBuffer.wrap(storage.readBytes())
        val ivSize = buffer.int
        require(ivSize in 12..16)
        val iv = ByteArray(ivSize).also(buffer::get)
        val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
        val plain = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)); doFinal(encrypted)
        }
        return try {
            val chars = plain.decodeToString().toCharArray()
            val split = chars.indexOf(separator)
            check(split > 0)
            Credentials(chars.copyOfRange(0, split), chars.copyOfRange(split + 1, chars.size)).also { chars.fill('\u0000') }
        } finally { plain.fill(0); iv.fill(0); encrypted.fill(0) }
    }

    override fun clear() { if (storage.exists()) storage.delete() }
    override fun hasCredentials() = storage.exists() && storage.length() > 16

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }
}
