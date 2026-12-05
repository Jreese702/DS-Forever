package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sign out of Blizzard's page (upstream 52e95c3, issues 57 / 100): only the sign-in domains' cookies and storage, never another
 * site's; the Settings row only while Blizzard's page is the choice.
 */
class BattleNetPageSignOutTest {
    @Test fun onlyTheSignInDomainsAreSignInHosts() {
        listOf("battle.net", "eu.actual.battle.net", "ACCOUNT.BLIZZARD.COM", "account.battlenet.com.cn", "www.blizzard.cn", "battle.net.")
            .forEach { assertTrue(it, BattleNetPageSignOut.isSignInHost(it)) }
        listOf("evilbattle.net", "battle.net.evil.example", "blizzard.com.evil.example", "github.com", "example.com", "", "net")
            .forEach { assertFalse(it, BattleNetPageSignOut.isSignInHost(it)) }
    }

    @Test fun onlyTheSignInOriginsStorageIsDeleted() {
        listOf("https://eu.battle.net", "https://account.blizzard.com:443", "http://battle.net")
            .forEach { assertTrue(it, BattleNetPageSignOut.isSignInOrigin(it)) }
        listOf("https://github.com", "https://battle.net.evil.example", "https://user@battle.net", "file:///sdcard", "chrome://x", "",
            "https://evilbattle.net").forEach { assertFalse(it, BattleNetPageSignOut.isSignInOrigin(it)) }
    }

    @Test fun cookieNamesComeFromTheHeaderAndOddNamesAreSkipped() {
        assertEquals(listOf("BA-tassadar", "__Host-x", "web.id"),
            BattleNetPageSignOut.cookieNames("BA-tassadar=v1; __Host-x=abc; web.id=1; bad name=2; =v; BA-tassadar=again"))
        assertEquals(emptyList<String>(), BattleNetPageSignOut.cookieNames(null))
    }

    @Test fun eachParentDomainDownToTheSignInDomain() {
        assertEquals(listOf("eu.actual.battle.net", "actual.battle.net", "battle.net"), BattleNetPageSignOut.domainsFor("eu.actual.battle.net"))
        assertEquals(listOf("battle.net"), BattleNetPageSignOut.domainsFor("battle.net"))
        assertEquals(emptyList<String>(), BattleNetPageSignOut.domainsFor("example.com"))
    }

    @Test fun theExpiriesNeverNameAnotherSite() {
        val lines = BattleNetPageSignOut.expiries("account.battle.net", listOf("a"))
        // host-only + 2 domains, on each path
        assertEquals(3 * BattleNetPageSignOut.PATHS.size, lines.size)
        assertTrue(lines.all { it.startsWith("a=; Max-Age=0;") && it.contains("Secure") })
        val domains = lines.mapNotNull { Regex("Domain=\\.([^;]+)").find(it)?.groupValues?.get(1) }.toSet()
        assertEquals(setOf("account.battle.net", "battle.net"), domains)
        assertEquals(emptyList<String>(), BattleNetPageSignOut.expiries("github.com", listOf("a")))
    }

    @Test fun aRunReadsAndSetsOnlySignInHostsAndExpiresEveryNameItSaw() {
        // a jar with Chromium's matching for the cases here: a host-only cookie on its host, a Domain cookie on the domain and below
        data class C(val name: String, val domain: String, val hostOnly: Boolean)
        val jar = mutableListOf(C("BA-tassadar", "battle.net", false), C("web.id", "account.blizzard.com", true),
            C("user_session", "github.com", true))
        val touched = mutableListOf<String>()
        fun host(u: String) = java.net.URI(u).host
        fun matches(c: C, h: String) = if (c.hostOnly) h == c.domain else h == c.domain || h.endsWith("." + c.domain)
        val get = { u: String -> touched += host(u); jar.filter { matches(it, host(u)) }.joinToString("; ") { "${it.name}=v" } }
        val set = { u: String, line: String ->
            touched += host(u)
            val name = line.substringBefore('=')
            val domain = Regex("Domain=\\.([^;]+)").find(line)?.groupValues?.get(1)
            jar.removeAll { it.name == name && if (domain == null) it.hostOnly && it.domain == host(u) else !it.hostOnly && it.domain == domain }
        }
        val (expired, left) = BattleNetPageSignOut.expireCookies(get, { u, l -> set(u, l) })
        assertTrue(touched.all { BattleNetPageSignOut.isSignInHost(it) })
        assertEquals(0, left)
        assertTrue(expired >= 2)
        assertEquals(listOf("user_session"), jar.map { it.name })
    }

    @Test fun chinasNetEaseSignInIsClearedToo() {
        listOf("reg.163.com", "id.163.com", "dl.reg.163.com", "aq.163.com", "126.com", "yeah.net", "netease.com")
            .forEach { assertTrue(it, BattleNetPageSignOut.isSignInHost(it)); assertTrue(it, it in BattleNetPageSignOut.HOSTS) }
        assertTrue(BattleNetPageSignOut.isSignInOrigin("https://reg.163.com"))
        assertEquals(listOf("dl.reg.163.com", "reg.163.com", "163.com"), BattleNetPageSignOut.domainsFor("dl.reg.163.com"))
        listOf("evil163.com", "163.com.evil.example", "neteasex.com").forEach { assertFalse(it, BattleNetPageSignOut.isSignInHost(it)) }
    }

    @Test fun everyListedHostIsASignInHost() {
        assertTrue(BattleNetPageSignOut.HOSTS.all { BattleNetPageSignOut.isSignInHost(it) })
        assertTrue("the challenge hosts", listOf("us", "eu", "kr").all { "$it.actual.battle.net" in BattleNetPageSignOut.HOSTS })
    }

    @Test fun theSettingsRowOnlyWhileBlizzardsPageIsChosen() {
        val on = GeneralTiles.rows(SettingsTabs.Group.ACCOUNT, false, false, pageSignOut = true)
        assertEquals(on.indexOf(GeneralTiles.Row.BROWSER_LOGIN) + 1, on.indexOf(GeneralTiles.Row.PAGE_SIGN_OUT))
        assertFalse(GeneralTiles.Row.PAGE_SIGN_OUT in GeneralTiles.rows(SettingsTabs.Group.ACCOUNT, false, false, pageSignOut = false))
    }
}
