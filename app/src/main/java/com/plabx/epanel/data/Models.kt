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

/** A website as the Websites page lists it. [group] is "active" or "parked"; [active] is false while it is suspended. */
data class Site(val domain: String, val group: String, val active: Boolean, val ssl: String, val subs: List<Sub>)

data class SiteList(val api: Int, val time: Long, val server: String, val version: String, val sites: List<Site>) {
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
                )
            }.sortedBy { it.domain }
            return SiteList(o.optInt("api", 1), o.optLong("time"), o.optString("server"), o.optString("version"), sites)
        }
    }
}

/** The three views of the Websites page. */
enum class Group(val label: String) { ALL("All"), ACTIVE("Active"), PARKED("Parked") }

fun List<Site>.inGroup(g: Group): List<Site> = when (g) {
    Group.ALL -> this
    Group.ACTIVE -> filter { it.group != "parked" }
    Group.PARKED -> filter { it.group == "parked" }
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
