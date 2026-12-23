package com.plabx.epanel.data

import android.util.Base64
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

class PanelError(message: String) : Exception(message)

/**
 * Reads GET /api/app/sites with the app key. HTTPS only.
 *
 * Certificates: one the phone trusts (Let's Encrypt, Cloudflare) is accepted as usual. Otherwise (a self-signed
 * certificate) it is accepted only if its SHA-256 matches the pin from the pairing QR code. Checks are never turned off.
 */
object PanelClient {

    fun fetchSites(server: Server): SiteList {
        val conn = URL("${server.url}/api/app/sites").openConnection() as? HttpsURLConnection
            ?: throw PanelError("The address must start with https://")
        conn.sslSocketFactory = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(PinTrustManager(server.pin)), null)
        }.socketFactory
        conn.hostnameVerifier = pinnedHostnameVerifier(server.pin)
        conn.connectTimeout = 10_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("Authorization", "Bearer ${server.token}")
        conn.setRequestProperty("Accept", "application/json")
        try {
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code != 200) {
                val msg = try { JSONObject(body).optString("error") } catch (_: JSONException) { "" }
                throw PanelError(when (code) {
                    401 -> msg.ifBlank { "Wrong or revoked app key." } + " Make a new key in ePanel: Login & keys > Phone app."
                    429 -> msg.ifBlank { "Too many tries. Wait a few minutes." }
                    else -> msg.ifBlank { "The panel answered $code." }
                })
            }
            return SiteList.parse(JSONObject(body))
        } catch (e: SSLException) {
            throw PanelError("The panel's certificate is not the one it was paired with. If it was changed, make a new key and pair again.")
        } catch (e: JSONException) {
            throw PanelError("The panel's answer could not be read. Update ePanel on the server.")
        } catch (e: IOException) {
            throw PanelError("Cannot reach ${server.url}: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            conn.disconnect()
        }
    }

    fun sha256(der: ByteArray): String =
        Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(der), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    private fun pinnedHostnameVerifier(pin: String) = HostnameVerifier { host, session ->
        HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session) ||
            (pin.isNotEmpty() && (session.peerCertificates.firstOrNull() as? X509Certificate)?.let { sha256(it.encoded) == pin } == true)
    }

    private class PinTrustManager(private val pin: String) : X509TrustManager {
        private val system: X509TrustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers.filterIsInstance<X509TrustManager>().first()

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            try {
                system.checkServerTrusted(chain, authType)
            } catch (e: CertificateException) {
                if (pin.isEmpty() || chain.isEmpty() || sha256(chain[0].encoded) != pin) throw e
            }
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
            throw CertificateException("Client certificates are not used.")
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
    }
}
