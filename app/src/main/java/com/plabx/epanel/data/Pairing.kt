package com.plabx.epanel.data

import androidx.core.net.toUri

/** The pairing link from Login & keys > Phone app: epanel://pair?u=https://HOST:2087&k=epa_...&f=PIN&n=NAME */
data class Pairing(val url: String, val token: String, val pin: String, val name: String)

object PairingLink {
    fun parse(text: String): Pairing {
        val uri = text.trim().toUri()
        if (uri.scheme != "epanel" || uri.host != "pair") {
            throw IllegalArgumentException("That is not a pairing link. It starts with epanel://pair")
        }
        val url = uri.getQueryParameter("u").orEmpty().trimEnd('/')
        val token = uri.getQueryParameter("k").orEmpty()
        val pin = uri.getQueryParameter("f").orEmpty()
        val name = uri.getQueryParameter("n").orEmpty().ifBlank { url.toUri().host.orEmpty() }
        if (!url.startsWith("https://") || url.toUri().host.isNullOrEmpty()) {
            throw IllegalArgumentException("The pairing link has no https address.")
        }
        if (!token.startsWith("epa_") || token.length < 20) {
            throw IllegalArgumentException("The pairing link has no app key.")
        }
        return Pairing(url, token, pin, name)
    }
}
