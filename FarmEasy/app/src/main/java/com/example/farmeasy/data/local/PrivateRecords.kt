package com.example.farmeasy.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Bind every ciphertext to its account, purpose and row. No plaintext fallback. */
internal class PrivateRecords(private val scope: String) {
    private val secret by lazy {
        synchronized(PrivateRecords::class.java) {
            val alias = "farmeasy-local-v1-$scope"
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            store.getKey(alias, null) as? SecretKey ?:
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                    init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
                    generateKey()
                }
        }
    }

    fun seal(field: String, value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret)
        cipher.updateAAD("$scope/$field".toByteArray())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
    }

    fun open(field: String, value: String): String {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        require(bytes.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD("$scope/$field".toByteArray())
        return cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }

    fun save(db: SQLiteDatabase, kind: String, id: String, json: String) {
        db.replaceOrThrow("private_records", null, ContentValues().apply {
            put("kind",kind)
            put("id",id)
            put("payload",seal("$kind/$id",json))
        })
    }

    fun load(db: SQLiteDatabase, kind: String): List<String> =
        db.query("private_records",arrayOf("id","payload"),"kind=?",arrayOf(kind),null,null,"rowid").use {
            buildList {
                while (it.moveToNext()) add(open("$kind/${it.getString(0)}",it.getString(1)))
            }
        }
}
