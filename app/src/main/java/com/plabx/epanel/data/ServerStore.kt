package com.plabx.epanel.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The paired ePanel servers, in the app's private storage. Each app key is encrypted with an AES key that lives in the
 * Android Keystore and never leaves it. The app is excluded from backups (see the manifest).
 */
class ServerStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("servers", Context.MODE_PRIVATE)

    fun all(): List<Server> {
        val arr = JSONArray(prefs.getString("list", "[]"))
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val token = runCatching { Crypto.decrypt(o.getString("token")) }.getOrNull() ?: return@mapNotNull null
            Server(o.getString("id"), o.getString("name"), o.getString("url"), token, o.optString("pin"))
        }
    }

    /** Adds the server, or replaces the one with the same address (pairing again with a new key). */
    fun add(p: Pairing, name: String): Server {
        val list = all().filter { it.url != p.url }
        val server = Server(UUID.randomUUID().toString(), name, p.url, p.token, p.pin)
        save(list + server)
        return server
    }

    fun remove(id: String) = save(all().filter { it.id != id })

    private fun save(list: List<Server>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url)
                .put("token", Crypto.encrypt(it.token)).put("pin", it.pin))
        }
        prefs.edit { putString("list", arr.toString()) }
    }
}

private object Crypto {
    private const val ALIAS = "epanel_app_keys"
    private const val GCM_TAG_BITS = 128

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
        }.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = c.iv + c.doFinal(plain.toByteArray())
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun decrypt(enc: String): String {
        val raw = Base64.decode(enc, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, raw, 0, 12))
        }
        return String(c.doFinal(raw, 12, raw.size - 12))
    }
}
