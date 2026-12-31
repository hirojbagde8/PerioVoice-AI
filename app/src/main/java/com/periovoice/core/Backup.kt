package com.periovoice.core

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Password-protected backup, readable by both the Android and the web app: PBKDF2-SHA256 and AES-256-GCM. */
object Backup {
    const val ROUNDS = 310_000

    fun seal(plain: String, password: String, rounds: Int = ROUNDS): String {
        val rnd = SecureRandom(); val salt = ByteArray(16); val iv = ByteArray(12); rnd.nextBytes(salt); rnd.nextBytes(iv)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt, rounds), GCMParameterSpec(128, iv))
        val b = Base64.getEncoder()
        return Json.write(linkedMapOf("app" to "HirojPerioChart AI", "sealed" to 1, "rounds" to rounds, "salt" to b.encodeToString(salt),
            "iv" to b.encodeToString(iv), "data" to b.encodeToString(c.doFinal(plain.toByteArray(Charsets.UTF_8)))))
    }

    /** Throws [IllegalArgumentException] with a message for the user if the file or password is wrong. */
    fun open(text: String, password: String): String {
        val m = try { Json.parse(text) as Map<*, *> } catch (e: Exception) { throw IllegalArgumentException("This is not a HirojPerioChart backup.") }
        if (m["sealed"] != 1L) throw IllegalArgumentException("This is not a HirojPerioChart backup.")
        try {
            val d = Base64.getDecoder()
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(password, d.decode(m["salt"] as String), (m["rounds"] as Long).toInt().coerceIn(1000, 5_000_000)),
                GCMParameterSpec(128, d.decode(m["iv"] as String)))
            return String(c.doFinal(d.decode(m["data"] as String)), Charsets.UTF_8)
        } catch (e: Exception) { throw IllegalArgumentException("Wrong password, or the backup file is damaged.") }
    }

    private fun key(password: String, salt: ByteArray, rounds: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, rounds, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }
}
