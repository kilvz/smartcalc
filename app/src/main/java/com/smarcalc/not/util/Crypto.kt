package com.smarcalc.not.util

import java.security.MessageDigest

object Crypto {
    fun sha256(input: String): String {
        val d = MessageDigest.getInstance("SHA-256")
        return d.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun pinHash(phone: String, pin: String): String =
        sha256("$phone|$pin|smartcalc-v1")

    fun passHash(phone: String, pass: String): String =
        sha256("$phone|$pass|smartcalc-pass-v1")
}
