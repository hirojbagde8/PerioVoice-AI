package com.periovoice.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.periovoice.core.Exam
import com.periovoice.core.Json
import com.periovoice.core.Patient
import com.periovoice.core.Stats
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import net.zetetic.database.sqlcipher.SQLiteDatabase

/** The random database key, wrapped by a key that never leaves the phone's Android Keystore. */
private object Keys {
    private const val ALIAS = "periovoice.db"

    private fun wrapper(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return g.generateKey()
    }

    fun database(c: Context, exists: Boolean): String {
        val prefs = c.getSharedPreferences("key", Context.MODE_PRIVATE)
        val kept = prefs.getString("db", null)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        if (kept != null) {
            val raw = Base64.decode(kept, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, wrapper(), GCMParameterSpec(128, raw, 0, 12))
            return hex(cipher.doFinal(raw, 12, raw.size - 12))
        }
        // Never make a new key over an existing database: that would lock the charts away for good.
        check(!exists) { "The key for this database is missing." }
        val key = ByteArray(32); SecureRandom().nextBytes(key)
        cipher.init(Cipher.ENCRYPT_MODE, wrapper())
        check(prefs.edit().putString("db", Base64.encodeToString(cipher.iv + cipher.doFinal(key), Base64.NO_WRAP)).commit()) { "The phone could not save the database key." }
        return hex(key)
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}

class Visit(val id: String, val date: String, val type: String, val probed: Int, val bop: Int, val pd4: Int)

/** Patients and examinations in an AES-256 encrypted SQLite database (SQLCipher). */
class Store(c: Context) {
    private val db: SQLiteDatabase

    init {
        System.loadLibrary("sqlcipher")
        val file = File(c.noBackupFilesDir, "charts.db")
        // x'…' is SQLCipher's raw key form: the key is already random, so no password stretching is needed.
        val key = "x'" + Keys.database(c, file.exists()) + "'"
        db = SQLiteDatabase.openOrCreateDatabase(file, key, null, null, null)
        db.execSQL("CREATE TABLE IF NOT EXISTS patients(id TEXT PRIMARY KEY, name TEXT, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS exams(id TEXT PRIMARY KEY, patient TEXT NOT NULL, date TEXT, type TEXT, probed INTEGER, bop INTEGER, pd4 INTEGER, json TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS exams_patient ON exams(patient, date)")
    }

    private fun strings(sql: String, vararg a: String): List<String> {
        val c = db.rawQuery(sql, a)
        try { val out = ArrayList<String>(); while (c.moveToNext()) out.add(c.getString(0)); return out } finally { c.close() }
    }

    fun patients() = strings("SELECT json FROM patients ORDER BY name COLLATE NOCASE").map { Patient.fromMap(Json.parse(it) as Map<*, *>) }
    fun patient(id: String) = strings("SELECT json FROM patients WHERE id=?", id).firstOrNull()?.let { Patient.fromMap(Json.parse(it) as Map<*, *>) }

    fun save(p: Patient) { db.execSQL("INSERT OR REPLACE INTO patients(id,name,json) VALUES(?,?,?)", arrayOf<Any>(p.id, p.name, Json.write(p.toMap()))) }

    fun save(e: Exam) {
        val s = Stats(e)
        db.execSQL("INSERT OR REPLACE INTO exams(id,patient,date,type,probed,bop,pd4,json) VALUES(?,?,?,?,?,?,?,?)",
            arrayOf<Any>(e.id, e.patientId, e.date, e.type, s.probed, s.bop, s.pd4, e.toJson()))
    }

    fun visits(patient: String): List<Visit> {
        val c = db.rawQuery("SELECT id,date,type,probed,bop,pd4 FROM exams WHERE patient=? ORDER BY date DESC, rowid DESC", arrayOf(patient))
        try { val out = ArrayList<Visit>(); while (c.moveToNext()) out.add(Visit(c.getString(0), c.getString(1), c.getString(2), c.getInt(3), c.getInt(4), c.getInt(5))); return out } finally { c.close() }
    }

    fun exam(id: String) = strings("SELECT json FROM exams WHERE id=?", id).firstOrNull()?.let { Exam.fromJson(it) }
    fun before(e: Exam) = strings("SELECT json FROM exams WHERE patient=? AND date<? ORDER BY date DESC LIMIT 1", e.patientId, e.date).firstOrNull()?.let { Exam.fromJson(it) }

    fun deleteExam(id: String) { db.execSQL("DELETE FROM exams WHERE id=?", arrayOf<Any>(id)) }

    fun deletePatient(id: String) = inOne { db.execSQL("DELETE FROM exams WHERE patient=?", arrayOf<Any>(id)); db.execSQL("DELETE FROM patients WHERE id=?", arrayOf<Any>(id)) }

    private fun inOne(f: () -> Unit) { db.beginTransaction(); try { f(); db.setTransactionSuccessful() } finally { db.endTransaction() } }

    /** The same layout the web app uses, so either can restore the other's backup. */
    fun export(): String = Json.write(linkedMapOf("app" to "HirojPerioChart AI", "patients" to strings("SELECT json FROM patients").map { Json.parse(it) },
        "exams" to strings("SELECT json FROM exams").map { Json.parse(it) }))

    /** Returns how many patients and examinations were restored. Nothing changes if any part fails. */
    fun restore(json: String): Pair<Int, Int> {
        val m = Json.parse(json) as Map<*, *>
        val ps = (m["patients"] as? List<*>).orEmpty().map { Patient.fromMap(it as Map<*, *>) }.filter { it.id != "" }
        val es = (m["exams"] as? List<*>).orEmpty().map { Exam.fromMap(it as Map<*, *>) }.filter { e -> e.id != "" && ps.any { it.id == e.patientId } }
        inOne { ps.forEach { save(it) }; es.forEach { save(it) } }
        return ps.size to es.size
    }
}
