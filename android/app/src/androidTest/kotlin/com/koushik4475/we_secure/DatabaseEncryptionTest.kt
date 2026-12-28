package com.koushik4475.we_secure

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.zetetic.database.sqlcipher.SQLiteDatabase as CipherDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream

@RunWith(AndroidJUnit4::class)
class DatabaseEncryptionTest {
    @Test
    fun migratesPlaintextAuditDatabaseToEncryptedStorageWithoutDroppingRows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        System.loadLibrary("sqlcipher")
        context.deleteDatabase(WeSecureDatabase.DB_NAME)
        context.deleteDatabase(WeSecureDatabase.ENCRYPTED_DB_NAME)
        File(context.getDatabasePath(WeSecureDatabase.ENCRYPTED_DB_NAME).path + ".enc").delete()

        val legacy = context.getDatabasePath(WeSecureDatabase.DB_NAME)
        val plaintext = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(legacy, null)
        plaintext.execSQL("CREATE TABLE scan (id TEXT PRIMARY KEY, status TEXT NOT NULL)")
        plaintext.execSQL("INSERT INTO scan (id, status) VALUES ('existing-scan', 'completed')")
        plaintext.version = WeSecureDatabase.DB_VERSION
        plaintext.close()

        val passphrase = DatabaseEncryption.databasePassphrase(context)
        DatabaseEncryption.migratePlaintextDatabase(context, passphrase)

        assertFalse("plaintext source must be removed after a verified export", legacy.exists())
        val encrypted = context.getDatabasePath(WeSecureDatabase.ENCRYPTED_DB_NAME)
        assertTrue(encrypted.isFile)
        val header = ByteArray(16)
        FileInputStream(encrypted).use { assertEquals(header.size, it.read(header)) }
        assertFalse(String(header).startsWith("SQLite format 3"))

        val db = CipherDatabase.openDatabase(
            encrypted.absolutePath,
            passphrase,
            null,
            CipherDatabase.OPEN_READONLY,
            null,
            null
        )
        try {
            assertEquals(WeSecureDatabase.DB_VERSION, db.version)
            db.rawQuery("SELECT status FROM scan WHERE id = ?", arrayOf("existing-scan")).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("completed", cursor.getString(0))
            }
        } finally {
            db.close()
        }

        DatabaseEncryption.migratePlaintextDatabase(context, passphrase)
        val reopened = CipherDatabase.openDatabase(
            encrypted.absolutePath,
            passphrase,
            null,
            CipherDatabase.OPEN_READONLY,
            null,
            null
        )
        try {
            reopened.rawQuery("SELECT COUNT(*) FROM scan", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
        } finally {
            reopened.close()
            context.deleteDatabase(WeSecureDatabase.ENCRYPTED_DB_NAME)
        }
    }
}
