package com.plabx.epanel.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.plabx.epanel.data.PairingLink
import com.plabx.epanel.data.PanelClient
import com.plabx.epanel.data.PanelError
import com.plabx.epanel.data.Server
import com.plabx.epanel.data.ServerStore
import com.plabx.epanel.data.SiteList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The last answer from a server: its websites (kept while a refresh fails) and the error of the last try, if any. */
data class Loaded(val list: SiteList?, val error: String?, val at: Long)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ServerStore(app)

    val servers = mutableStateListOf<Server>().apply { addAll(store.all()) }
    val loaded = mutableStateMapOf<String, Loaded>()
    var refreshing by mutableStateOf(false)
        private set

    /** A pairing link waiting for the user to confirm (from the camera, or pasted). */
    var pendingLink by mutableStateOf<String?>(null)

    fun refreshAll() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            servers.toList().map { s -> async { refreshOne(s) } }.awaitAll()
            refreshing = false
        }
    }

    fun refresh(server: Server) = viewModelScope.launch { refreshOne(server) }

    private suspend fun refreshOne(s: Server) {
        val result = withContext(Dispatchers.IO) {
            try {
                Loaded(PanelClient.fetchSites(s), null, System.currentTimeMillis())
            } catch (e: PanelError) {
                Loaded(loaded[s.id]?.list, e.message, System.currentTimeMillis())
            }
        }
        loaded[s.id] = result
    }

    /** Checks the link and the key against the panel, then saves the server. Calls back with an error or null. */
    fun addServer(link: String, done: (String?) -> Unit) = viewModelScope.launch {
        var added: Server? = null
        val error = withContext(Dispatchers.IO) {
            try {
                val p = PairingLink.parse(link)
                val list = PanelClient.fetchSites(Server("new", p.name, p.url, p.token, p.pin))
                val server = store.add(p, list.server.ifBlank { p.name })
                withContext(Dispatchers.Main) {
                    servers.removeAll { it.url == server.url }
                    servers.add(server)
                    loaded[server.id] = Loaded(list, null, System.currentTimeMillis())
                }
                added = server
                null
            } catch (e: IllegalArgumentException) {
                e.message
            } catch (e: PanelError) {
                e.message
            }
        }
        if (error == null) pendingLink = null
        lastAdded = added
        done(error)
    }

    /** The server just paired, so the app can open its websites. */
    var lastAdded: Server? = null
        private set

    fun removeServer(server: Server) {
        store.remove(server.id)
        servers.removeAll { it.id == server.id }
        loaded.remove(server.id)
    }
}
