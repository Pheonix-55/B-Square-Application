package com.example.data

import android.net.Uri
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

/**
 * Standard RFC 6238 / RFC 4226 TOTP (HMAC-SHA1, 6 digits, 30-second window) helper
 * compatible with Google Authenticator, Microsoft Authenticator, and Authy.
 */
object TotpHelper {
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val TIME_STEP_SECONDS = 30L
    private const val CODE_DIGITS = 6
    private const val SECRET_BYTES = 20 // 160-bit cryptographically strong key

    fun generateSecret(): String {
        val bytes = ByteArray(SECRET_BYTES)
        SecureRandom().nextBytes(bytes)
        return encodeBase32(bytes)
    }

    fun formatSecretForDisplay(secretBase32: String): String =
        secretBase32
            .uppercase(Locale.US)
            .filter { it in BASE32_ALPHABET }
            .chunked(4)
            .joinToString(" ")

    fun buildOtpAuthUri(
        accountLabel: String,
        secretBase32: String,
        issuer: String = "B Square Associates"
    ): String {
        val safeAccount = accountLabel.trim().ifEmpty { "B Square User" }
        val encodedLabel = Uri.encode("$issuer:$safeAccount")
        val encodedIssuer = Uri.encode(issuer)
        val cleanSecret = secretBase32.uppercase(Locale.US).filter { it in BASE32_ALPHABET }
        return "otpauth://totp/$encodedLabel?secret=$cleanSecret&issuer=$encodedIssuer&algorithm=SHA1&digits=$CODE_DIGITS&period=$TIME_STEP_SECONDS"
    }

    fun secondsRemainingInWindow(nowMillis: Long = System.currentTimeMillis()): Int {
        val elapsed = (nowMillis / 1000L) % TIME_STEP_SECONDS
        return (TIME_STEP_SECONDS - elapsed).toInt()
    }

    fun generateCode(secretBase32: String, nowMillis: Long = System.currentTimeMillis()): String {
        val step = (nowMillis / 1000L) / TIME_STEP_SECONDS
        return generateCodeForStep(secretBase32, step)
    }

    fun verifyCode(
        secretBase32: String,
        userInputCode: String,
        nowMillis: Long = System.currentTimeMillis(),
        allowedDriftSteps: Int = 1
    ): Boolean {
        val cleanInput = userInputCode.trim()
        if (cleanInput.length != CODE_DIGITS || !cleanInput.all { it.isDigit() }) {
            return false
        }
        val currentStep = (nowMillis / 1000L) / TIME_STEP_SECONDS
        val inputBytes = cleanInput.toByteArray(Charsets.UTF_8)
        for (offset in -allowedDriftSteps..allowedDriftSteps) {
            val expected = generateCodeForStep(secretBase32, currentStep + offset)
            if (expected.length == CODE_DIGITS &&
                MessageDigest.isEqual(expected.toByteArray(Charsets.UTF_8), inputBytes)
            ) {
                return true
            }
        }
        return false
    }

    private fun generateCodeForStep(secretBase32: String, step: Long): String {
        val keyBytes = decodeBase32(secretBase32)
        if (keyBytes.isEmpty()) return ""
        val counterBytes = ByteBuffer.allocate(8).putLong(step).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
        val hash = mac.doFinal(counterBytes)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary =
            ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
        val modulus = 10.0.pow(CODE_DIGITS).toInt()
        val otp = binary % modulus
        return otp.toString().padStart(CODE_DIGITS, '0')
    }

    private fun encodeBase32(data: ByteArray): String {
        val out = StringBuilder((data.size * 8 + 4) / 5)
        var buffer = 0
        var bitsLeft = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                bitsLeft -= 5
                val index = (buffer shr bitsLeft) and 0x1F
                out.append(BASE32_ALPHABET[index])
            }
        }
        if (bitsLeft > 0) {
            val index = (buffer shl (5 - bitsLeft)) and 0x1F
            out.append(BASE32_ALPHABET[index])
        }
        return out.toString()
    }

    private fun decodeBase32(input: String): ByteArray {
        val clean = input.uppercase(Locale.US).replace("=", "").filter { it in BASE32_ALPHABET }
        if (clean.isEmpty()) return ByteArray(0)
        val out = ByteArray((clean.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        var outIndex = 0
        for (ch in clean) {
            val value = BASE32_ALPHABET.indexOf(ch)
            if (value < 0) continue
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                if (outIndex < out.size) {
                    out[outIndex++] = (buffer shr bitsLeft).toByte()
                }
            }
        }
        return if (outIndex == out.size) out else out.copyOf(outIndex)
    }
}
