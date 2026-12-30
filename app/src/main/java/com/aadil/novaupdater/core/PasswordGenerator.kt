package com.aadil.novaupdater.core

import java.security.SecureRandom

/** Offline only. No seed, generated value, or password history is persisted. */
internal object PasswordGenerator {
    val lengths = listOf(16, 20, 24, 32)
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val DIGITS = "23456789"
    private const val SPECIAL = "!#%&*+-=?@_^"
    private const val LETTERS_AND_NUMBERS = LOWER + UPPER + DIGITS
    private val random by lazy { SecureRandom() }

    fun generate(length: Int, symbols: Boolean): String =
        sample(length, symbols) { bound -> random.nextInt(bound) }

    // A complete redraw avoids fixed class positions or predictable repairs.
    // The index source is injectable only for deterministic offline tests.
    internal fun sample(length: Int, symbols: Boolean, nextIndex: (Int) -> Int): String {
        require(length in lengths)
        val pool = if (symbols) LETTERS_AND_NUMBERS + SPECIAL else LETTERS_AND_NUMBERS
        val chars = CharArray(length)
        try {
            repeat(128) {
                for (index in chars.indices) {
                    val selected = nextIndex(pool.length)
                    check(selected in pool.indices)
                    chars[index] = pool[selected]
                }
                if (chars.any { it in LOWER } && chars.any { it in UPPER } &&
                    chars.any { it in DIGITS } && (!symbols || chars.any { it in SPECIAL })) {
                    return chars.concatToString()
                }
            }
            error("Could not generate a password")
        } finally {
            chars.fill('\u0000')
        }
    }
}
