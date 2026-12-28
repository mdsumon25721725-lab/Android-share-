package com.example.util

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

object CryptoHelper {
    private val secureRandom = SecureRandom()
    private const val SESSION_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun generateSaltHex(byteLength: Int = 16): String {
        val bytes = ByteArray(byteLength)
        secureRandom.nextBytes(bytes)
        return bytes.toHex()
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.toHex()
    }

    fun hashSecret(saltHex: String, secret: String): String {
        return sha256Hex("${saltHex.lowercase(Locale.ROOT)}:${secret.trim()}")
    }

    fun verifySecret(saltHex: String, candidate: String, expectedHashHex: String): Boolean {
        val actualBytes = hashSecret(saltHex, candidate).toByteArray(Charsets.UTF_8)
        val expectedBytes = expectedHashHex.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(actualBytes, expectedBytes)
    }

    fun generateSessionCode(): String {
        val chars = CharArray(8) {
            SESSION_ALPHABET[secureRandom.nextInt(SESSION_ALPHABET.length)]
        }
        return "SC" + String(chars, 0, 6)
    }

    fun generateSixDigitCode(): String {
        val value = 100000 + secureRandom.nextInt(900000)
        return value.toString()
    }

    fun normalizePhone(raw: String): String {
        return raw.filter { it.isDigit() }
    }

    fun normalizeEmail(raw: String): String {
        return raw.trim().lowercase(Locale.ROOT)
    }

    fun phoneLookupHash(rawPhone: String): String {
        val digits = normalizePhone(rawPhone)
        return sha256Hex("phone:$digits")
    }

    fun emailLookupHash(rawEmail: String): String {
        val email = normalizeEmail(rawEmail)
        return sha256Hex("email:$email")
    }

    fun conversationIdFor(uidA: String, uidB: String, fallbackPhone: String = ""): String {
        return if (uidB.isNotBlank() && uidB != uidA) {
            val pair = listOf(uidA, uidB).sorted().joinToString("_")
            "c_" + sha256Hex(pair).take(24)
        } else {
            val seed = "$uidA:${normalizePhone(fallbackPhone)}"
            "p_" + sha256Hex(seed).take(24)
        }
    }

    private fun ByteArray.toHex(): String {
        val hexChars = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }
}
