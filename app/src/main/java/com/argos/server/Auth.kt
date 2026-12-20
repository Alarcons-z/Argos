package com.argos.server

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

/** Guarda solo el hash SHA-256 del token; el token en claro se muestra una vez al vincular. */
class Auth(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("argos_auth", Context.MODE_PRIVATE)

    fun hasToken() = prefs.getString("hash", null) != null

    fun newToken(): String {
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val token = Base64.encodeToString(raw, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        prefs.edit().putString("hash", hash(token)).apply()
        return token
    }

    fun check(header: String?): Boolean {
        val stored = prefs.getString("hash", null) ?: return false
        if (header == null || !header.startsWith("Bearer ")) return false
        val given = hash(header.removePrefix("Bearer ").trim())
        return MessageDigest.isEqual(given.toByteArray(), stored.toByteArray())
    }

    private fun hash(s: String) =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
