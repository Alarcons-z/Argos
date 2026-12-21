package com.argos.client

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Ajustes guardados cifrados en el teléfono (el token nunca va en texto plano). */
object Cfg {
    private lateinit var sp: SharedPreferences

    fun init(c: Context) {
        val key = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        sp = EncryptedSharedPreferences.create(
            c, "argos_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var base: String
        get() = sp.getString("base", "") ?: ""
        set(v) { sp.edit().putString("base", v).apply() }
    var token: String
        get() = sp.getString("token", "") ?: ""
        set(v) { sp.edit().putString("token", v).apply() }
    var theme: String
        get() = sp.getString("theme", "system") ?: "system"
        set(v) { sp.edit().putString("theme", v).apply() }
    var cacheMb: Int
        get() = sp.getInt("cacheMb", 500)
        set(v) { sp.edit().putInt("cacheMb", v).apply() }
}
