package com.koushik4475.we_secure

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Protects the SQLCipher passphrase with a non-exportable Android Keystore AES key. */
internal object DatabaseEncryption {
    private const val KEY_ALIAS = "we_secure_database_key_v1"
    private const val PREFS = "we_secure_database_key"
    private const val WRAPPED_KEY = "wrapped_passphrase"
    private const val ENCRYPTED_SUFFIX = ".enc"

    fun databasePassphrase(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val wrapped = prefs.getString(WRAPPED_KEY, null)
        check(wrapped != null || !context.getDatabasePath(WeSecureDatabase.ENCRYPTED_DB_NAME).exists()) {
            "Database encryption key is missing; refusing to replace it"
        }
        val masterKey = when {
            keyStore.containsAlias(KEY_ALIAS) -> keyStore.getKey(KEY_ALIAS, null) as SecretKey
            wrapped != null -> error("Database encryption key is missing; refusing to replace it")
            else -> generateMasterKey()
        }

        val rawPassphrase = if (wrapped == null) {
            ByteArray(32).also(SecureRandom()::nextBytes).also { raw ->
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, masterKey)
                val encrypted = cipher.iv + cipher.doFinal(raw)
                check(prefs.edit().putString(WRAPPED_KEY, Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()) {
                    "Could not persist the database encryption key"
                }
            }
        } else {
            val encrypted = Base64.decode(wrapped, Base64.NO_WRAP)
            require(encrypted.size > GCM_IV_BYTES) { "Stored database encryption key is malformed" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_BITS, encrypted, 0, GCM_IV_BYTES))
            cipher.doFinal(encrypted, GCM_IV_BYTES, encrypted.size - GCM_IV_BYTES)
        }

        return try {
            Base64.encodeToString(rawPassphrase, Base64.NO_WRAP)
        } finally {
            Arrays.fill(rawPassphrase, 0)
        }
    }

    /** Converts the existing app-private plaintext database once, then removes its plaintext copy. */
    fun migratePlaintextDatabase(context: Context, passphrase: String) {
        val legacy = context.getDatabasePath(WeSecureDatabase.DB_NAME)
        val encrypted = context.getDatabasePath(WeSecureDatabase.ENCRYPTED_DB_NAME)
        val pending = File(encrypted.parentFile, encrypted.name + ENCRYPTED_SUFFIX)

        if (encrypted.exists()) {
            verifyEncryptedDatabase(encrypted, passphrase)
            if (legacy.exists()) removePlaintextDatabase(legacy)
            return
        }
        if (!legacy.exists()) return

        check(!pending.exists() || pending.delete()) { "Could not clear an interrupted database migration" }
        // Android may reject ATTACH for a path that does not exist yet. Create the
        // encrypted target through SQLCipher first, then export into that database.
        SQLiteDatabase.openOrCreateDatabase(pending, passphrase, null, null).close()
        val plaintext = SQLiteDatabase.openDatabase(
            legacy.absolutePath,
            byteArrayOf(),
            null,
            SQLiteDatabase.OPEN_READWRITE,
            null,
            null
        )
        try {
            val version = plaintext.version
            check(version in 1..WeSecureDatabase.DB_VERSION) { "Unsupported local database version" }
            val path = pending.absolutePath.replace("'", "''")
            val escapedPassphrase = passphrase.replace("'", "''")
            plaintext.execSQL("ATTACH DATABASE '$path' AS encrypted KEY '$escapedPassphrase'")
            plaintext.rawQuery("SELECT sqlcipher_export('encrypted')", null).use { cursor ->
                check(cursor.moveToFirst()) { "Database encryption export did not complete" }
            }
            plaintext.execSQL("PRAGMA encrypted.user_version = $version")
            plaintext.execSQL("DETACH DATABASE encrypted")
        } finally {
            plaintext.close()
        }

        verifyEncryptedDatabase(pending, passphrase)
        check(pending.renameTo(encrypted)) { "Could not finalize encrypted database migration" }
        removePlaintextDatabase(legacy)
    }

    private fun verifyEncryptedDatabase(file: File, passphrase: String) {
        val db = SQLiteDatabase.openDatabase(
            file.absolutePath,
            passphrase,
            null,
            SQLiteDatabase.OPEN_READONLY,
            null,
            null
        )
        try {
            check(db.version in 1..WeSecureDatabase.DB_VERSION) { "Encrypted database has an invalid schema version" }
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getString(0) == "ok") { "Encrypted database integrity check failed" }
            }
            db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='scan'", null).use { cursor ->
                check(cursor.moveToFirst()) { "Encrypted database is missing audit data tables" }
            }
        } finally {
            db.close()
        }
    }

    private fun removePlaintextDatabase(file: File) {
        for (candidate in listOf(file, File(file.path + "-journal"), File(file.path + "-wal"), File(file.path + "-shm"))) {
            check(!candidate.exists() || candidate.delete()) { "Could not remove the plaintext database" }
        }
    }

    private fun generateMasterKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
}
