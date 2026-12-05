package com.archnote.core.common

import java.security.SecureRandom
import java.util.UUID

/**
 * RFC 9562 UUIDv7 generator (time-ordered, merge-safe primary keys per ADR-04).
 */
object UuidV7 {
    private val random = SecureRandom()

    fun next(timestampMillis: Long = System.currentTimeMillis()): String {
        val randomBytes = ByteArray(10)
        random.nextBytes(randomBytes)

        var msb = (timestampMillis and 0xFFFFFFFFFFFFL) shl 16
        // Version 7 in high nibble of byte 6
        msb = msb or 0x7000L
        msb = msb or (((randomBytes[0].toInt() and 0x0F) shl 8) or (randomBytes[1].toInt() and 0xFF)).toLong()

        var lsb = 0L
        // Variant 10xx in high two bits of byte 8
        lsb = lsb or (((randomBytes[2].toInt() and 0x3F) or 0x80).toLong() shl 56)
        for (i in 3..9) {
            lsb = lsb or ((randomBytes[i].toInt() and 0xFF).toLong() shl (56 - (i - 2) * 8))
        }
        return UUID(msb, lsb).toString()
    }
}
