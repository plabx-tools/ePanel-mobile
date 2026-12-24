package com.plabx.epanel.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {
    private val json = """
        {"api": 1, "time": 1798000000, "version": "0.3.0", "server": "svr22.example.com",
         "sites": [
           {"domain": "zeta.com", "group": "parked", "active": true, "ssl": "waiting", "subs": [], "content": false},
           {"domain": "alpha.com", "group": "active", "active": true, "ssl": "valid", "content": true,
            "subs": [{"host": "shop.alpha.com", "ssl": "expiring"}, {"host": "blog.alpha.com", "ssl": "valid"}]},
           {"domain": "beta.com", "group": "active", "active": false, "ssl": "problem", "subs": []}
         ]}
    """.trimIndent()

    private val list = SiteList.parse(JSONObject(json))

    @Test fun parsesAndSortsLikeTheWebsitesPage() {
        assertEquals(listOf("alpha.com", "beta.com", "zeta.com"), list.sites.map { it.domain })
        assertEquals(listOf("blog.alpha.com", "shop.alpha.com"), list.sites[0].subs.map { it.host })
        assertEquals("svr22.example.com", list.server)
        assertFalse(list.sites[1].active)
    }

    @Test fun deployedFirstKeepsEachPartAtoZ() {
        val l = SiteList.parse(JSONObject("""
            {"sites": [{"domain": "d.com", "content": false}, {"domain": "c.com", "content": true},
                       {"domain": "b.com"}, {"domain": "a.com", "content": true}]}
        """.trimIndent()))
        assertEquals(listOf("a.com", "c.com", "b.com", "d.com"), l.deployedFirst(l.inGroup(SiteList.AZ)).map { it.domain })
    }

    @Test fun siteContentDotOnlyWhenThePanelSendsIt() {
        assertEquals(true, list.sites[0].content)   // alpha: a website is uploaded (blue)
        assertEquals(null, list.sites[1].content)   // beta: older panel, no dot
        assertEquals(false, list.sites[2].content)  // zeta: placeholder index.html (orange)
    }

    @Test fun oldPanelsWithoutAGroupListGetActiveAndParked() {
        assertEquals(listOf("active", "parked"), list.groups.map { it.id })
        assertEquals(3, list.inGroup(SiteList.ALL).size)
        assertEquals(listOf("alpha.com", "beta.com", "zeta.com"), list.inGroup(SiteList.AZ).map { it.domain })
        assertEquals(listOf("alpha.com", "beta.com"), list.inGroup("active").map { it.domain })
        assertEquals(listOf("zeta.com"), list.inGroup("parked").map { it.domain })
    }

    @Test fun customGroupsInThePanelsOrder() {
        val l = SiteList.parse(JSONObject("""
            {"groups": [{"id": "active", "name": "Active"}, {"id": "clients", "name": "Clients & Co"}, {"id": "empty", "name": "Empty"}],
             "sites": [{"domain": "b.com", "group": "clients"}, {"domain": "a.com", "group": "active"},
                       {"domain": "c.com", "group": "gone"}, {"domain": "d.com", "group": "clients"}]}
        """.trimIndent()))
        assertEquals(listOf("Active", "Clients & Co", "Empty"), l.groups.map { it.name })
        assertEquals(listOf("b.com", "d.com"), l.inGroup("clients").map { it.domain })
        // A website in a group the panel no longer has shows under the first group
        assertEquals(listOf("a.com", "c.com"), l.inGroup("active").map { it.domain })
        // Sections follow the panel's order and skip empty groups
        assertEquals(listOf("active", "clients"), l.sections().map { it.first.id })
        assertEquals("Clients & Co", l.groupName("clients"))
    }

    @Test fun sslWordsAndColours() {
        assertEquals("valid" to Health.OK, sslLabel("valid"))
        assertEquals("expires soon" to Health.WARN, sslLabel("expiring"))
        assertEquals(Health.BAD, sslLabel("problem").second)
        assertEquals("waiting" to Health.WARN, sslLabel("something new"))
        assertEquals(3, list.sites.sslNeedingAttention())   // shop.alpha.com, beta.com, zeta.com
    }

    @Test fun missingFieldsHaveSafeDefaults() {
        val s = SiteList.parse(JSONObject("""{"sites": [{"domain": "x.com"}]}""")).sites[0]
        assertEquals("active", s.group)
        assertTrue(s.active)
        assertEquals("waiting", s.ssl)
        assertTrue(s.subs.isEmpty())
    }
}
