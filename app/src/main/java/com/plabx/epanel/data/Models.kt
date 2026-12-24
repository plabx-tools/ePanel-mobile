package com.plabx.epanel.data

import org.json.JSONArray
import org.json.JSONObject

/** A paired ePanel. [pin] is the base64url SHA-256 of the panel's certificate, used only when the phone does not trust it. */
data class Server(
    val id: String,
    val name: String,
    val url: String,
    val token: String,
    val pin: String,
)

/** A subdomain: its name and SSL status. It is online when its website is. */
data class Sub(val host: String, val ssl: String)

/** A website group as ePanel's Websites page has it, in the panel's order. "active" is built in. */
data class SiteGroup(val id: String, val name: String)

/** A website as the Websites page lists it. [group] is the id of its group; [active] is false while it is suspended. */
/** content: true when public_html holds a real site, false when only the starting index.html, null from older panels. */
data class Site(val domain: String, val group: String, val active: Boolean, val ssl: String, val subs: List<Sub>, val content: Boolean? = null)

data class SiteList(val api: Int, val time: Long, val server: String, val version: String, val sites: List<Site>, val groups: List<SiteGroup>) {
    /** The group a website shows under: its own, or the first group if the panel no longer has it. */
    fun groupOf(s: Site): String = if (groups.any { it.id == s.group }) s.group else groups.first().id

    /** Websites in one group; [ALL] and [AZ] give every website (already A to Z). */
    fun inGroup(id: String): List<Site> = if (id == ALL || id == AZ) sites else sites.filter { groupOf(it) == id }

    /** Each group with its websites, in the panel's order. Empty groups are left out. */
    fun sections(): List<Pair<SiteGroup, List<Site>>> = groups.map { it to inGroup(it.id) }.filter { it.second.isNotEmpty() }

    /** Sites with something deployed (content == true) first, then the rest; each part keeps its A to Z order. */
    fun deployedFirst(l: List<Site>): List<Site> = l.sortedBy { if (it.content == true) 0 else 1 }

    fun groupName(id: String): String = groups.firstOrNull { it.id == id }?.name ?: id


    companion object {
        fun parse(o: JSONObject): SiteList {
            val arr = o.optJSONArray("sites") ?: JSONArray()
            val sites = (0 until arr.length()).map { i ->
                val s = arr.getJSONObject(i)
                val subs = s.optJSONArray("subs") ?: JSONArray()
                Site(
                    domain = s.getString("domain"),
                    group = s.optString("group", "active").ifBlank { "active" },
                    active = s.optBoolean("active", true),
                    ssl = s.optString("ssl", "waiting"),
                    subs = (0 until subs.length()).map { j ->
                        val u = subs.getJSONObject(j)
                        Sub(u.getString("host"), u.optString("ssl", "waiting"))
                    }.sortedBy { it.host },
                    content = if (s.has("content")) s.optBoolean("content") else null,
                )
            }.sortedBy { it.domain }
            // Older panels send no group list: they only have Active and Parked.
            val ga = o.optJSONArray("groups")
            val groups = (0 until (ga?.length() ?: 0)).mapNotNull { i ->
                val g = ga!!.optJSONObject(i) ?: return@mapNotNull null
                val id = g.optString("id"); if (id.isBlank()) null else SiteGroup(id, g.optString("name").ifBlank { id })
            }.distinctBy { it.id }.ifEmpty { listOf(SiteGroup("active", "Active"), SiteGroup("parked", "Parked")) }
            return SiteList(o.optInt("api", 1), o.optLong("time"), o.optString("server"), o.optString("version"), sites, groups)
        }

        /** The "All groups" tab: every website under its group heading. The default, as on the panel. Not a group id. */
        const val ALL = "*all"

        /** The "All" tab: every website A to Z, no group headings. Not a group id (those are word characters). */
        const val AZ = "*az"
    }
}

enum class Health { OK, WARN, BAD, IDLE }

/** SSL status as the panel's Websites list shows it: word and colour. */
fun sslLabel(status: String): Pair<String, Health> = when (status) {
    "valid" -> "valid" to Health.OK
    "expiring" -> "expires soon" to Health.WARN
    "expired" -> "expired" to Health.BAD
    "failed" -> "failed" to Health.BAD
    "problem" -> "problem" to Health.BAD
    else -> "waiting" to Health.WARN
}

/** Websites and subdomains whose certificate needs a look (anything but valid). */
fun List<Site>.sslNeedingAttention(): Int = sumOf { s -> (if (s.ssl == "valid") 0 else 1) + s.subs.count { it.ssl != "valid" } }
